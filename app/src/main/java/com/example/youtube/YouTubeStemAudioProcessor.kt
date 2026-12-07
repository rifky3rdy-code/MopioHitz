package com.example.youtube

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.audio.ChannelDspProcessor
import com.example.audio.ChannelMixerParams
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Real-time Media3 [BaseAudioProcessor] applying [ChannelDspProcessor] directly to
 * decoded YouTube PCM audio buffers inside ExoPlayer.
 *
 * Gives YouTube streams true 2nd-order Butterworth Mid-Side Vocal Removal and
 * Instrument Isolation without Chromium WebView or Android session-0 FX limitations.
 */
@OptIn(UnstableApi::class)
class YouTubeStemAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var params: ChannelMixerParams = ChannelMixerParams()

    private var currentSampleRate: Int = 44100
    private var currentChannels: Int = 2
    private var dsp = ChannelDspProcessor(44100)

    fun updateStemLevels(vocalLevel: Float, instLevel: Float) {
        params = ChannelMixerParams(
            vocalLevel = vocalLevel.coerceIn(0f, 1.5f),
            instLevel = instLevel.coerceIn(0f, 1.5f)
        )
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (currentSampleRate != inputAudioFormat.sampleRate) {
            currentSampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
            dsp = ChannelDspProcessor(currentSampleRate)
        } else {
            dsp.reset()
        }
        currentChannels = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val p = params
        val sr = currentSampleRate
        val ch = currentChannels
        val isBypass = kotlin.math.abs(p.vocalLevel - 1f) < 0.01f &&
            kotlin.math.abs(p.instLevel - 1f) < 0.01f

        val outBuffer = replaceOutputBuffer(remaining)
        if (isBypass) {
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        if (ch == 2) {
            while (inputBuffer.remaining() >= 4) {
                val inL = inputBuffer.short / 32768f
                val inR = inputBuffer.short / 32768f
                dsp.processSample(inL, inR, p, sr)
                val sL = (dsp.outL * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                val sR = (dsp.outR * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                outBuffer.putShort(sL)
                outBuffer.putShort(sR)
            }
        } else {
            val gain = (0.5f * p.vocalLevel + 0.5f * p.instLevel).coerceIn(0f, 1.5f)
            while (inputBuffer.remaining() >= 2) {
                val sample = inputBuffer.short / 32768f
                val scaled = (sample * gain * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                outBuffer.putShort(scaled)
            }
        }

        // Copy any trailing partial byte cleanly
        if (inputBuffer.hasRemaining()) {
            outBuffer.put(inputBuffer)
        }
        outBuffer.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        dsp.reset()
    }

    override fun onReset() {
        dsp.reset()
    }
}

package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Real-Time Dual-Deck PCM Audio Mixing Engine running on a dedicated high-priority audio thread.
 * Handles variable-rate resampling (Pitch/Tempo), Jog Wheel scratch velocity, Loop wrapping,
 * per-channel 3-band EQ + Mid-Side Vocal/Instrument Stem DSP, and Equal-Power Crossfading.
 */
class DjAudioEngine(
    private val onTelemetry: (
        posMsA: Long,
        posMsB: Long,
        vuA: Float,
        vuB: Float,
        vuMaster: Float,
        endedA: Boolean,
        endedB: Boolean
    ) -> Unit
) {

    companion object {
        const val SAMPLE_RATE = 44100
        private const val FRAME_SAMPLES = 512
    }

    private class DeckSlot {
        @Volatile var pcm: ShortArray = ShortArray(0)
        @Volatile var isPlaying: Boolean = false
        @Volatile var positionFrame: Double = 0.0
        @Volatile var scratchVelocity: Float = 0f
        @Volatile var isScratching: Boolean = false
        @Volatile var loopEnabled: Boolean = false
        @Volatile var loopStartFrame: Double = 0.0
        @Volatile var loopEndFrame: Double = 0.0
        @Volatile var bpm: Float = 124f
        @Volatile var params: ChannelMixerParams = ChannelMixerParams()
        val dsp = ChannelDspProcessor(SAMPLE_RATE)
    }

    private val deckA = DeckSlot()
    private val deckB = DeckSlot()

    @Volatile private var crossfader: Float = 0.5f // 0 = Full A, 0.5 = Center, 1 = Full B
    @Volatile private var masterVolume: Float = 0.90f
    @Volatile private var running: Boolean = false

    private var audioTrack: AudioTrack? = null
    private var renderThread: Thread? = null

    fun start() {
        if (running) return
        running = true

        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4 * 4)

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack?.play()

        renderThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runRenderLoop()
        }, "MopioDjAudioThread").apply { start() }
    }

    fun release() {
        running = false
        runCatching { renderThread?.join(400) }
        renderThread = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }

    private fun slot(id: DeckId): DeckSlot = if (id == DeckId.DECK_A) deckA else deckB

    fun loadPcm(id: DeckId, pcm: ShortArray, bpm: Float) {
        val s = slot(id)
        s.isPlaying = false
        s.positionFrame = 0.0
        s.loopEnabled = false
        s.bpm = bpm
        s.dsp.reset()
        s.pcm = pcm
    }

    fun unloadPcm(id: DeckId) {
        val s = slot(id)
        s.isPlaying = false
        s.positionFrame = 0.0
        s.loopEnabled = false
        s.pcm = ShortArray(0)
        s.dsp.reset()
    }

    fun setPlaying(id: DeckId, playing: Boolean) {
        val s = slot(id)
        if (playing && s.pcm.isNotEmpty() && s.positionFrame >= (s.pcm.size / 2 - 2)) {
            s.positionFrame = 0.0
        }
        s.isPlaying = playing
    }

    fun seekMs(id: DeckId, ms: Long) {
        val s = slot(id)
        val totalFrames = s.pcm.size / 2
        if (totalFrames <= 0) return
        val targetFrame = (ms / 1000.0) * SAMPLE_RATE
        s.positionFrame = targetFrame.coerceIn(0.0, (totalFrames - 2).toDouble())
    }

    fun setScratch(id: DeckId, scratching: Boolean, velocity: Float) {
        val s = slot(id)
        s.isScratching = scratching
        s.scratchVelocity = velocity
    }

    fun nudgePositionMs(id: DeckId, deltaMs: Long) {
        val s = slot(id)
        val totalFrames = s.pcm.size / 2
        if (totalFrames <= 0) return
        val deltaFrames = (deltaMs / 1000.0) * SAMPLE_RATE
        s.positionFrame = (s.positionFrame + deltaFrames).coerceIn(0.0, (totalFrames - 2).toDouble())
    }

    fun setLoop(id: DeckId, enabled: Boolean, startMs: Long, endMs: Long) {
        val s = slot(id)
        s.loopStartFrame = (startMs / 1000.0) * SAMPLE_RATE
        s.loopEndFrame = (endMs / 1000.0) * SAMPLE_RATE
        s.loopEnabled = enabled && s.loopEndFrame > s.loopStartFrame + 1000.0
    }

    fun updateMixerParams(id: DeckId, params: ChannelMixerParams) {
        slot(id).params = params
    }

    fun setCrossfader(value: Float) {
        crossfader = value.coerceIn(0f, 1f)
    }

    fun setMasterVolume(value: Float) {
        masterVolume = value.coerceIn(0f, 1f)
    }

    private fun runRenderLoop() {
        val outBuffer = ShortArray(FRAME_SAMPLES * 2)
        var telemetryTick = 0

        while (running) {
            val xf = crossfader
            val xfGainA = cos(xf * (PI * 0.5)).toFloat()
            val xfGainB = sin(xf * (PI * 0.5)).toFloat()
            val master = masterVolume

            var peakA = 0f
            var peakB = 0f
            var peakM = 0f
            var endedA = false
            var endedB = false

            val pcmA = deckA.pcm
            val totalFramesA = pcmA.size / 2
            val paramsA = deckA.params
            val activeA = totalFramesA > 2 && (deckA.isPlaying || deckA.isScratching)

            val pcmB = deckB.pcm
            val totalFramesB = pcmB.size / 2
            val paramsB = deckB.params
            val activeB = totalFramesB > 2 && (deckB.isPlaying || deckB.isScratching)

            for (i in 0 until FRAME_SAMPLES) {
                var aL = 0f
                var aR = 0f
                if (activeA) {
                    val step = if (deckA.isScratching) deckA.scratchVelocity.toDouble() else paramsA.pitchRate.toDouble()
                    val pos = deckA.positionFrame
                    val idx0 = pos.toInt().coerceIn(0, totalFramesA - 2)
                    val frac = (pos - idx0).toFloat().coerceIn(0f, 1f)
                    val i0 = idx0 * 2
                    val i1 = (idx0 + 1) * 2
                    val rawL = (pcmA[i0] + (pcmA[i1] - pcmA[i0]) * frac) / 32768f
                    val rawR = (pcmA[i0 + 1] + (pcmA[i1 + 1] - pcmA[i0 + 1]) * frac) / 32768f

                    deckA.dsp.processSample(rawL, rawR, paramsA, SAMPLE_RATE)
                    val chGainA = paramsA.volume
                    aL = deckA.dsp.outL * chGainA
                    aR = deckA.dsp.outR * chGainA

                    val levelA = maxOf(abs(aL), abs(aR))
                    if (levelA > peakA) peakA = levelA

                    var nextPos = pos + step
                    if (deckA.loopEnabled && nextPos >= deckA.loopEndFrame) {
                        nextPos = deckA.loopStartFrame + (nextPos - deckA.loopEndFrame)
                    } else if (nextPos >= totalFramesA - 2) {
                        nextPos = (totalFramesA - 2).toDouble()
                        if (deckA.isPlaying) {
                            deckA.isPlaying = false
                            endedA = true
                        }
                    } else if (nextPos < 0.0) {
                        nextPos = 0.0
                    }
                    deckA.positionFrame = nextPos
                }

                var bL = 0f
                var bR = 0f
                if (activeB) {
                    val step = if (deckB.isScratching) deckB.scratchVelocity.toDouble() else paramsB.pitchRate.toDouble()
                    val pos = deckB.positionFrame
                    val idx0 = pos.toInt().coerceIn(0, totalFramesB - 2)
                    val frac = (pos - idx0).toFloat().coerceIn(0f, 1f)
                    val i0 = idx0 * 2
                    val i1 = (idx0 + 1) * 2
                    val rawL = (pcmB[i0] + (pcmB[i1] - pcmB[i0]) * frac) / 32768f
                    val rawR = (pcmB[i0 + 1] + (pcmB[i1 + 1] - pcmB[i0 + 1]) * frac) / 32768f

                    deckB.dsp.processSample(rawL, rawR, paramsB, SAMPLE_RATE)
                    val chGainB = paramsB.volume
                    bL = deckB.dsp.outL * chGainB
                    bR = deckB.dsp.outR * chGainB

                    val levelB = maxOf(abs(bL), abs(bR))
                    if (levelB > peakB) peakB = levelB

                    var nextPos = pos + step
                    if (deckB.loopEnabled && nextPos >= deckB.loopEndFrame) {
                        nextPos = deckB.loopStartFrame + (nextPos - deckB.loopEndFrame)
                    } else if (nextPos >= totalFramesB - 2) {
                        nextPos = (totalFramesB - 2).toDouble()
                        if (deckB.isPlaying) {
                            deckB.isPlaying = false
                            endedB = true
                        }
                    } else if (nextPos < 0.0) {
                        nextPos = 0.0
                    }
                    deckB.positionFrame = nextPos
                }

                val sumL = (aL * xfGainA + bL * xfGainB) * master
                val sumR = (aR * xfGainA + bR * xfGainB) * master

                // Soft analog-style limiter to prevent digital clipping during hot mixes
                val outL = if (abs(sumL) > 0.85f) tanh(sumL.toDouble()).toFloat() else sumL
                val outR = if (abs(sumR) > 0.85f) tanh(sumR.toDouble()).toFloat() else sumR

                val mLvl = maxOf(abs(outL), abs(outR))
                if (mLvl > peakM) peakM = mLvl

                outBuffer[i * 2] = (outL.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                outBuffer[i * 2 + 1] = (outR.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }

            audioTrack?.write(outBuffer, 0, outBuffer.size)

            telemetryTick++
            if (telemetryTick >= 3 || endedA || endedB) { // ~28 Hz UI telemetry
                telemetryTick = 0
                val posMsA = ((deckA.positionFrame / SAMPLE_RATE) * 1000.0).toLong()
                val posMsB = ((deckB.positionFrame / SAMPLE_RATE) * 1000.0).toLong()
                onTelemetry(
                    posMsA,
                    posMsB,
                    (peakA * xfGainA).coerceIn(0f, 1f),
                    (peakB * xfGainB).coerceIn(0f, 1f),
                    peakM.coerceIn(0f, 1f),
                    endedA,
                    endedB
                )
            }
        }
    }
}

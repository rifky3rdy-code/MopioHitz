package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Decodes user-selected local audio files (MP3, WAV, M4A, AAC, OGG, FLAC) via Android
 * MediaExtractor + MediaCodec into 44.1 kHz Stereo 16-bit PCM for the real-time DSP DJ engine.
 */
object AudioDecoder {

    private const val TARGET_SAMPLE_RATE = 44100
    // Cap decoded buffer to 7 minutes of 44.1kHz stereo to stay safe within mobile RAM limits
    private const val MAX_OUTPUT_FRAMES = TARGET_SAMPLE_RATE * 60 * 7

    data class DecodedAudio(
        val title: String,
        val stereoPcm: ShortArray,
        val durationMs: Long,
        val bpm: Float,
        val waveformPeaks: List<Float>
    )

    suspend fun decodeUri(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<DecodedAudio> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }

            if (audioTrackIndex < 0 || format == null) {
                return@withContext Result.failure(IllegalArgumentException("Tidak ditemukan stream audio pada file ini"))
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sourceDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val rawPcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var isInputDone = false
            var isOutputDone = false
            val maxRawBytes = MAX_OUTPUT_FRAMES * 2 * 2

            while (!isOutputDone) {
                if (!isInputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inputBuf = codec.getInputBuffer(inIdx)
                        if (inputBuf != null) {
                            val sampleSize = extractor.readSampleData(inputBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                isInputDone = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                                if (sourceDurationUs > 0) {
                                    onProgress((pts.toFloat() / sourceDurationUs).coerceIn(0f, 0.9f))
                                }
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.get(chunk)
                            rawPcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                            rawPcmOut.size() >= maxRawBytes
                        ) {
                            isOutputDone = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                }
            }

            onProgress(0.95f)
            val rawBytes = rawPcmOut.toByteArray()
            val shortCount = rawBytes.size / 2
            val rawShorts = ShortArray(shortCount)
            ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(rawShorts)

            val stereoPcm = resampleTo44100Stereo(rawShorts, sampleRate, channelCount)
            val durationMs = ((stereoPcm.size / 2).toDouble() / TARGET_SAMPLE_RATE * 1000.0).toLong()
            val peaks = BuiltInTrackSynth.extractWaveformPeaks(stereoPcm, bucketCount = 240)
            val bpm = estimateBpm(stereoPcm)
            val title = queryDisplayName(context, uri) ?: "Audio Track"

            onProgress(1.0f)
            Result.success(
                DecodedAudio(
                    title = title.substringBeforeLast('.'),
                    stereoPcm = stereoPcm,
                    durationMs = durationMs,
                    bpm = bpm,
                    waveformPeaks = peaks
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resampleTo44100Stereo(
        input: ShortArray,
        srcRate: Int,
        srcChannels: Int
    ): ShortArray {
        val safeChannels = srcChannels.coerceAtLeast(1)
        val srcFrames = input.size / safeChannels
        if (srcFrames == 0) return ShortArray(0)

        if (srcRate == TARGET_SAMPLE_RATE && safeChannels == 2) {
            return if (srcFrames > MAX_OUTPUT_FRAMES) {
                input.copyOf(MAX_OUTPUT_FRAMES * 2)
            } else input
        }

        val ratio = TARGET_SAMPLE_RATE.toDouble() / srcRate.coerceAtLeast(8000)
        val outFrames = (srcFrames * ratio).toInt().coerceAtMost(MAX_OUTPUT_FRAMES)
        val out = ShortArray(outFrames * 2)

        for (i in 0 until outFrames) {
            val srcPos = i / ratio
            val idx0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcFrames - 1)
            val frac = (srcPos - idx0).toFloat()

            val l0 = input[idx0 * safeChannels].toFloat()
            val l1 = input[idx1 * safeChannels].toFloat()
            val l = l0 + (l1 - l0) * frac

            val r = if (safeChannels >= 2) {
                val r0 = input[idx0 * safeChannels + 1].toFloat()
                val r1 = input[idx1 * safeChannels + 1].toFloat()
                r0 + (r1 - r0) * frac
            } else {
                l
            }

            out[i * 2] = l.toInt().coerceIn(-32768, 32767).toShort()
            out[i * 2 + 1] = r.toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    private fun estimateBpm(stereoPcm: ShortArray): Float {
        val totalFrames = stereoPcm.size / 2
        if (totalFrames < TARGET_SAMPLE_RATE * 4) return 124f

        // Compute ~100 Hz energy envelope over up to 25 seconds
        val hop = TARGET_SAMPLE_RATE / 100
        val maxFrames = (TARGET_SAMPLE_RATE * 25).coerceAtMost(totalFrames)
        val envSize = maxFrames / hop
        if (envSize < 300) return 124f

        val env = FloatArray(envSize)
        for (i in 0 until envSize) {
            var sum = 0f
            val base = i * hop
            for (k in 0 until hop step 4) {
                val idx = (base + k) * 2
                sum += abs(stereoPcm[idx].toInt()) + abs(stereoPcm[idx + 1].toInt())
            }
            env[i] = sum
        }

        // Onset strength (positive half-wave difference)
        val onset = FloatArray(envSize)
        for (i in 1 until envSize) {
            val d = env[i] - env[i - 1]
            onset[i] = if (d > 0f) d else 0f
        }

        // Autocorrelate lags corresponding to 85..165 BPM
        var bestBpm = 124f
        var bestScore = -1f
        for (bpmInt in 85..165) {
            val lag = ((60f / bpmInt) * 100f).toInt()
            if (lag <= 0 || lag >= envSize / 2) continue
            var score = 0f
            for (i in 0 until envSize - lag) {
                score += onset[i] * onset[i + lag]
            }
            if (score > bestScore) {
                bestScore = score
                bestBpm = bpmInt.toFloat()
            }
        }
        return bestBpm
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}

package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Generates rich multi-layered stereo DJ tracks (Kick + Bass + Stereo Chords/Arp + Hi-Hats +
 * Center-Panned Formant Vocal Lead) so users can test real-time mixing, BPM sync, EQ,
 * and Vocal/Instrument stem separation immediately on launch.
 */
object BuiltInTrackSynth {

    const val SAMPLE_RATE = 44100

    data class SynthesizedTrack(
        val track: DeckTrack,
        val stereoPcm: ShortArray
    )

    fun catalogSpecs(): List<DeckTrack> = listOf(
        DeckTrack(
            id = "builtin_mopio_anthem",
            title = "Mopio Club Anthem (Demo)",
            artist = "Mopio Hitz 35 Studio",
            sourceType = DeckSourceType.AUDIO_DSP,
            bpm = 124f,
            durationMs = 30968L,
            isBuiltIn = true
        ),
        DeckTrack(
            id = "builtin_midnight_bass",
            title = "Jakarta Midnight Tech (Demo)",
            artist = "Mopio Hitz 35 Studio",
            sourceType = DeckSourceType.AUDIO_DSP,
            bpm = 128f,
            durationMs = 30000L,
            isBuiltIn = true
        ),
        DeckTrack(
            id = "builtin_sunset_funk",
            title = "Sunset Nu-Disco Groove (Demo)",
            artist = "Mopio Hitz 35 Studio",
            sourceType = DeckSourceType.AUDIO_DSP,
            bpm = 110f,
            durationMs = 34909L,
            isBuiltIn = true
        )
    )

    fun synthesize(trackId: String): SynthesizedTrack {
        return when (trackId) {
            "builtin_midnight_bass" -> generateTrack(
                id = trackId,
                title = "Jakarta Midnight Tech (Demo)",
                artist = "Mopio Hitz 35 Studio",
                bpm = 128f,
                bars = 16,
                rootHz = 87.31f, // F2
                style = SynthStyle.TECH_HOUSE
            )
            "builtin_sunset_funk" -> generateTrack(
                id = trackId,
                title = "Sunset Nu-Disco Groove (Demo)",
                artist = "Mopio Hitz 35 Studio",
                bpm = 110f,
                bars = 16,
                rootHz = 130.81f, // C3
                style = SynthStyle.NU_DISCO
            )
            else -> generateTrack(
                id = "builtin_mopio_anthem",
                title = "Mopio Club Anthem (Demo)",
                artist = "Mopio Hitz 35 Studio",
                bpm = 124f,
                bars = 16,
                rootHz = 110.0f, // A2
                style = SynthStyle.CLUB_HOUSE
            )
        }
    }

    private enum class SynthStyle { CLUB_HOUSE, TECH_HOUSE, NU_DISCO }

    private fun generateTrack(
        id: String,
        title: String,
        artist: String,
        bpm: Float,
        bars: Int,
        rootHz: Float,
        style: SynthStyle
    ): SynthesizedTrack {
        val beatsTotal = bars * 4
        val secondsTotal = beatsTotal * (60.0 / bpm)
        val totalFrames = (secondsTotal * SAMPLE_RATE).toInt()
        val pcm = ShortArray(totalFrames * 2)

        val samplesPerBeat = (60.0 / bpm) * SAMPLE_RATE
        val samplesPer16th = samplesPerBeat / 4.0

        // Progression intervals in semitones per 2 bars
        val chordRoots = when (style) {
            SynthStyle.CLUB_HOUSE -> intArrayOf(0, -4, -2, -5) // Am - F - G - Em
            SynthStyle.TECH_HOUSE -> intArrayOf(0, 0, 3, -2)  // Fm - Fm - Ab - Eb
            SynthStyle.NU_DISCO -> intArrayOf(0, 5, 7, 3)     // Cm - Fm - Gm - Eb
        }
        val vocalMelodySemitones = when (style) {
            SynthStyle.CLUB_HOUSE -> intArrayOf(12, 15, 19, 17, 15, 12, 10, 12)
            SynthStyle.TECH_HOUSE -> intArrayOf(12, 12, 15, 12, 19, 17, 15, 10)
            SynthStyle.NU_DISCO -> intArrayOf(12, 14, 15, 19, 17, 15, 14, 12)
        }

        // Simple deterministic noise PRNG for crisp hi-hats/snare
        var rng = 0x13572468

        // Formant resonator states for center vocal-synth
        var f1Lp = 0f
        var f2Lp = 0f
        var vocalPhase = 0.0
        var bassPhase = 0.0
        var arpPhaseL = 0.0
        var arpPhaseR = 0.0

        for (i in 0 until totalFrames) {
            val beatPos = i / samplesPerBeat
            val barIdx = (beatPos / 4.0).toInt()
            val beatInBar = beatPos % 4.0
            val beatFrac = beatPos - beatPos.toInt()
            val step16 = (i / samplesPer16th).toInt() % 16
            val stepFrac = (i / samplesPer16th) - (i / samplesPer16th).toInt()

            val progIdx = (barIdx / 2) % chordRoots.size
            val chordSemi = chordRoots[progIdx]
            val chordRatio = Math.pow(2.0, chordSemi / 12.0)

            // 1. Punchy Kick Drum (Center Mono Low < 160 Hz) on every beat
            val kickTime = beatFrac * (60.0 / bpm)
            val kickFreq = 46.0 + 130.0 * exp(-kickTime * 34.0)
            val kickEnv = exp(-kickTime * 11.0).toFloat()
            val kick = sin(2.0 * PI * kickFreq * kickTime).toFloat() * kickEnv * 0.58f

            // Sidechain ducking envelope triggered by kick
            val sidechain = (1.0f - 0.55f * exp(-kickTime * 9.0).toFloat()).coerceIn(0.35f, 1.0f)

            // 2. Rolling Offbeat / Syncopated Bassline (Center Mono Low)
            val bassPatternOn = when (style) {
                SynthStyle.TECH_HOUSE -> step16 % 2 == 1 || step16 == 0
                else -> step16 % 4 == 2 || step16 % 4 == 3
            }
            val bassFreq = rootHz * chordRatio
            bassPhase += bassFreq / SAMPLE_RATE
            if (bassPhase >= 1.0) bassPhase -= 1.0
            val bassWave = ((bassPhase * 2.0 - 1.0) * 0.6 + sin(2.0 * PI * bassPhase) * 0.4).toFloat()
            val bassEnv = if (bassPatternOn) exp(-stepFrac * 3.8).toFloat() else 0.15f
            val bass = bassWave * bassEnv * sidechain * 0.34f

            // 3. Stereo Hi-Hats & Clap (Wide Stereo Highs!)
            rng = rng * 1664525 + 1013904223
            val noiseA = ((rng ushr 16) and 0xFFFF) / 32768f - 1f
            rng = rng * 1664525 + 1013904223
            val noiseB = ((rng ushr 16) and 0xFFFF) / 32768f - 1f

            val isOffbeatHat = step16 % 4 == 2
            val hatEnv = if (isOffbeatHat) exp(-stepFrac * 14.0).toFloat() else exp(-stepFrac * 32.0).toFloat() * 0.45f
            val hatL = (noiseA * 0.7f - noiseB * 0.3f) * hatEnv * 0.20f
            val hatR = (noiseB * 0.7f - noiseA * 0.3f) * hatEnv * 0.20f

            // Stereo Clap on beats 2 & 4
            val isClapBeat = (beatInBar >= 1.0 && beatInBar < 1.35) || (beatInBar >= 3.0 && beatInBar < 3.35)
            val clapLocalTime = if (beatInBar >= 3.0) beatInBar - 3.0 else beatInBar - 1.0
            val clapEnv = if (isClapBeat) exp(-clapLocalTime * 18.0).toFloat() else 0f
            val clapL = noiseA * clapEnv * 0.22f
            val clapR = noiseB * clapEnv * 0.22f

            // 4. Wide Stereo Synth Chords / Arp (Strictly Stereo Side-Rich so Vocal Cut keeps it!)
            val arpNoteSemi = when (step16 % 4) {
                0 -> chordSemi + 12
                1 -> chordSemi + 15
                2 -> chordSemi + 19
                else -> chordSemi + 24
            }
            val arpFreqL = rootHz * Math.pow(2.0, arpNoteSemi / 12.0) * 1.004
            val arpFreqR = rootHz * Math.pow(2.0, arpNoteSemi / 12.0) * 0.996
            arpPhaseL = (arpPhaseL + arpFreqL / SAMPLE_RATE) % 1.0
            arpPhaseR = (arpPhaseR + arpFreqR / SAMPLE_RATE) % 1.0
            val arpEnv = exp(-stepFrac * 5.2).toFloat() * sidechain * 0.22f
            // Opposite polarity harmonic layer widens stereo field cleanly
            val arpRawL = ((arpPhaseL * 2.0 - 1.0) * 0.7 + sin(2.0 * PI * arpPhaseL) * 0.3).toFloat()
            val arpRawR = -((arpPhaseR * 2.0 - 1.0) * 0.7 - sin(2.0 * PI * arpPhaseR) * 0.3).toFloat()
            val instPadL = arpRawL * arpEnv
            val instPadR = arpRawR * arpEnv

            // 5. Center-Panned Formant Vocal Lead (Dead Center L == R in 400Hz..2800Hz!)
            // Removing center vocals strips this cleanly while leaving kick, bass, hats, clap & stereo arp!
            val vocalStep = (beatPos * 2.0).toInt() % vocalMelodySemitones.size
            val vocalFrac = (beatPos * 2.0) - (beatPos * 2.0).toInt()
            val activePhrase = (barIdx % 2 == 0) || (beatInBar < 3.0)
            var vocalSignal = 0f
            if (activePhrase) {
                val semi = vocalMelodySemitones[vocalStep] + chordSemi
                val vibrato = 1.0 + 0.007 * sin(2.0 * PI * 5.5 * (i.toDouble() / SAMPLE_RATE))
                val vFreq = rootHz * Math.pow(2.0, semi / 12.0) * vibrato * 2.0
                vocalPhase = (vocalPhase + vFreq / SAMPLE_RATE) % 1.0
                // Sawtooth excitation shaped into vowel formants (~700 Hz + ~1600 Hz)
                val saw = (vocalPhase * 2.0 - 1.0).toFloat()
                val formant1 = sin(2.0 * PI * vocalPhase * 3.0).toFloat()
                val formant2 = sin(2.0 * PI * vocalPhase * 6.0).toFloat()
                f1Lp += 0.14f * ((saw * 0.4f + formant1 * 0.45f + formant2 * 0.25f) - f1Lp)
                f2Lp += 0.03f * (f1Lp - f2Lp) // High-pass remove < 220Hz rumble from vocal
                val vEnv = (1.0 - exp(-vocalFrac * 18.0)).toFloat() * exp(-vocalFrac * 2.4).toFloat()
                vocalSignal = (f1Lp - f2Lp) * vEnv * 0.44f
            }

            val mixL = tanh((kick + bass + hatL + clapL + instPadL + vocalSignal).toDouble()).toFloat()
            val mixR = tanh((kick + bass + hatR + clapR + instPadR + vocalSignal).toDouble()).toFloat()

            pcm[i * 2] = (mixL.coerceIn(-1f, 1f) * 32000f).toInt().toShort()
            pcm[i * 2 + 1] = (mixR.coerceIn(-1f, 1f) * 32000f).toInt().toShort()
        }

        val peaks = extractWaveformPeaks(pcm, bucketCount = 240)
        val durationMs = ((totalFrames.toDouble() / SAMPLE_RATE) * 1000.0).toLong()
        return SynthesizedTrack(
            track = DeckTrack(
                id = id,
                title = title,
                artist = artist,
                sourceType = DeckSourceType.AUDIO_DSP,
                bpm = bpm,
                durationMs = durationMs,
                waveformPeaks = peaks,
                isBuiltIn = true
            ),
            stereoPcm = pcm
        )
    }

    fun extractWaveformPeaks(stereoPcm: ShortArray, bucketCount: Int = 240): List<Float> {
        val totalFrames = stereoPcm.size / 2
        if (totalFrames <= 0) return List(bucketCount) { 0.1f }
        val framesPerBucket = (totalFrames / bucketCount).coerceAtLeast(1)
        val peaks = ArrayList<Float>(bucketCount)
        var maxPeak = 0.001f

        for (b in 0 until bucketCount) {
            val startFrame = b * framesPerBucket
            val endFrame = ((b + 1) * framesPerBucket).coerceAtMost(totalFrames)
            var peak = 0f
            val step = ((endFrame - startFrame) / 48).coerceAtLeast(1)
            var f = startFrame
            while (f < endFrame) {
                val idx = f * 2
                val l = abs(stereoPcm[idx].toInt()) / 32768f
                val r = abs(stereoPcm[idx + 1].toInt()) / 32768f
                val m = if (l > r) l else r
                if (m > peak) peak = m
                f += step
            }
            if (peak > maxPeak) maxPeak = peak
            peaks.add(peak)
        }
        return peaks.map { (it / maxPeak).coerceIn(0.06f, 1.0f) }
    }
}

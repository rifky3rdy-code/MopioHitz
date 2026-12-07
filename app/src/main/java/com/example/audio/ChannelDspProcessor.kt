package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Stateful zero-allocation real-time stereo DSP processor for a single DJ deck channel.
 *
 * Signal Chain:
 * 1. 3-Band EQ (Low < 260 Hz, Mid 260..3400 Hz, High > 3400 Hz)
 * 2. 2nd-Order Biquad Band-Limited Mid-Side Vocal & Instrument Stem Separator:
 *    - Low band (< 200 Hz) is preserved under [ChannelMixerParams.instLevel] so kick & bass
 *      never drop out when removing vocals.
 *    - Mid vocal presence band (200..5600 Hz) splits center-panned vocal (L+R)/2 from
 *      stereo instruments (L-R)/2, controlled independently by [vocalLevel] and [instLevel].
 *    - High air band (> 5600 Hz) preserves stereo cymbals/hi-hats with [instLevel] and
 *      controlled vocal sibilance.
 * 3. DJ Color Filter (12dB/oct LPF/HPF sweep).
 */
class ChannelDspProcessor(sampleRate: Int = 44100) {

    private class StereoBiquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        private var z1L = 0f; private var z2L = 0f
        private var z1R = 0f; private var z2R = 0f
        var outL = 0f; private set
        var outR = 0f; private set

        fun configureLowPass(cutoffHz: Float, sampleRate: Int, q: Float = 0.7071f) {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = (((1.0 - cosW) / 2.0) / a0).toFloat()
            b1 = ((1.0 - cosW) / a0).toFloat()
            b2 = (((1.0 - cosW) / 2.0) / a0).toFloat()
            a1 = ((-2.0 * cosW) / a0).toFloat()
            a2 = ((1.0 - alpha) / a0).toFloat()
        }

        fun configureHighPass(cutoffHz: Float, sampleRate: Int, q: Float = 0.7071f) {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha
            b0 = (((1.0 + cosW) / 2.0) / a0).toFloat()
            b1 = (-(1.0 + cosW) / a0).toFloat()
            b2 = (((1.0 + cosW) / 2.0) / a0).toFloat()
            a1 = ((-2.0 * cosW) / a0).toFloat()
            a2 = ((1.0 - alpha) / a0).toFloat()
        }

        fun process(inL: Float, inR: Float) {
            val yL = b0 * inL + z1L
            z1L = b1 * inL - a1 * yL + z2L
            z2L = b2 * inL - a2 * yL
            outL = yL

            val yR = b0 * inR + z1R
            z1R = b1 * inR - a1 * yR + z2R
            z2R = b2 * inR - a2 * yR
            outR = yR
        }

        fun reset() {
            z1L = 0f; z2L = 0f; z1R = 0f; z2R = 0f
            outL = 0f; outR = 0f
        }
    }

    // 3-Band EQ crossover coefficients
    private val alphaEqLow: Float = onePoleAlpha(260f, sampleRate)
    private val alphaEqHigh: Float = onePoleAlpha(3400f, sampleRate)

    // 2nd-order Butterworth crossovers for clean Vocal/Instrument Stem isolation
    private val stemLowPass = StereoBiquad().apply { configureLowPass(190f, sampleRate) }
    private val stemHighPass = StereoBiquad().apply { configureHighPass(5600f, sampleRate) }

    // EQ filter states
    private var eqLowL = 0f
    private var eqLowR = 0f
    private var eqMidLowL = 0f
    private var eqMidLowR = 0f

    // Color filter states (2-stage cascaded 1-pole for 12dB/oct DJ sweep)
    private var colorLpf1L = 0f
    private var colorLpf1R = 0f
    private var colorLpf2L = 0f
    private var colorLpf2R = 0f
    private var colorHpf1L = 0f
    private var colorHpf1R = 0f

    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    fun reset() {
        eqLowL = 0f
        eqLowR = 0f
        eqMidLowL = 0f
        eqMidLowR = 0f
        stemLowPass.reset()
        stemHighPass.reset()
        colorLpf1L = 0f
        colorLpf1R = 0f
        colorLpf2L = 0f
        colorLpf2R = 0f
        colorHpf1L = 0f
        colorHpf1R = 0f
        outL = 0f
        outR = 0f
    }

    fun processSample(
        inL: Float,
        inR: Float,
        params: ChannelMixerParams,
        sampleRate: Int = 44100
    ) {
        // 1. 3-Band EQ
        eqLowL += alphaEqLow * (inL - eqLowL)
        eqLowR += alphaEqLow * (inR - eqLowR)

        eqMidLowL += alphaEqHigh * (inL - eqMidLowL)
        eqMidLowR += alphaEqHigh * (inR - eqMidLowR)

        val eqMidL = eqMidLowL - eqLowL
        val eqMidR = eqMidLowR - eqLowR
        val eqHighL = inL - eqMidLowL
        val eqHighR = inR - eqMidLowR

        val postEqL = eqLowL * params.eqLow + eqMidL * params.eqMid + eqHighL * params.eqHigh
        val postEqR = eqLowR * params.eqLow + eqMidR * params.eqMid + eqHighR * params.eqHigh

        // 2. 2nd-Order Band-Limited Mid-Side Vocal Remover & Instrument Isolator
        stemLowPass.process(postEqL, postEqR)
        val bandLowL = stemLowPass.outL
        val bandLowR = stemLowPass.outR

        stemHighPass.process(postEqL, postEqR)
        val bandHighL = stemHighPass.outL
        val bandHighR = stemHighPass.outR

        val bandMidL = postEqL - bandLowL - bandHighL
        val bandMidR = postEqR - bandLowR - bandHighR

        // Center-channel (vocal) vs Side-channel (stereo instruments) in 190Hz..5600Hz
        val midVocal = 0.5f * (bandMidL + bandMidR)
        val sideInstL = bandMidL - midVocal
        val sideInstR = bandMidR - midVocal

        // High band split: preserve stereo air/hats under instLevel, attenuate center sibilance with vocalLevel
        val airMid = 0.5f * (bandHighL + bandHighR)
        val airSideL = bandHighL - airMid
        val airSideR = bandHighR - airMid

        val vGain = params.vocalLevel.coerceIn(0f, 1.5f)
        val iGain = params.instLevel.coerceIn(0f, 1.5f)

        // Subtle side fullness boost when vocal is cut
        val sideBoost = iGain * (1.0f + (1.0f - vGain.coerceAtMost(1f)) * 0.15f)

        var stemOutL = (bandLowL * iGain) +
            (midVocal * vGain) +
            (sideInstL * sideBoost) +
            (airSideL * sideBoost) +
            (airMid * (0.35f * iGain + 0.65f * vGain))

        var stemOutR = (bandLowR * iGain) +
            (midVocal * vGain) +
            (sideInstR * sideBoost) +
            (airSideR * sideBoost) +
            (airMid * (0.35f * iGain + 0.65f * vGain))

        // 3. DJ Color Filter Sweep (-1 LPF .. 0 Off .. +1 HPF)
        val sweep = params.filterSweep
        if (abs(sweep) > 0.03f) {
            if (sweep < 0f) {
                val norm = (1f + sweep).coerceIn(0.01f, 1f)
                val cutoff = 180f + (norm * norm) * 15820f
                val alpha = onePoleAlpha(cutoff, sampleRate)
                colorLpf1L += alpha * (stemOutL - colorLpf1L)
                colorLpf1R += alpha * (stemOutR - colorLpf1R)
                colorLpf2L += alpha * (colorLpf1L - colorLpf2L)
                colorLpf2R += alpha * (colorLpf1R - colorLpf2R)
                stemOutL = colorLpf2L
                stemOutR = colorLpf2R
            } else {
                val norm = sweep.coerceIn(0.01f, 1f)
                val cutoff = 40f + (norm * norm) * 5460f
                val alpha = onePoleAlpha(cutoff, sampleRate)
                colorHpf1L += alpha * (stemOutL - colorHpf1L)
                colorHpf1R += alpha * (stemOutR - colorHpf1R)
                stemOutL -= colorHpf1L
                stemOutR -= colorHpf1R
            }
        } else {
            colorLpf1L = stemOutL
            colorLpf1R = stemOutR
            colorLpf2L = stemOutL
            colorLpf2R = stemOutR
            colorHpf1L = 0f
            colorHpf1R = 0f
        }

        outL = stemOutL
        outR = stemOutR
    }

    private fun onePoleAlpha(cutoffHz: Float, sampleRate: Int): Float {
        val omega = (2.0 * PI * cutoffHz / sampleRate).coerceIn(0.0001, 2.5)
        val t = tan(omega * 0.5)
        return ((2.0 * t) / (1.0 + 2.0 * t)).toFloat().coerceIn(0.001f, 0.99f)
    }
}

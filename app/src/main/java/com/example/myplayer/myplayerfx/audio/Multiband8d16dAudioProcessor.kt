package com.example.myplayer.myplayerfx.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.myplayer.myplayerfx.AudioFxService
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class SpatialOrbitMode(val label: String) {
    OFF("Off"),
    MODE_8D("8D Audio"),
    MODE_16D("16D Split")
}

/**
 * Parameters for MyPlayer's 8D/16D Spatial Orbit + 3-Band Stereo Imager + Headphone Surround+ engine.
 *
 * - [imagerEnabled]: Splits stereo audio via phase-coherent 4th-order Linkwitz-Riley (LR4) crossovers
 *   into Low (< [lowCrossoverHz]), Mid ([lowCrossoverHz]..[highCrossoverHz]), and High (> [highCrossoverHz])
 *   bands with independent Mid/Side stereo width (0% = dead-center mono, 100% = original, 200% = ultra-wide).
 * - [orbitMode]:
 *   - [SpatialOrbitMode.MODE_8D]: Orbits the full mix 360° around the head using Woodworth ITD + head-shadow.
 *   - [SpatialOrbitMode.MODE_16D]: Places Low (grounded front-center), Mid/Vocals (clockwise 360° binaural orbit),
 *     and High/Treble (counter-rotating +120° phase-offset 3D orbit) in independent spatial zones.
 * - [headphoneSurroundPlus]: Adds subtle Haas early-reflection binaural widening for an out-of-head soundstage.
 */
data class SpatialImager8dParams(
    val orbitMode: SpatialOrbitMode = SpatialOrbitMode.OFF,
    val orbitSpeedHz: Float = 0.12f,
    val orbitDepth: Float = 0.85f,
    val imagerEnabled: Boolean = false,
    val lowWidth: Float = 0.0f,
    val midWidth: Float = 1.0f,
    val highWidth: Float = 1.0f,
    val lowCrossoverHz: Float = 160f,
    val highCrossoverHz: Float = 3565f,
    val headphoneSurroundPlus: Boolean = false,
) {
    val isAnyActive: Boolean
        get() = orbitMode != SpatialOrbitMode.OFF || imagerEnabled || headphoneSurroundPlus
}

@UnstableApi
@Suppress("DEPRECATION")
class Multiband8d16dAudioProcessor(
    private val service: AudioFxService
) : AudioProcessor {

    private var pendingFormat = AudioProcessor.AudioFormat.NOT_SET
    private var sampleRate = 0
    private var channels = 0

    private var buffer: ByteBuffer = EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    private var inputEnded = false

    // Smooth wet/dry blend to avoid clicks on toggle
    private var wetMix = 0f

    // Orbit oscillator phase [0..2*PI)
    private var orbitPhase = 0.0

    // Cached crossover frequencies
    private var cachedLowHz = -1f
    private var cachedHighHz = -1f

    // 4th-order Linkwitz-Riley (cascaded 2nd-order Butterworth) L/R filters for Low/Mid/High split
    private val lowLp1L = Biquad(); private val lowLp2L = Biquad()
    private val lowLp1R = Biquad(); private val lowLp2R = Biquad()
    private val lowHp1L = Biquad(); private val lowHp2L = Biquad()
    private val lowHp1R = Biquad(); private val lowHp2R = Biquad()

    private val highLp1L = Biquad(); private val highLp2L = Biquad()
    private val highLp1R = Biquad(); private val highLp2R = Biquad()
    private val highHp1L = Biquad(); private val highHp2L = Biquad()
    private val highHp1R = Biquad(); private val highHp2R = Biquad()

    // Binaural ITD micro-delay rings (64 samples @ 48kHz = 1.33ms, covers 0.65ms Woodworth ITD)
    private val itdMidL = FloatArray(ITD_RING_SIZE)
    private val itdMidR = FloatArray(ITD_RING_SIZE)
    private val itdHighL = FloatArray(ITD_RING_SIZE)
    private val itdHighR = FloatArray(ITD_RING_SIZE)
    private var itdWrite = 0

    // 1-pole far-ear head-shadow low-pass state for realistic 3D localization
    private var shadowMidL = 0f; private var shadowMidR = 0f
    private var shadowHighL = 0f; private var shadowHighR = 0f

    // Headphone Surround+ Haas early-reflection delay line (~11ms @ 48kHz -> 2048 ring supports up to 192kHz)
    private val surroundRingL = FloatArray(SURROUND_RING_SIZE)
    private val surroundRingR = FloatArray(SURROUND_RING_SIZE)
    private var surroundWrite = 0
    private var surroundLpL = 0f
    private var surroundLpR = 0f

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            pendingFormat = AudioProcessor.AudioFormat.NOT_SET
            return AudioProcessor.AudioFormat.NOT_SET
        }
        pendingFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean = pendingFormat != AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (sampleRate <= 0 || channels != 2) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val params = service.imager8d
        if (service.bitPerfectBypass || (!params.isAnyActive && wetMix <= 0.0001f)) {
            val out = replaceOutputBuffer(bytes)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val lowHz = params.lowCrossoverHz.coerceIn(60f, 500f)
        val highHz = params.highCrossoverHz.coerceIn(maxOf(lowHz + 400f, 1500f), minOf(10_000f, sampleRate * 0.42f))
        if (abs(lowHz - cachedLowHz) > 0.5f || abs(highHz - cachedHighHz) > 0.5f) {
            updateCrossovers(lowHz, highHz)
        }

        val frames = bytes / 4
        val out = replaceOutputBuffer(bytes)
        val scale = 1f / 32768f

        val targetWet = if (params.isAnyActive) 1f else 0f
        val wetStep = 1f / (sampleRate * 0.06f).coerceAtLeast(1f)

        val needSplit = params.imagerEnabled || params.orbitMode == SpatialOrbitMode.MODE_16D
        val lowW = if (params.imagerEnabled) params.lowWidth.coerceIn(0f, 2f) else 1f
        val midW = if (params.imagerEnabled) params.midWidth.coerceIn(0f, 2f) else 1f
        val highW = if (params.imagerEnabled) params.highWidth.coerceIn(0f, 2f) else 1f

        val orbitSpeed = params.orbitSpeedHz.coerceIn(0.04f, 0.40f).toDouble()
        val phaseInc = (2.0 * PI * orbitSpeed) / sampleRate.toDouble()
        val depth = params.orbitDepth.coerceIn(0f, 1f)
        val maxItdSamples = (0.00062f * sampleRate).coerceIn(2f, (ITD_RING_SIZE - 4).toFloat())
        val shadowAlpha = exp(-2.0 * PI * 2800.0 / sampleRate).toFloat()

        val surroundDelayL = (0.0105f * sampleRate).toInt().coerceIn(8, SURROUND_RING_SIZE - 4)
        val surroundDelayR = (0.0135f * sampleRate).toInt().coerceIn(8, SURROUND_RING_SIZE - 4)
        val surroundLpAlpha = exp(-2.0 * PI * 4200.0 / sampleRate).toFloat()

        for (f in 0 until frames) {
            val dryL = inputBuffer.getShort() * scale
            val dryR = inputBuffer.getShort() * scale

            wetMix = if (targetWet > wetMix) minOf(targetWet, wetMix + wetStep)
            else maxOf(targetWet, wetMix - wetStep)

            var procL: Float
            var procR: Float

            if (needSplit) {
                // 4th-order Linkwitz-Riley 3-band split:
                // Low = LR4_LP(lowHz), Rest = LR4_HP(lowHz)
                // Mid = LR4_LP(highHz)(Rest), High = LR4_HP(highHz)(Rest)
                var loL = lowLp2L.process(lowLp1L.process(dryL))
                var loR = lowLp2R.process(lowLp1R.process(dryR))
                val restL = lowHp2L.process(lowHp1L.process(dryL))
                val restR = lowHp2R.process(lowHp1R.process(dryR))

                var midL = highLp2L.process(highLp1L.process(restL))
                var midR = highLp2R.process(highLp1R.process(restR))
                var hiL = highHp2L.process(highHp1L.process(restL))
                var hiR = highHp2R.process(highHp1R.process(restR))

                // Apply independent 3-Band Stereo Imager width (Mid/Side)
                if (params.imagerEnabled) {
                    val loM = (loL + loR) * 0.5f; val loS = (loL - loR) * 0.5f * lowW
                    loL = loM + loS; loR = loM - loS

                    val miM = (midL + midR) * 0.5f; val miS = (midL - midR) * 0.5f * midW
                    midL = miM + miS; midR = miM - miS

                    val hiM = (hiL + hiR) * 0.5f; val hiS = (hiL - hiR) * 0.5f * highW
                    hiL = hiM + hiS; hiR = hiM - hiS
                }

                when (params.orbitMode) {
                    SpatialOrbitMode.MODE_16D -> {
                        // 16D Multi-Band Independent 3D Placement:
                        // 1. BASS/LOW: Grounded deep center with gentle +-18 deg breathing
                        val bassPan = (sin(orbitPhase * 0.5) * 0.22 * depth).toFloat()
                        val bassGainL = sqrt(((1f - bassPan) * 0.5f).coerceIn(0.05f, 1f)) * 1.414f
                        val bassGainR = sqrt(((1f + bassPan) * 0.5f).coerceIn(0.05f, 1f)) * 1.414f
                        val outLoL = loL * bassGainL
                        val outLoR = loR * bassGainR

                        // 2. VOCALS/MID: Smooth 360-deg clockwise binaural orbit with ITD + head shadow
                        val midAngle = orbitPhase
                        val midPan = (sin(midAngle) * depth).toFloat().coerceIn(-0.92f, 0.92f)
                        val midRear = ((1.0 - cos(midAngle)) * 0.5 * depth).toFloat()
                        val mSrcL: Float
                        val mSrcR: Float
                        if (params.imagerEnabled) {
                            mSrcL = midL
                            mSrcR = midR
                        } else {
                            val midMono = (midL + midR) * 0.5f
                            val midSide = (midL - midR) * 0.35f
                            mSrcL = midMono + midSide
                            mSrcR = midMono - midSide
                        }

                        itdMidL[itdWrite] = mSrcL
                        itdMidR[itdWrite] = mSrcR
                        val midDelayL = if (midPan > 0f) midPan * maxItdSamples else 0f
                        val midDelayR = if (midPan < 0f) -midPan * maxItdSamples else 0f
                        val mDelL = readRingLinear(itdMidL, itdWrite, midDelayL, ITD_RING_SIZE)
                        val mDelR = readRingLinear(itdMidR, itdWrite, midDelayR, ITD_RING_SIZE)

                        shadowMidL = (1f - shadowAlpha) * mDelL + shadowAlpha * shadowMidL
                        shadowMidR = (1f - shadowAlpha) * mDelR + shadowAlpha * shadowMidR
                        val mShadeL = (maxOf(0f, midPan) * 0.55f + midRear * 0.30f).coerceIn(0f, 0.8f)
                        val mShadeR = (maxOf(0f, -midPan) * 0.55f + midRear * 0.30f).coerceIn(0f, 0.8f)

                        val mGainL = cos((midPan + 1f) * 0.25f * PI.toFloat()) * 1.32f
                        val mGainR = sin((midPan + 1f) * 0.25f * PI.toFloat()) * 1.32f
                        val outMidL = (mDelL + (shadowMidL - mDelL) * mShadeL) * mGainL
                        val outMidR = (mDelR + (shadowMidR - mDelR) * mShadeR) * mGainR

                        // 3. TREBLE/HIGH: Counter-rotating (+120 deg offset, 1.35x speed) 3D airy orbit
                        val hiAngle = -orbitPhase * 1.35 + (2.0 * PI / 3.0)
                        val hiPan = (sin(hiAngle) * depth).toFloat().coerceIn(-0.95f, 0.95f)
                        itdHighL[itdWrite] = hiL
                        itdHighR[itdWrite] = hiR
                        val hiDelayL = if (hiPan > 0f) hiPan * maxItdSamples else 0f
                        val hiDelayR = if (hiPan < 0f) -hiPan * maxItdSamples else 0f
                        val hDelL = readRingLinear(itdHighL, itdWrite, hiDelayL, ITD_RING_SIZE)
                        val hDelR = readRingLinear(itdHighR, itdWrite, hiDelayR, ITD_RING_SIZE)

                        shadowHighL = (1f - shadowAlpha) * hDelL + shadowAlpha * shadowHighL
                        shadowHighR = (1f - shadowAlpha) * hDelR + shadowAlpha * shadowHighR
                        val hShadeL = (maxOf(0f, hiPan) * 0.40f).coerceIn(0f, 0.6f)
                        val hShadeR = (maxOf(0f, -hiPan) * 0.40f).coerceIn(0f, 0.6f)

                        val hGainL = cos((hiPan + 1f) * 0.25f * PI.toFloat()) * 1.35f
                        val hGainR = sin((hiPan + 1f) * 0.25f * PI.toFloat()) * 1.35f
                        val outHiL = (hDelL + (shadowHighL - hDelL) * hShadeL) * hGainL
                        val outHiR = (hDelR + (shadowHighR - hDelR) * hShadeR) * hGainR

                        procL = outLoL + outMidL + outHiL
                        procR = outLoR + outMidR + outHiR
                    }
                    SpatialOrbitMode.MODE_8D -> {
                        val sumL = loL + midL + hiL
                        val sumR = loR + midR + hiR
                        val (oL, oR) = apply8dOrbit(sumL, sumR, orbitPhase, depth, maxItdSamples, shadowAlpha)
                        procL = oL
                        procR = oR
                    }
                    SpatialOrbitMode.OFF -> {
                        procL = loL + midL + hiL
                        procR = loR + midR + hiR
                    }
                }
            } else {
                // Only 8D or Headphone Surround+ active (no 3-band crossover needed)
                if (params.orbitMode == SpatialOrbitMode.MODE_8D) {
                    val (oL, oR) = apply8dOrbit(dryL, dryR, orbitPhase, depth, maxItdSamples, shadowAlpha)
                    procL = oL
                    procR = oR
                } else {
                    procL = dryL
                    procR = dryR
                }
            }

            // Headphone Surround+: Haas early-reflection binaural widening
            if (params.headphoneSurroundPlus) {
                surroundRingL[surroundWrite] = procL
                surroundRingR[surroundWrite] = procR
                val idxL = (surroundWrite - surroundDelayL + SURROUND_RING_SIZE) and (SURROUND_RING_SIZE - 1)
                val idxR = (surroundWrite - surroundDelayR + SURROUND_RING_SIZE) and (SURROUND_RING_SIZE - 1)
                val refL = surroundRingR[idxR]
                val refR = surroundRingL[idxL]
                surroundLpL = (1f - surroundLpAlpha) * refL + surroundLpAlpha * surroundLpL
                surroundLpR = (1f - surroundLpAlpha) * refR + surroundLpAlpha * surroundLpR
                // Subtle out-of-phase cross-ear ambience for spacious headphone soundstage
                val midS = (procL + procR) * 0.5f
                val sideS = (procL - procR) * 0.5f * 1.28f
                procL = (midS + sideS) * 0.90f + surroundLpL * 0.18f - surroundLpR * 0.06f
                procR = (midS - sideS) * 0.90f + surroundLpR * 0.18f - surroundLpL * 0.06f
                surroundWrite = (surroundWrite + 1) and (SURROUND_RING_SIZE - 1)
            }

            itdWrite = (itdWrite + 1) and (ITD_RING_SIZE - 1)
            if (params.orbitMode != SpatialOrbitMode.OFF) {
                orbitPhase += phaseInc
                if (orbitPhase >= 2.0 * PI) orbitPhase -= 2.0 * PI
            }

            val finalL = dryL + (procL - dryL) * wetMix
            val finalR = dryR + (procR - dryR) * wetMix
            out.putShort(toPcm(finalL))
            out.putShort(toPcm(finalR))
        }

        if (inputBuffer.hasRemaining()) inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun apply8dOrbit(
        inL: Float,
        inR: Float,
        phase: Double,
        depth: Float,
        maxItdSamples: Float,
        shadowAlpha: Float
    ): Pair<Float, Float> {
        val pan = (sin(phase) * depth).toFloat().coerceIn(-0.92f, 0.92f)
        val rear = ((1.0 - cos(phase)) * 0.5 * depth).toFloat()
        itdMidL[itdWrite] = inL
        itdMidR[itdWrite] = inR
        val delayL = if (pan > 0f) pan * maxItdSamples else 0f
        val delayR = if (pan < 0f) -pan * maxItdSamples else 0f
        val delL = readRingLinear(itdMidL, itdWrite, delayL, ITD_RING_SIZE)
        val delR = readRingLinear(itdMidR, itdWrite, delayR, ITD_RING_SIZE)

        shadowMidL = (1f - shadowAlpha) * delL + shadowAlpha * shadowMidL
        shadowMidR = (1f - shadowAlpha) * delR + shadowAlpha * shadowMidR
        val shadeL = (maxOf(0f, pan) * 0.50f + rear * 0.30f).coerceIn(0f, 0.78f)
        val shadeR = (maxOf(0f, -pan) * 0.50f + rear * 0.30f).coerceIn(0f, 0.78f)

        val gainL = cos((pan + 1f) * 0.25f * PI.toFloat()) * 1.32f
        val gainR = sin((pan + 1f) * 0.25f * PI.toFloat()) * 1.32f
        val outL = (delL + (shadowMidL - delL) * shadeL) * gainL
        val outR = (delR + (shadowMidR - delR) * shadeR) * gainR
        return outL to outR
    }

    private fun readRingLinear(ring: FloatArray, writeIdx: Int, delaySamples: Float, size: Int): Float {
        val mask = size - 1
        val whole = delaySamples.toInt()
        val frac = delaySamples - whole
        val p0 = (writeIdx - whole + size) and mask
        val p1 = (p0 - 1 + size) and mask
        return ring[p0] + (ring[p1] - ring[p0]) * frac
    }

    private fun updateCrossovers(lowHz: Float, highHz: Float) {
        cachedLowHz = lowHz
        cachedHighHz = highHz
        if (sampleRate <= 0) return
        val sr = sampleRate.toDouble()
        lowLp1L.setButterworthLowPass(sr, lowHz.toDouble()); lowLp2L.setButterworthLowPass(sr, lowHz.toDouble())
        lowLp1R.setButterworthLowPass(sr, lowHz.toDouble()); lowLp2R.setButterworthLowPass(sr, lowHz.toDouble())
        lowHp1L.setButterworthHighPass(sr, lowHz.toDouble()); lowHp2L.setButterworthHighPass(sr, lowHz.toDouble())
        lowHp1R.setButterworthHighPass(sr, lowHz.toDouble()); lowHp2R.setButterworthHighPass(sr, lowHz.toDouble())

        highLp1L.setButterworthLowPass(sr, highHz.toDouble()); highLp2L.setButterworthLowPass(sr, highHz.toDouble())
        highLp1R.setButterworthLowPass(sr, highHz.toDouble()); highLp2R.setButterworthLowPass(sr, highHz.toDouble())
        highHp1L.setButterworthHighPass(sr, highHz.toDouble()); highHp2L.setButterworthHighPass(sr, highHz.toDouble())
        highHp1R.setButterworthHighPass(sr, highHz.toDouble()); highHp2R.setButterworthHighPass(sr, highHz.toDouble())
    }

    private fun replaceOutputBuffer(size: Int): ByteBuffer {
        if (buffer.capacity() < size) {
            buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        } else {
            buffer.clear()
        }
        outputBuffer = buffer
        return buffer
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === EMPTY_BUFFER

    @Deprecated("Deprecated in Java")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        val format = pendingFormat
        if (format != AudioProcessor.AudioFormat.NOT_SET) {
            if (format.sampleRate != sampleRate || format.channelCount != channels) {
                sampleRate = format.sampleRate
                channels = format.channelCount
                cachedLowHz = -1f
                cachedHighHz = -1f
            }
        }
        clearFilterStates()
        wetMix = if (service.imager8d.isAnyActive) 1f else 0f
    }

    override fun reset() {
        flush()
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        sampleRate = 0
        channels = 0
        orbitPhase = 0.0
    }

    private fun clearFilterStates() {
        lowLp1L.clear(); lowLp2L.clear(); lowLp1R.clear(); lowLp2R.clear()
        lowHp1L.clear(); lowHp2L.clear(); lowHp1R.clear(); lowHp2R.clear()
        highLp1L.clear(); highLp2L.clear(); highLp1R.clear(); highLp2R.clear()
        highHp1L.clear(); highHp2L.clear(); highHp1R.clear(); highHp2R.clear()
        itdMidL.fill(0f); itdMidR.fill(0f); itdHighL.fill(0f); itdHighR.fill(0f)
        surroundRingL.fill(0f); surroundRingR.fill(0f)
        itdWrite = 0; surroundWrite = 0
        shadowMidL = 0f; shadowMidR = 0f; shadowHighL = 0f; shadowHighR = 0f
        surroundLpL = 0f; surroundLpR = 0f
    }

    /** Direct Form II Transposed 2nd-order Butterworth section (cascaded x2 = Linkwitz-Riley 4th-order). */
    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0

        fun setButterworthLowPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.0005, 0.45))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = k * k * norm
            b1 = 2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        fun setButterworthHighPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.0005, 0.45))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = 1.0 * norm
            b1 = -2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        fun process(input: Float): Float {
            val x = input.toDouble()
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y.toFloat()
        }

        fun clear() {
            z1 = 0.0
            z2 = 0.0
        }

        companion object {
            private const val SQRT2 = 1.4142135623730951
        }
    }

    companion object {
        private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private const val ITD_RING_SIZE = 128 // power of 2
        private const val SURROUND_RING_SIZE = 4096 // power of 2 (covers ~21ms even at 192kHz)
        private const val KNEE = 0.90f

        private fun toPcm(sample: Float): Short {
            val a = abs(sample)
            val shaped = if (a <= KNEE) sample else {
                (KNEE + (1f - KNEE) * tanh((a - KNEE) / (1f - KNEE))) * if (sample < 0) -1f else 1f
            }
            return (shaped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

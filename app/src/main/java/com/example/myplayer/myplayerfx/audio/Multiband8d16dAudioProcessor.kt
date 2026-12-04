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
    MODE_16D("16D Split"),
    MODE_5BAND_SPLIT("5-Band Split")
}

/**
 * Parameters for MyPlayer's 8D / 16D / 5-Band Split Spatial Orbit + 3-Band Stereo Imager
 * + Master Soundstage Widener + Headphone Surround+ engine.
 *
 * - [SpatialOrbitMode.MODE_5BAND_SPLIT]: Splits stereo audio via phase-coherent 4th-order Linkwitz-Riley (LR4)
 *   crossovers into 5 independent rotating & widened frequency zones:
 *     1. Sub-Bass (20–40 Hz)      — < 50 Hz
 *     2. Punch Bass (60–150 Hz)   — 50–150 Hz
 *     3. Mids / Vocals (150–2kHz) — 150–2000 Hz
 *     4. Presence (2k–8kHz)       — 2000–8000 Hz
 *     5. Air / Brilliance (8–16k) — > 8000 Hz
 * - [soundstageWidth]: Master Mid/Side + Haas binaural soundstage expansion (1.0 = normal, up to 2.2 = ultra-wide).
 */
data class SpatialImager8dParams(
    val orbitMode: SpatialOrbitMode = SpatialOrbitMode.OFF,
    val orbitSpeedHz: Float = 0.12f,
    val orbitDepth: Float = 0.85f,
    val lowOrbitDepth: Float = 0.22f,
    val lowOrbitSpeedHz: Float = 0.06f,
    val lowOrbitAngleDeg: Float = 0f,
    val midOrbitDepth: Float = 0.85f,
    val midOrbitSpeedHz: Float = 0.12f,
    val midOrbitAngleDeg: Float = 0f,
    val highOrbitDepth: Float = 0.85f,
    val highOrbitSpeedHz: Float = -0.16f,
    val highOrbitAngleDeg: Float = 120f,
    // 5-Band Split independent orbit parameters (20-40Hz, 60-150Hz, 150-2kHz, 2k-8kHz, 8k-16kHz)
    val band1SubDepth: Float = 0.55f,
    val band1SubSpeedHz: Float = 0.05f,
    val band1SubAngleDeg: Float = 0f,
    val band2BassDepth: Float = 0.75f,
    val band2BassSpeedHz: Float = -0.09f,
    val band2BassAngleDeg: Float = 72f,
    val band3MidDepth: Float = 0.88f,
    val band3MidSpeedHz: Float = 0.13f,
    val band3MidAngleDeg: Float = 144f,
    val band4PresenceDepth: Float = 0.92f,
    val band4PresenceSpeedHz: Float = -0.18f,
    val band4PresenceAngleDeg: Float = 216f,
    val band5AirDepth: Float = 0.95f,
    val band5AirSpeedHz: Float = 0.24f,
    val band5AirAngleDeg: Float = 288f,
    // Master Soundstage Widener (1.0f = normal, 1.55f = wide, 2.2f = ultra-wide)
    val soundstageWidth: Float = 1.0f,
    val imagerEnabled: Boolean = false,
    val lowWidth: Float = 0.0f,
    val midWidth: Float = 1.0f,
    val highWidth: Float = 1.0f,
    val lowCrossoverHz: Float = 160f,
    val highCrossoverHz: Float = 3565f,
    val headphoneSurroundPlus: Boolean = false,
) {
    val isAnyActive: Boolean
        get() = orbitMode != SpatialOrbitMode.OFF || imagerEnabled || headphoneSurroundPlus || soundstageWidth > 1.01f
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

    // Orbit oscillator phases [0..2*PI)
    private var orbitPhase = 0.0
    private var lowOrbitPhase = 0.0
    private var midOrbitPhase = 0.0
    private var highOrbitPhase = 0.0

    // 5-Band Split oscillator phases [0..2*PI)
    private var b1SubPhase = 0.0
    private var b2BassPhase = 0.0
    private var b3MidPhase = 0.0
    private var b4PresencePhase = 0.0
    private var b5AirPhase = 0.0

    // Cached crossover frequencies
    private var cachedLowHz = -1f
    private var cachedHighHz = -1f
    private var cachedFiveBandSr = -1

    // 4th-order Linkwitz-Riley (cascaded 2nd-order Butterworth) L/R filters for 3-band Low/Mid/High split
    private val lowLp1L = Biquad(); private val lowLp2L = Biquad()
    private val lowLp1R = Biquad(); private val lowLp2R = Biquad()
    private val lowHp1L = Biquad(); private val lowHp2L = Biquad()
    private val lowHp1R = Biquad(); private val lowHp2R = Biquad()

    private val highLp1L = Biquad(); private val highLp2L = Biquad()
    private val highLp1R = Biquad(); private val highLp2R = Biquad()
    private val highHp1L = Biquad(); private val highHp2L = Biquad()
    private val highHp1R = Biquad(); private val highHp2R = Biquad()

    // 4th-order Linkwitz-Riley 5-Band Split crossover bank: 50 Hz, 150 Hz, 2000 Hz, 8000 Hz
    private val fb1Lp1L = Biquad(); private val fb1Lp2L = Biquad()
    private val fb1Lp1R = Biquad(); private val fb1Lp2R = Biquad()
    private val fb1Hp1L = Biquad(); private val fb1Hp2L = Biquad()
    private val fb1Hp1R = Biquad(); private val fb1Hp2R = Biquad()

    private val fb2Lp1L = Biquad(); private val fb2Lp2L = Biquad()
    private val fb2Lp1R = Biquad(); private val fb2Lp2R = Biquad()
    private val fb2Hp1L = Biquad(); private val fb2Hp2L = Biquad()
    private val fb2Hp1R = Biquad(); private val fb2Hp2R = Biquad()

    private val fb3Lp1L = Biquad(); private val fb3Lp2L = Biquad()
    private val fb3Lp1R = Biquad(); private val fb3Lp2R = Biquad()
    private val fb3Hp1L = Biquad(); private val fb3Hp2L = Biquad()
    private val fb3Hp1R = Biquad(); private val fb3Hp2R = Biquad()

    private val fb4Lp1L = Biquad(); private val fb4Lp2L = Biquad()
    private val fb4Lp1R = Biquad(); private val fb4Lp2R = Biquad()
    private val fb4Hp1L = Biquad(); private val fb4Hp2L = Biquad()
    private val fb4Hp1R = Biquad(); private val fb4Hp2R = Biquad()

    // Binaural ITD micro-delay rings (128 samples @ 48kHz covers 0.65ms Woodworth ITD with headroom)
    private val itdMidL = FloatArray(ITD_RING_SIZE)
    private val itdMidR = FloatArray(ITD_RING_SIZE)
    private val itdHighL = FloatArray(ITD_RING_SIZE)
    private val itdHighR = FloatArray(ITD_RING_SIZE)
    private val itdAirL = FloatArray(ITD_RING_SIZE)
    private val itdAirR = FloatArray(ITD_RING_SIZE)
    private var itdWrite = 0

    // 1-pole far-ear head-shadow low-pass state for realistic 3D localization
    private var shadowMidL = 0f; private var shadowMidR = 0f
    private var shadowHighL = 0f; private var shadowHighR = 0f
    private var shadowAirL = 0f; private var shadowAirR = 0f

    // Headphone Surround+ & Soundstage Widener Haas early-reflection delay line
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
        if (params.orbitMode == SpatialOrbitMode.MODE_5BAND_SPLIT && cachedFiveBandSr != sampleRate) {
            updateFiveBandCrossovers()
        }

        val frames = bytes / 4
        val out = replaceOutputBuffer(bytes)
        val scale = 1f / 32768f

        val targetWet = if (params.isAnyActive) 1f else 0f
        val wetStep = 1f / (sampleRate * 0.06f).coerceAtLeast(1f)

        val is5Band = params.orbitMode == SpatialOrbitMode.MODE_5BAND_SPLIT
        val need3BandSplit = !is5Band && (params.imagerEnabled || params.orbitMode == SpatialOrbitMode.MODE_16D)
        val lowW = if (params.imagerEnabled) params.lowWidth.coerceIn(0f, 2f) else 1f
        val midW = if (params.imagerEnabled) params.midWidth.coerceIn(0f, 2f) else 1f
        val highW = if (params.imagerEnabled) params.highWidth.coerceIn(0f, 2f) else 1f

        val stageWidth = params.soundstageWidth.coerceIn(1.0f, 2.2f)
        val stageExtra = (stageWidth - 1.0f).coerceAtLeast(0f)

        val orbitSpeed = params.orbitSpeedHz.coerceIn(0.04f, 0.40f).toDouble()
        val phaseInc = (2.0 * PI * orbitSpeed) / sampleRate.toDouble()
        val lowPhaseInc = (2.0 * PI * params.lowOrbitSpeedHz.coerceIn(-0.40f, 0.40f).toDouble()) / sampleRate.toDouble()
        val midPhaseInc = (2.0 * PI * params.midOrbitSpeedHz.coerceIn(-0.40f, 0.40f).toDouble()) / sampleRate.toDouble()
        val highPhaseInc = (2.0 * PI * params.highOrbitSpeedHz.coerceIn(-0.40f, 0.40f).toDouble()) / sampleRate.toDouble()

        val b1Inc = (2.0 * PI * params.band1SubSpeedHz.coerceIn(-0.45f, 0.45f).toDouble()) / sampleRate.toDouble()
        val b2Inc = (2.0 * PI * params.band2BassSpeedHz.coerceIn(-0.45f, 0.45f).toDouble()) / sampleRate.toDouble()
        val b3Inc = (2.0 * PI * params.band3MidSpeedHz.coerceIn(-0.45f, 0.45f).toDouble()) / sampleRate.toDouble()
        val b4Inc = (2.0 * PI * params.band4PresenceSpeedHz.coerceIn(-0.45f, 0.45f).toDouble()) / sampleRate.toDouble()
        val b5Inc = (2.0 * PI * params.band5AirSpeedHz.coerceIn(-0.45f, 0.45f).toDouble()) / sampleRate.toDouble()

        val depth = params.orbitDepth.coerceIn(0f, 1f)
        val lowDepth = params.lowOrbitDepth.coerceIn(0f, 1f)
        val midDepth = params.midOrbitDepth.coerceIn(0f, 1f)
        val highDepth = params.highOrbitDepth.coerceIn(0f, 1f)

        val b1Depth = params.band1SubDepth.coerceIn(0f, 1f)
        val b2Depth = params.band2BassDepth.coerceIn(0f, 1f)
        val b3Depth = params.band3MidDepth.coerceIn(0f, 1f)
        val b4Depth = params.band4PresenceDepth.coerceIn(0f, 1f)
        val b5Depth = params.band5AirDepth.coerceIn(0f, 1f)

        val lowAngleOffsetRad = Math.toRadians(params.lowOrbitAngleDeg.coerceIn(-180f, 180f).toDouble())
        val midAngleOffsetRad = Math.toRadians(params.midOrbitAngleDeg.coerceIn(-180f, 180f).toDouble())
        val highAngleOffsetRad = Math.toRadians(params.highOrbitAngleDeg.coerceIn(-180f, 180f).toDouble())

        val b1AngRad = Math.toRadians(params.band1SubAngleDeg.coerceIn(-180f, 180f).toDouble())
        val b2AngRad = Math.toRadians(params.band2BassAngleDeg.coerceIn(-180f, 180f).toDouble())
        val b3AngRad = Math.toRadians(params.band3MidAngleDeg.coerceIn(-180f, 180f).toDouble())
        val b4AngRad = Math.toRadians(params.band4PresenceAngleDeg.coerceIn(-180f, 180f).toDouble())
        val b5AngRad = Math.toRadians(params.band5AirAngleDeg.coerceIn(-180f, 180f).toDouble())

        val maxItdSamples = (0.00068f * sampleRate).coerceIn(2f, (ITD_RING_SIZE - 4).toFloat())
        val shadowAlpha = exp(-2.0 * PI * 2800.0 / sampleRate).toFloat()

        val surroundDelayL = (0.0098f * sampleRate).toInt().coerceIn(8, SURROUND_RING_SIZE - 4)
        val surroundDelayR = (0.0142f * sampleRate).toInt().coerceIn(8, SURROUND_RING_SIZE - 4)
        val surroundLpAlpha = exp(-2.0 * PI * 4600.0 / sampleRate).toFloat()

        for (f in 0 until frames) {
            val dryL = inputBuffer.getShort() * scale
            val dryR = inputBuffer.getShort() * scale

            wetMix = if (targetWet > wetMix) minOf(targetWet, wetMix + wetStep)
            else maxOf(targetWet, wetMix - wetStep)

            var procL: Float
            var procR: Float

            if (is5Band) {
                // ── 5-BAND PHASE-COHERENT LR4 SPLIT & INDEPENDENT ROTATION + WIDE STAGE ──
                // Band 1: 20 - 40 Hz (Sub-Bass, < 50 Hz)
                var b1L = fb1Lp2L.process(fb1Lp1L.process(dryL))
                var b1R = fb1Lp2R.process(fb1Lp1R.process(dryR))
                val r1L = fb1Hp2L.process(fb1Hp1L.process(dryL))
                val r1R = fb1Hp2R.process(fb1Hp1R.process(dryR))

                // Band 2: 60 - 150 Hz (Punch Bass, 50 - 150 Hz)
                var b2L = fb2Lp2L.process(fb2Lp1L.process(r1L))
                var b2R = fb2Lp2R.process(fb2Lp1R.process(r1R))
                val r2L = fb2Hp2L.process(fb2Hp1L.process(r1L))
                val r2R = fb2Hp2R.process(fb2Hp1R.process(r1R))

                // Band 3: 150 - 2000 Hz (Mids & Vocals)
                var b3L = fb3Lp2L.process(fb3Lp1L.process(r2L))
                var b3R = fb3Lp2R.process(fb3Lp1R.process(r2R))
                val r3L = fb3Hp2L.process(fb3Hp1L.process(r2L))
                val r3R = fb3Hp2R.process(fb3Hp1R.process(r2R))

                // Band 4: 2000 - 8000 Hz (Presence) & Band 5: 8000 - 16000 Hz (Air / Brilliance)
                var b4L = fb4Lp2L.process(fb4Lp1L.process(r3L))
                var b4R = fb4Lp2R.process(fb4Lp1R.process(r3R))
                var b5L = fb4Hp2L.process(fb4Hp1L.process(r3L))
                var b5R = fb4Hp2R.process(fb4Hp1R.process(r3R))

                // Progressive per-band stereo widening (wider as frequency rises, boosted by soundstageWidth)
                val wBoost = 1.0f + stageExtra * 0.45f
                run {
                    val m1 = (b1L + b1R) * 0.5f; val s1 = (b1L - b1R) * 0.5f * (1.18f * wBoost)
                    b1L = m1 + s1; b1R = m1 - s1

                    val m2 = (b2L + b2R) * 0.5f; val s2 = (b2L - b2R) * 0.5f * (1.32f * wBoost)
                    b2L = m2 + s2; b2R = m2 - s2

                    val m3 = (b3L + b3R) * 0.5f; val s3 = (b3L - b3R) * 0.5f * (1.42f * wBoost)
                    b3L = m3 + s3; b3R = m3 - s3

                    val m4 = (b4L + b4R) * 0.5f; val s4 = (b4L - b4R) * 0.5f * (1.58f * wBoost)
                    b4L = m4 + s4; b4R = m4 - s4

                    val m5 = (b5L + b5R) * 0.5f; val s5 = (b5L - b5R) * 0.5f * (1.75f * wBoost)
                    b5L = m5 + s5; b5R = m5 - s5
                }

                // 1. Sub-Bass (20-40 Hz) equal-power slow orbit
                val pan1 = (sin(b1SubPhase + b1AngRad) * b1Depth).toFloat().coerceIn(-0.88f, 0.88f)
                val g1L = sqrt(((1f - pan1) * 0.5f).coerceIn(0.06f, 1f)) * 1.414f
                val g1R = sqrt(((1f + pan1) * 0.5f).coerceIn(0.06f, 1f)) * 1.414f
                val o1L = b1L * g1L; val o1R = b1R * g1R

                // 2. Punch Bass (60-150 Hz) independent counter-orbit
                val pan2 = (sin(b2BassPhase + b2AngRad) * b2Depth).toFloat().coerceIn(-0.92f, 0.92f)
                val g2L = sqrt(((1f - pan2) * 0.5f).coerceIn(0.05f, 1f)) * 1.414f
                val g2R = sqrt(((1f + pan2) * 0.5f).coerceIn(0.05f, 1f)) * 1.414f
                val o2L = b2L * g2L; val o2R = b2R * g2R

                // 3. Mids / Vocals (150-2000 Hz) full binaural ITD + head-shadow orbit
                val ang3 = b3MidPhase + b3AngRad
                val pan3 = (sin(ang3) * b3Depth).toFloat().coerceIn(-0.94f, 0.94f)
                val rear3 = ((1.0 - cos(ang3)) * 0.5 * b3Depth).toFloat()
                itdMidL[itdWrite] = b3L; itdMidR[itdWrite] = b3R
                val d3L = readRingLinear(itdMidL, itdWrite, if (pan3 > 0f) pan3 * maxItdSamples else 0f, ITD_RING_SIZE)
                val d3R = readRingLinear(itdMidR, itdWrite, if (pan3 < 0f) -pan3 * maxItdSamples else 0f, ITD_RING_SIZE)
                shadowMidL = (1f - shadowAlpha) * d3L + shadowAlpha * shadowMidL
                shadowMidR = (1f - shadowAlpha) * d3R + shadowAlpha * shadowMidR
                val sh3L = (maxOf(0f, pan3) * 0.48f + rear3 * 0.28f).coerceIn(0f, 0.75f)
                val sh3R = (maxOf(0f, -pan3) * 0.48f + rear3 * 0.28f).coerceIn(0f, 0.75f)
                val g3L = cos((pan3 + 1f) * 0.25f * PI.toFloat()) * 1.34f
                val g3R = sin((pan3 + 1f) * 0.25f * PI.toFloat()) * 1.34f
                val o3L = (d3L + (shadowMidL - d3L) * sh3L) * g3L
                val o3R = (d3R + (shadowMidR - d3R) * sh3R) * g3R

                // 4. Presence (2000-8000 Hz) binaural ITD + head-shadow orbit
                val ang4 = b4PresencePhase + b4AngRad
                val pan4 = (sin(ang4) * b4Depth).toFloat().coerceIn(-0.95f, 0.95f)
                val rear4 = ((1.0 - cos(ang4)) * 0.5 * b4Depth).toFloat()
                itdHighL[itdWrite] = b4L; itdHighR[itdWrite] = b4R
                val d4L = readRingLinear(itdHighL, itdWrite, if (pan4 > 0f) pan4 * maxItdSamples else 0f, ITD_RING_SIZE)
                val d4R = readRingLinear(itdHighR, itdWrite, if (pan4 < 0f) -pan4 * maxItdSamples else 0f, ITD_RING_SIZE)
                shadowHighL = (1f - shadowAlpha) * d4L + shadowAlpha * shadowHighL
                shadowHighR = (1f - shadowAlpha) * d4R + shadowAlpha * shadowHighR
                val sh4L = (maxOf(0f, pan4) * 0.42f + rear4 * 0.22f).coerceIn(0f, 0.68f)
                val sh4R = (maxOf(0f, -pan4) * 0.42f + rear4 * 0.22f).coerceIn(0f, 0.68f)
                val g4L = cos((pan4 + 1f) * 0.25f * PI.toFloat()) * 1.35f
                val g4R = sin((pan4 + 1f) * 0.25f * PI.toFloat()) * 1.35f
                val o4L = (d4L + (shadowHighL - d4L) * sh4L) * g4L
                val o4R = (d4R + (shadowHighR - d4R) * sh4R) * g4R

                // 5. Air / Brilliance (8000-16000 Hz) wide shimmering binaural orbit
                val ang5 = b5AirPhase + b5AngRad
                val pan5 = (sin(ang5) * b5Depth).toFloat().coerceIn(-0.96f, 0.96f)
                val rear5 = ((1.0 - cos(ang5)) * 0.5 * b5Depth).toFloat()
                itdAirL[itdWrite] = b5L; itdAirR[itdWrite] = b5R
                val d5L = readRingLinear(itdAirL, itdWrite, if (pan5 > 0f) pan5 * maxItdSamples else 0f, ITD_RING_SIZE)
                val d5R = readRingLinear(itdAirR, itdWrite, if (pan5 < 0f) -pan5 * maxItdSamples else 0f, ITD_RING_SIZE)
                shadowAirL = (1f - shadowAlpha) * d5L + shadowAlpha * shadowAirL
                shadowAirR = (1f - shadowAlpha) * d5R + shadowAlpha * shadowAirR
                val sh5L = (maxOf(0f, pan5) * 0.34f + rear5 * 0.18f).coerceIn(0f, 0.55f)
                val sh5R = (maxOf(0f, -pan5) * 0.34f + rear5 * 0.18f).coerceIn(0f, 0.55f)
                val g5L = cos((pan5 + 1f) * 0.25f * PI.toFloat()) * 1.36f
                val g5R = sin((pan5 + 1f) * 0.25f * PI.toFloat()) * 1.36f
                val o5L = (d5L + (shadowAirL - d5L) * sh5L) * g5L
                val o5R = (d5R + (shadowAirR - d5R) * sh5R) * g5R

                procL = o1L + o2L + o3L + o4L + o5L
                procR = o1R + o2R + o3R + o4R + o5R
            } else if (need3BandSplit) {
                // 4th-order Linkwitz-Riley 3-band split:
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
                        val bassAngle = lowOrbitPhase + lowAngleOffsetRad
                        val bassPan = (sin(bassAngle) * lowDepth).toFloat().coerceIn(-0.92f, 0.92f)
                        val bassGainL = sqrt(((1f - bassPan) * 0.5f).coerceIn(0.05f, 1f)) * 1.414f
                        val bassGainR = sqrt(((1f + bassPan) * 0.5f).coerceIn(0.05f, 1f)) * 1.414f
                        val outLoL = loL * bassGainL
                        val outLoR = loR * bassGainR

                        val midAngle = midOrbitPhase + midAngleOffsetRad
                        val midPan = (sin(midAngle) * midDepth).toFloat().coerceIn(-0.92f, 0.92f)
                        val midRear = ((1.0 - cos(midAngle)) * 0.5 * midDepth).toFloat()
                        val mSrcL: Float
                        val mSrcR: Float
                        if (params.imagerEnabled) {
                            mSrcL = midL; mSrcR = midR
                        } else {
                            val midMono = (midL + midR) * 0.5f
                            val midSide = (midL - midR) * 0.35f
                            mSrcL = midMono + midSide; mSrcR = midMono - midSide
                        }

                        itdMidL[itdWrite] = mSrcL; itdMidR[itdWrite] = mSrcR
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

                        val hiAngle = highOrbitPhase + highAngleOffsetRad
                        val hiPan = (sin(hiAngle) * highDepth).toFloat().coerceIn(-0.95f, 0.95f)
                        val hiRear = ((1.0 - cos(hiAngle)) * 0.5 * highDepth).toFloat()
                        itdHighL[itdWrite] = hiL; itdHighR[itdWrite] = hiR
                        val hiDelayL = if (hiPan > 0f) hiPan * maxItdSamples else 0f
                        val hiDelayR = if (hiPan < 0f) -hiPan * maxItdSamples else 0f
                        val hDelL = readRingLinear(itdHighL, itdWrite, hiDelayL, ITD_RING_SIZE)
                        val hDelR = readRingLinear(itdHighR, itdWrite, hiDelayR, ITD_RING_SIZE)

                        shadowHighL = (1f - shadowAlpha) * hDelL + shadowAlpha * shadowHighL
                        shadowHighR = (1f - shadowAlpha) * hDelR + shadowAlpha * shadowHighR
                        val hShadeL = (maxOf(0f, hiPan) * 0.40f + hiRear * 0.20f).coerceIn(0f, 0.65f)
                        val hShadeR = (maxOf(0f, -hiPan) * 0.40f + hiRear * 0.20f).coerceIn(0f, 0.65f)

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
                        val p = apply8dOrbit(sumL, sumR, orbitPhase, depth, maxItdSamples, shadowAlpha)
                        procL = p.first; procR = p.second
                    }
                    else -> {
                        procL = loL + midL + hiL
                        procR = loR + midR + hiR
                    }
                }
            } else {
                if (params.orbitMode == SpatialOrbitMode.MODE_8D) {
                    val p = apply8dOrbit(dryL, dryR, orbitPhase, depth, maxItdSamples, shadowAlpha)
                    procL = p.first; procR = p.second
                } else {
                    procL = dryL; procR = dryR
                }
            }

            // ── MASTER SOUNDSTAGE WIDENER + HEADPHONE SURROUND+ (Haas Out-of-Head Binaural Stage) ──
            if (params.headphoneSurroundPlus || stageExtra > 0.01f) {
                surroundRingL[surroundWrite] = procL
                surroundRingR[surroundWrite] = procR
                val idxL = (surroundWrite - surroundDelayL + SURROUND_RING_SIZE) and (SURROUND_RING_SIZE - 1)
                val idxR = (surroundWrite - surroundDelayR + SURROUND_RING_SIZE) and (SURROUND_RING_SIZE - 1)
                val refL = surroundRingR[idxR]
                val refR = surroundRingL[idxL]
                surroundLpL = (1f - surroundLpAlpha) * refL + surroundLpAlpha * surroundLpL
                surroundLpR = (1f - surroundLpAlpha) * refR + surroundLpAlpha * surroundLpR

                val surroundBoost = if (params.headphoneSurroundPlus) 0.28f else 0f
                val totalSideGain = (stageWidth + surroundBoost).coerceIn(1.0f, 2.45f)
                val normComp = 1.0f / (1.0f + (totalSideGain - 1.0f) * 0.18f)

                val midS = (procL + procR) * 0.5f
                val sideS = (procL - procR) * 0.5f * totalSideGain

                val haasAmt = (if (params.headphoneSurroundPlus) 0.18f else 0f) + (stageExtra * 0.14f).coerceAtMost(0.18f)
                val crossCancel = haasAmt * 0.35f

                procL = (midS + sideS) * normComp + surroundLpL * haasAmt - surroundLpR * crossCancel
                procR = (midS - sideS) * normComp + surroundLpR * haasAmt - surroundLpL * crossCancel
                surroundWrite = (surroundWrite + 1) and (SURROUND_RING_SIZE - 1)
            }

            itdWrite = (itdWrite + 1) and (ITD_RING_SIZE - 1)
            if (params.orbitMode != SpatialOrbitMode.OFF) {
                orbitPhase = wrapPhase(orbitPhase + phaseInc)
                lowOrbitPhase = wrapPhase(lowOrbitPhase + lowPhaseInc)
                midOrbitPhase = wrapPhase(midOrbitPhase + midPhaseInc)
                highOrbitPhase = wrapPhase(highOrbitPhase + highPhaseInc)
                b1SubPhase = wrapPhase(b1SubPhase + b1Inc)
                b2BassPhase = wrapPhase(b2BassPhase + b2Inc)
                b3MidPhase = wrapPhase(b3MidPhase + b3Inc)
                b4PresencePhase = wrapPhase(b4PresencePhase + b4Inc)
                b5AirPhase = wrapPhase(b5AirPhase + b5Inc)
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

    private fun wrapPhase(p: Double): Double {
        var res = p % (2.0 * PI)
        if (res < 0.0) res += 2.0 * PI
        return res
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

    private fun updateFiveBandCrossovers() {
        cachedFiveBandSr = sampleRate
        if (sampleRate <= 0) return
        val sr = sampleRate.toDouble()
        val c1 = 50.0
        val c2 = 150.0
        val c3 = 2000.0
        val c4 = minOf(8000.0, sr * 0.40)

        fb1Lp1L.setButterworthLowPass(sr, c1); fb1Lp2L.setButterworthLowPass(sr, c1)
        fb1Lp1R.setButterworthLowPass(sr, c1); fb1Lp2R.setButterworthLowPass(sr, c1)
        fb1Hp1L.setButterworthHighPass(sr, c1); fb1Hp2L.setButterworthHighPass(sr, c1)
        fb1Hp1R.setButterworthHighPass(sr, c1); fb1Hp2R.setButterworthHighPass(sr, c1)

        fb2Lp1L.setButterworthLowPass(sr, c2); fb2Lp2L.setButterworthLowPass(sr, c2)
        fb2Lp1R.setButterworthLowPass(sr, c2); fb2Lp2R.setButterworthLowPass(sr, c2)
        fb2Hp1L.setButterworthHighPass(sr, c2); fb2Hp2L.setButterworthHighPass(sr, c2)
        fb2Hp1R.setButterworthHighPass(sr, c2); fb2Hp2R.setButterworthHighPass(sr, c2)

        fb3Lp1L.setButterworthLowPass(sr, c3); fb3Lp2L.setButterworthLowPass(sr, c3)
        fb3Lp1R.setButterworthLowPass(sr, c3); fb3Lp2R.setButterworthLowPass(sr, c3)
        fb3Hp1L.setButterworthHighPass(sr, c3); fb3Hp2L.setButterworthHighPass(sr, c3)
        fb3Hp1R.setButterworthHighPass(sr, c3); fb3Hp2R.setButterworthHighPass(sr, c3)

        fb4Lp1L.setButterworthLowPass(sr, c4); fb4Lp2L.setButterworthLowPass(sr, c4)
        fb4Lp1R.setButterworthLowPass(sr, c4); fb4Lp2R.setButterworthLowPass(sr, c4)
        fb4Hp1L.setButterworthHighPass(sr, c4); fb4Hp2L.setButterworthHighPass(sr, c4)
        fb4Hp1R.setButterworthHighPass(sr, c4); fb4Hp2R.setButterworthHighPass(sr, c4)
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
                cachedFiveBandSr = -1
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
        lowOrbitPhase = 0.0
        midOrbitPhase = 0.0
        highOrbitPhase = 0.0
        b1SubPhase = 0.0
        b2BassPhase = 0.0
        b3MidPhase = 0.0
        b4PresencePhase = 0.0
        b5AirPhase = 0.0
    }

    private fun clearFilterStates() {
        lowLp1L.clear(); lowLp2L.clear(); lowLp1R.clear(); lowLp2R.clear()
        lowHp1L.clear(); lowHp2L.clear(); lowHp1R.clear(); lowHp2R.clear()
        highLp1L.clear(); highLp2L.clear(); highLp1R.clear(); highLp2R.clear()
        highHp1L.clear(); highHp2L.clear(); highHp1R.clear(); highHp2R.clear()

        fb1Lp1L.clear(); fb1Lp2L.clear(); fb1Lp1R.clear(); fb1Lp2R.clear()
        fb1Hp1L.clear(); fb1Hp2L.clear(); fb1Hp1R.clear(); fb1Hp2R.clear()
        fb2Lp1L.clear(); fb2Lp2L.clear(); fb2Lp1R.clear(); fb2Lp2R.clear()
        fb2Hp1L.clear(); fb2Hp2L.clear(); fb2Hp1R.clear(); fb2Hp2R.clear()
        fb3Lp1L.clear(); fb3Lp2L.clear(); fb3Lp1R.clear(); fb3Lp2R.clear()
        fb3Hp1L.clear(); fb3Hp2L.clear(); fb3Hp1R.clear(); fb3Hp2R.clear()
        fb4Lp1L.clear(); fb4Lp2L.clear(); fb4Lp1R.clear(); fb4Lp2R.clear()
        fb4Hp1L.clear(); fb4Hp2L.clear(); fb4Hp1R.clear(); fb4Hp2R.clear()

        itdMidL.fill(0f); itdMidR.fill(0f); itdHighL.fill(0f); itdHighR.fill(0f)
        itdAirL.fill(0f); itdAirR.fill(0f)
        surroundRingL.fill(0f); surroundRingR.fill(0f)
        itdWrite = 0; surroundWrite = 0
        shadowMidL = 0f; shadowMidR = 0f; shadowHighL = 0f; shadowHighR = 0f
        shadowAirL = 0f; shadowAirR = 0f
        surroundLpL = 0f; surroundLpR = 0f
    }

    /** Direct Form II Transposed 2nd-order Butterworth section (cascaded x2 = Linkwitz-Riley 4th-order). */
    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0

        fun setButterworthLowPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.0002, 0.45))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = k * k * norm
            b1 = 2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        fun setButterworthHighPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.0002, 0.45))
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
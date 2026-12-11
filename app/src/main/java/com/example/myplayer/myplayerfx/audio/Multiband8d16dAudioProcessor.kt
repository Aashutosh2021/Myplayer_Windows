package com.example.myplayer.myplayerfx.audio

import androidx.media3.common.C
import androidx.media3.common.Format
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
    MODE_5BAND_SPLIT("Band Split")
}

/**
 * A single fully-customizable frequency band for unrestricted Band Split spatial rotation & widening.
 * Users can enter ANY [minHz] and [maxHz] (10 Hz up to sampleRate * 0.49 Nyquist limit — e.g. 200-400,
 * 400-800, 800-1600, 1600-3200, 3200-6400, 6400-12800, or any custom range up to 96 kHz+).
 */
data class CustomSpatialBand(
    val minHz: Float,
    val maxHz: Float,
    val rotateEnabled: Boolean = true,
    val width: Float = 1.45f,
    val depth: Float = 0.85f,
    val speedHz: Float = 0.12f,
    val angleDeg: Float = 0f
) {
    companion object {
        const val MAX_BANDS = 12

        val DEFAULT_5_BANDS: List<CustomSpatialBand> = listOf(
            CustomSpatialBand(20f, 80f, rotateEnabled = true, width = 1.20f, depth = 0.65f, speedHz = 0.06f, angleDeg = 0f),
            CustomSpatialBand(80f, 250f, rotateEnabled = true, width = 1.35f, depth = 0.80f, speedHz = -0.10f, angleDeg = 72f),
            CustomSpatialBand(250f, 2000f, rotateEnabled = true, width = 1.45f, depth = 0.90f, speedHz = 0.14f, angleDeg = -144f),
            CustomSpatialBand(2000f, 7000f, rotateEnabled = true, width = 1.60f, depth = 0.92f, speedHz = -0.19f, angleDeg = 144f),
            CustomSpatialBand(7000f, 18000f, rotateEnabled = true, width = 1.80f, depth = 0.95f, speedHz = 0.25f, angleDeg = -72f),
        )

        val PRO_OCTAVE_6_BANDS: List<CustomSpatialBand> = listOf(
            CustomSpatialBand(200f, 400f, rotateEnabled = true, width = 1.35f, depth = 0.78f, speedHz = 0.07f, angleDeg = 0f),
            CustomSpatialBand(400f, 800f, rotateEnabled = true, width = 1.45f, depth = 0.84f, speedHz = -0.11f, angleDeg = 60f),
            CustomSpatialBand(800f, 1600f, rotateEnabled = true, width = 1.55f, depth = 0.88f, speedHz = 0.15f, angleDeg = 120f),
            CustomSpatialBand(1600f, 3200f, rotateEnabled = true, width = 1.65f, depth = 0.92f, speedHz = -0.19f, angleDeg = -180f),
            CustomSpatialBand(3200f, 6400f, rotateEnabled = true, width = 1.75f, depth = 0.94f, speedHz = 0.23f, angleDeg = -120f),
            CustomSpatialBand(6400f, 12800f, rotateEnabled = true, width = 1.90f, depth = 0.96f, speedHz = -0.27f, angleDeg = -60f),
        )

        fun serializeList(bands: List<CustomSpatialBand>): String =
            bands.take(MAX_BANDS).joinToString(";") { b ->
                "${b.minHz},${b.maxHz},${if (b.rotateEnabled) 1 else 0},${b.width},${b.depth},${b.speedHz},${b.angleDeg}"
            }

        fun deserializeList(raw: String?): List<CustomSpatialBand> {
            if (raw.isNullOrBlank()) return DEFAULT_5_BANDS
            val parsed = raw.split(";").mapNotNull { entry ->
                val parts = entry.split(",")
                if (parts.size < 7) return@mapNotNull null
                val minHz = parts[0].toFloatOrNull() ?: return@mapNotNull null
                val maxHz = parts[1].toFloatOrNull() ?: return@mapNotNull null
                val rot = parts[2] != "0"
                val w = parts[3].toFloatOrNull() ?: 1.45f
                val d = parts[4].toFloatOrNull() ?: 0.85f
                val s = parts[5].toFloatOrNull() ?: 0.12f
                val a = parts[6].toFloatOrNull() ?: 0f
                val lo = minOf(minHz, maxHz).coerceAtLeast(1f)
                val hi = maxOf(minHz, maxHz).coerceAtLeast(lo + 10f)
                CustomSpatialBand(
                    minHz = lo,
                    maxHz = hi,
                    rotateEnabled = rot,
                    width = w.coerceIn(0f, 2.5f),
                    depth = d.coerceIn(0f, 1f),
                    speedHz = s.coerceIn(-2.0f, 2.0f),
                    angleDeg = (((a + 180f) % 360f + 360f) % 360f - 180f).coerceIn(-180f, 180f)
                )
            }
            return parsed.ifEmpty { DEFAULT_5_BANDS }.take(MAX_BANDS)
        }
    }
}

/**
 * Parameters for MyPlayer's 8D / 16D / Unrestricted Custom Band Split Spatial Orbit
 * + 3-Band Stereo Imager + Master Soundstage Widener + Headphone Surround+ engine.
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
    // Unrestricted dynamic custom frequency bands (up to 12 simultaneous bands, any Min..Max Hz)
    val customBands: List<CustomSpatialBand> = CustomSpatialBand.DEFAULT_5_BANDS,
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

    private var pendingInFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingOutFormat = AudioProcessor.AudioFormat.NOT_SET
    private var sampleRate = 0
    private var inChannels = 0
    private var encoding = Format.NO_VALUE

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

    // Cached 3-band crossover frequencies
    private var cachedLowHz = -1f
    private var cachedHighHz = -1f

    // 4th-order Linkwitz-Riley (cascaded 2nd-order Butterworth) L/R filters for 3-band Low/Mid/High split
    private val lowLp1L = Biquad(); private val lowLp2L = Biquad()
    private val lowLp1R = Biquad(); private val lowLp2R = Biquad()
    private val lowHp1L = Biquad(); private val lowHp2L = Biquad()
    private val lowHp1R = Biquad(); private val lowHp2R = Biquad()
    // Allpass phase-compensation for Low band across the High crossover so lo + mid + hi is exact 0 dB flat
    private val lowHighApL = Biquad(); private val lowHighApR = Biquad()

    private val highLp1L = Biquad(); private val highLp2L = Biquad()
    private val highLp1R = Biquad(); private val highLp2R = Biquad()
    private val highHp1L = Biquad(); private val highHp2L = Biquad()
    private val highHp1R = Biquad(); private val highHp2R = Biquad()

    // Pre-allocated zero-GC pool of 12 phase-coherent complementary band-peel DSP channels
    private val customBandPool = Array(CustomSpatialBand.MAX_BANDS) { CustomBandDspUnit() }

    // Binaural ITD micro-delay rings for 8D/16D modes (512 samples covers 0.68ms up to 384 kHz!)
    private val itdMidL = FloatArray(ITD_RING_SIZE)
    private val itdMidR = FloatArray(ITD_RING_SIZE)
    private val itdHighL = FloatArray(ITD_RING_SIZE)
    private val itdHighR = FloatArray(ITD_RING_SIZE)
    private var itdWrite = 0

    // 1-pole far-ear head-shadow low-pass state for 8D/16D
    private var shadowMidL = 0f; private var shadowMidR = 0f
    private var shadowHighL = 0f; private var shadowHighR = 0f

    // Headphone Surround+ & Soundstage Widener Haas early-reflection delay line
    private val surroundRingL = FloatArray(SURROUND_RING_SIZE)
    private val surroundRingR = FloatArray(SURROUND_RING_SIZE)
    private var surroundWrite = 0
    private var surroundLpL = 0f
    private var surroundLpR = 0f

    // Built-in PCM stereo 8D room ambience ring
    private val roomRingL = FloatArray(ROOM_RING_SIZE)
    private val roomRingR = FloatArray(ROOM_RING_SIZE)
    private var roomWrite = 0
    private var roomLpL = 0f
    private var roomLpR = 0f

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supportedEncoding || inputAudioFormat.channelCount !in 1..2) {
            pendingInFormat = AudioProcessor.AudioFormat.NOT_SET
            pendingOutFormat = AudioProcessor.AudioFormat.NOT_SET
            return AudioProcessor.AudioFormat.NOT_SET
        }
        pendingInFormat = inputAudioFormat
        // Upmix 1ch mono to 2ch stereo so mono songs/podcasts orbit in full 3D stereo!
        pendingOutFormat = AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            2,
            inputAudioFormat.encoding
        )
        return pendingOutFormat
    }

    override fun isActive(): Boolean = pendingOutFormat != AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (sampleRate <= 0 || inChannels !in 1..2) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val isFloat = encoding == C.ENCODING_PCM_FLOAT
        val bps = if (isFloat) 4 else 2
        val inFrameBytes = inChannels * bps
        val frames = bytes / inFrameBytes
        if (frames <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val outBytes = frames * 2 * bps

        val params = service.imager8d
        if (service.bitPerfectBypass || (!params.isAnyActive && wetMix <= 0.0001f)) {
            val out = replaceOutputBuffer(outBytes)
            if (inChannels == 2) {
                out.put(inputBuffer)
            } else {
                if (isFloat) {
                    for (f in 0 until frames) {
                        val s = inputBuffer.float
                        out.putFloat(s)
                        out.putFloat(s)
                    }
                } else {
                    for (f in 0 until frames) {
                        val s = inputBuffer.short
                        out.putShort(s)
                        out.putShort(s)
                    }
                }
            }
            if (inputBuffer.hasRemaining()) inputBuffer.position(inputBuffer.limit())
            out.flip()
            return
        }

        val nyq3Band = (sampleRate * 0.45f).coerceAtLeast(1000f)
        val lowHz = params.lowCrossoverHz.finiteOr(160f).coerceIn(40f, minOf(1000f, nyq3Band * 0.4f))
        val highMax = minOf(16_000f, nyq3Band)
        val highMin = maxOf(lowHz + 200f, 800f).coerceAtMost(highMax)
        val highHz = params.highCrossoverHz.finiteOr(3565f).coerceIn(highMin, highMax)
        if (abs(lowHz - cachedLowHz) > 0.5f || abs(highHz - cachedHighHz) > 0.5f) {
            updateCrossovers(lowHz, highHz)
        }

        val isCustomSplit = params.orbitMode == SpatialOrbitMode.MODE_5BAND_SPLIT
        val activeBands = if (isCustomSplit) params.customBands.take(CustomSpatialBand.MAX_BANDS) else emptyList()
        val bandCount = activeBands.size

        if (isCustomSplit && bandCount > 0) {
            val sr = sampleRate.toDouble()
            val nyqMax = (sampleRate * 0.49f).coerceAtLeast(1000f)
            for (i in 0 until bandCount) {
                val b = activeBands[i]
                val rawA = b.minHz.finiteOr(200f)
                val rawB = b.maxHz.finiteOr(rawA + 200f)
                val lo = minOf(rawA, rawB)
                val hi = maxOf(rawA, rawB)
                val safeMax = hi.coerceIn(25f, nyqMax)
                val safeMin = lo.coerceIn(10f, (safeMax - 15f).coerceAtLeast(10f))
                customBandPool[i].configure(
                    sr = sr,
                    minHz = safeMin,
                    maxHz = safeMax,
                    rotateEnabled = b.rotateEnabled,
                    width = b.width.finiteOr(1.45f).coerceIn(0f, 2.5f),
                    depth = b.depth.finiteOr(0.85f).coerceIn(0f, 1f),
                    speedHz = b.speedHz.finiteOr(0.12f).coerceIn(-2.0f, 2.0f),
                    angleDeg = b.angleDeg.finiteOr(0f).coerceIn(-180f, 180f)
                )
            }
        }

        val out = replaceOutputBuffer(outBytes)
        val scale16 = 1f / 32768f

        val targetWet = if (params.isAnyActive) 1f else 0f
        val wetStep = 1f / (sampleRate * 0.06f).coerceAtLeast(1f)

        val need3BandImager = params.imagerEnabled
        val need3BandFor16d = params.orbitMode == SpatialOrbitMode.MODE_16D
        val lowW = if (need3BandImager) params.lowWidth.finiteOr(0f).coerceIn(0f, 2f) else 1f
        val midW = if (need3BandImager) params.midWidth.finiteOr(1f).coerceIn(0f, 2f) else 1f
        val highW = if (need3BandImager) params.highWidth.finiteOr(1f).coerceIn(0f, 2f) else 1f

        val stageWidth = params.soundstageWidth.finiteOr(1.0f).coerceIn(1.0f, 2.2f)
        val stageExtra = (stageWidth - 1.0f).coerceAtLeast(0f)

        val orbitSpeed = params.orbitSpeedHz.finiteOr(0.12f).coerceIn(0.01f, 2.0f).toDouble()
        val phaseInc = (2.0 * PI * orbitSpeed) / sampleRate.toDouble()

        val rawLowSpd = params.lowOrbitSpeedHz.finiteOr(0.06f).coerceIn(-2.0f, 2.0f)
        val rawMidSpd = params.midOrbitSpeedHz.finiteOr(0.12f).coerceIn(-2.0f, 2.0f)
        val rawHighSpd = params.highOrbitSpeedHz.finiteOr(-0.16f).coerceIn(-2.0f, 2.0f)
        if (abs(rawLowSpd) < 0.005f) lowOrbitPhase = 0.0
        if (abs(rawMidSpd) < 0.005f) midOrbitPhase = 0.0
        if (abs(rawHighSpd) < 0.005f) highOrbitPhase = 0.0
        val lowPhaseInc = if (abs(rawLowSpd) < 0.005f) 0.0 else (2.0 * PI * rawLowSpd.toDouble()) / sampleRate.toDouble()
        val midPhaseInc = if (abs(rawMidSpd) < 0.005f) 0.0 else (2.0 * PI * rawMidSpd.toDouble()) / sampleRate.toDouble()
        val highPhaseInc = if (abs(rawHighSpd) < 0.005f) 0.0 else (2.0 * PI * rawHighSpd.toDouble()) / sampleRate.toDouble()

        val depth = params.orbitDepth.finiteOr(0.85f).coerceIn(0f, 1f)
        val lowDepth = params.lowOrbitDepth.finiteOr(0.22f).coerceIn(0f, 1f)
        val midDepth = params.midOrbitDepth.finiteOr(0.85f).coerceIn(0f, 1f)
        val highDepth = params.highOrbitDepth.finiteOr(0.85f).coerceIn(0f, 1f)

        val lowAngleOffsetRad = Math.toRadians(params.lowOrbitAngleDeg.finiteOr(0f).coerceIn(-180f, 180f).toDouble())
        val midAngleOffsetRad = Math.toRadians(params.midOrbitAngleDeg.finiteOr(0f).coerceIn(-180f, 180f).toDouble())
        val highAngleOffsetRad = Math.toRadians(params.highOrbitAngleDeg.finiteOr(120f).coerceIn(-180f, 180f).toDouble())

        val maxItdSamples = (0.00068f * sampleRate).coerceIn(2f, (ITD_RING_SIZE - 4).toFloat())
        val shadowAlpha = exp(-2.0 * PI * 2800.0 / sampleRate).toFloat()

        val surroundDelayL = (0.0098f * sampleRate).toInt().coerceIn(8, SURROUND_RING_SIZE - 4)
        val surroundDelayR = (0.0142f * sampleRate).toInt().coerceIn(8, SURROUND_RING_SIZE - 4)
        val surroundLpAlpha = exp(-2.0 * PI * 4600.0 / sampleRate).toFloat()

        // Smooth PCM 8D room ambience (active when orbit is active and 8D Room Reverb > 0%)
        val eightDPcmRoom = if (params.orbitMode != SpatialOrbitMode.OFF && service.eightD.enabled) {
            service.eightD.reverbLevel.finiteOr(0f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val roomDelay1L = (0.0173f * sampleRate).toInt().coerceIn(16, ROOM_RING_SIZE - 8)
        val roomDelay2L = (0.0317f * sampleRate).toInt().coerceIn(16, ROOM_RING_SIZE - 8)
        val roomDelay1R = (0.0211f * sampleRate).toInt().coerceIn(16, ROOM_RING_SIZE - 8)
        val roomDelay2R = (0.0379f * sampleRate).toInt().coerceIn(16, ROOM_RING_SIZE - 8)
        val roomFeedback = (0.18f + eightDPcmRoom * 0.34f).coerceIn(0f, 0.54f)
        val roomWet = eightDPcmRoom * 0.22f
        val roomLpAlpha = exp(-2.0 * PI * 5200.0 / sampleRate).toFloat()

        for (f in 0 until frames) {
            val dryL: Float
            val dryR: Float
            if (isFloat) {
                if (inChannels == 2) {
                    dryL = inputBuffer.float.finiteOr(0f)
                    dryR = inputBuffer.float.finiteOr(0f)
                } else {
                    val m = inputBuffer.float.finiteOr(0f)
                    dryL = m; dryR = m
                }
            } else {
                if (inChannels == 2) {
                    dryL = inputBuffer.short * scale16
                    dryR = inputBuffer.short * scale16
                } else {
                    val m = inputBuffer.short * scale16
                    dryL = m; dryR = m
                }
            }

            wetMix = if (targetWet > wetMix) minOf(targetWet, wetMix + wetStep)
            else maxOf(targetWet, wetMix - wetStep)

            var stageInL = dryL
            var stageInR = dryR
            var loL = 0f; var loR = 0f
            var midL = 0f; var midR = 0f
            var hiL = 0f; var hiR = 0f

            if (need3BandImager || need3BandFor16d) {
                val rawLoL = lowLp2L.process(lowLp1L.process(dryL))
                val rawLoR = lowLp2R.process(lowLp1R.process(dryR))
                loL = lowHighApL.process(rawLoL)
                loR = lowHighApR.process(rawLoR)

                val restL = lowHp2L.process(lowHp1L.process(dryL))
                val restR = lowHp2R.process(lowHp1R.process(dryR))

                midL = highLp2L.process(highLp1L.process(restL))
                midR = highLp2R.process(highLp1R.process(restR))
                hiL = highHp2L.process(highHp1L.process(restL))
                hiR = highHp2R.process(highHp1R.process(restR))

                if (need3BandImager) {
                    val loM = (loL + loR) * 0.5f; val loS = (loL - loR) * 0.5f * lowW
                    loL = loM + loS; loR = loM - loS

                    val miM = (midL + midR) * 0.5f; val miS = (midL - midR) * 0.5f * midW
                    midL = miM + miS; midR = miM - miS

                    val hiM = (hiL + hiR) * 0.5f; val hiS = (hiL - hiR) * 0.5f * highW
                    hiL = hiM + hiS; hiR = hiM - hiS
                }

                stageInL = loL + midL + hiL
                stageInR = loR + midR + hiR
            }

            var procL: Float
            var procR: Float

            if (isCustomSplit && bandCount > 0) {
                var remL = stageInL
                var remR = stageInR
                var accWetL = 0f
                var accWetR = 0f

                for (i in 0 until bandCount) {
                    val unit = customBandPool[i]
                    unit.processPeel(remL, remR, accWetL, accWetR, itdWrite, maxItdSamples, shadowAlpha)
                    remL = unit.remOutL
                    remR = unit.remOutR
                    accWetL = unit.accWetOutL
                    accWetR = unit.accWetOutR
                }

                procL = remL + accWetL
                procR = remR + accWetR
            } else if (need3BandFor16d) {
                val bassAngle = lowOrbitPhase + lowAngleOffsetRad
                val bassPan = (sin(bassAngle) * lowDepth).toFloat().coerceIn(-0.95f, 0.95f)
                val loMono = (loL + loR) * 0.5f
                val loFold = (0.72f * lowDepth).coerceIn(0f, 0.88f)
                val bSrcL = loL + (loMono - loL) * loFold
                val bSrcR = loR + (loMono - loR) * loFold
                val bassGainL = sqrt(((1f - bassPan) * 0.5f).coerceIn(0.04f, 1f)) * 1.414f
                val bassGainR = sqrt(((1f + bassPan) * 0.5f).coerceIn(0.04f, 1f)) * 1.414f
                val outLoL = bSrcL * bassGainL
                val outLoR = bSrcR * bassGainR

                val midAngle = midOrbitPhase + midAngleOffsetRad
                val midPan = (sin(midAngle) * midDepth).toFloat().coerceIn(-0.95f, 0.95f)
                val midRear = ((1.0 - cos(midAngle)) * 0.5 * midDepth).toFloat()
                val midMono = (midL + midR) * 0.5f
                val midFold = (0.70f * midDepth).coerceIn(0f, 0.85f)
                val mSrcL = midL + (midMono - midL) * midFold
                val mSrcR = midR + (midMono - midR) * midFold

                itdMidL[itdWrite] = mSrcL; itdMidR[itdWrite] = mSrcR
                val midDelayL = if (midPan > 0f) midPan * maxItdSamples else 0f
                val midDelayR = if (midPan < 0f) -midPan * maxItdSamples else 0f
                val mDelL = readRingLinear(itdMidL, itdWrite, midDelayL, ITD_RING_SIZE)
                val mDelR = readRingLinear(itdMidR, itdWrite, midDelayR, ITD_RING_SIZE)

                shadowMidL = (1f - shadowAlpha) * mDelL + shadowAlpha * shadowMidL
                shadowMidR = (1f - shadowAlpha) * mDelR + shadowAlpha * shadowMidR
                val mShadeL = (maxOf(0f, midPan) * 0.55f + midRear * 0.30f).coerceIn(0f, 0.80f)
                val mShadeR = (maxOf(0f, -midPan) * 0.55f + midRear * 0.30f).coerceIn(0f, 0.80f)

                val mGainL = cos((midPan + 1f) * 0.25f * PI.toFloat()) * 1.34f
                val mGainR = sin((midPan + 1f) * 0.25f * PI.toFloat()) * 1.34f
                val outMidL = (mDelL + (shadowMidL - mDelL) * mShadeL) * mGainL
                val outMidR = (mDelR + (shadowMidR - mDelR) * mShadeR) * mGainR

                val hiAngle = highOrbitPhase + highAngleOffsetRad
                val hiPan = (sin(hiAngle) * highDepth).toFloat().coerceIn(-0.96f, 0.96f)
                val hiRear = ((1.0 - cos(hiAngle)) * 0.5 * highDepth).toFloat()
                val hiMono = (hiL + hiR) * 0.5f
                val hiFold = (0.70f * highDepth).coerceIn(0f, 0.85f)
                val hSrcL = hiL + (hiMono - hiL) * hiFold
                val hSrcR = hiR + (hiMono - hiR) * hiFold

                itdHighL[itdWrite] = hSrcL; itdHighR[itdWrite] = hSrcR
                val hiDelayL = if (hiPan > 0f) hiPan * maxItdSamples else 0f
                val hiDelayR = if (hiPan < 0f) -hiPan * maxItdSamples else 0f
                val hDelL = readRingLinear(itdHighL, itdWrite, hiDelayL, ITD_RING_SIZE)
                val hDelR = readRingLinear(itdHighR, itdWrite, hiDelayR, ITD_RING_SIZE)

                shadowHighL = (1f - shadowAlpha) * hDelL + shadowAlpha * shadowHighL
                shadowHighR = (1f - shadowAlpha) * hDelR + shadowAlpha * shadowHighR
                val hShadeL = (maxOf(0f, hiPan) * 0.42f + hiRear * 0.22f).coerceIn(0f, 0.68f)
                val hShadeR = (maxOf(0f, -hiPan) * 0.42f + hiRear * 0.22f).coerceIn(0f, 0.68f)

                val hGainL = cos((hiPan + 1f) * 0.25f * PI.toFloat()) * 1.36f
                val hGainR = sin((hiPan + 1f) * 0.25f * PI.toFloat()) * 1.36f
                val outHiL = (hDelL + (shadowHighL - hDelL) * hShadeL) * hGainL
                val outHiR = (hDelR + (shadowHighR - hDelR) * hShadeR) * hGainR

                procL = outLoL + outMidL + outHiL
                procR = outLoR + outMidR + outHiR
            } else if (params.orbitMode == SpatialOrbitMode.MODE_8D) {
                val p = apply8dOrbit(stageInL, stageInR, orbitPhase, depth, maxItdSamples, shadowAlpha)
                procL = p.first; procR = p.second
            } else {
                procL = stageInL
                procR = stageInR
            }

            // Built-in 8D binaural room ambience
            if (eightDPcmRoom > 0.005f) {
                val r1L = roomRingL[(roomWrite - roomDelay1L + ROOM_RING_SIZE) and (ROOM_RING_SIZE - 1)]
                val r2L = roomRingR[(roomWrite - roomDelay2L + ROOM_RING_SIZE) and (ROOM_RING_SIZE - 1)]
                val r1R = roomRingR[(roomWrite - roomDelay1R + ROOM_RING_SIZE) and (ROOM_RING_SIZE - 1)]
                val r2R = roomRingL[(roomWrite - roomDelay2R + ROOM_RING_SIZE) and (ROOM_RING_SIZE - 1)]
                val tailL = (r1L * 0.68f + r2L * 0.32f)
                val tailR = (r1R * 0.68f + r2R * 0.32f)
                roomLpL = (1f - roomLpAlpha) * tailL + roomLpAlpha * roomLpL
                roomLpR = (1f - roomLpAlpha) * tailR + roomLpAlpha * roomLpR
                roomRingL[roomWrite] = (procL * 0.55f + roomLpL * roomFeedback).coerceIn(-2f, 2f)
                roomRingR[roomWrite] = (procR * 0.55f + roomLpR * roomFeedback).coerceIn(-2f, 2f)
                procL += roomLpL * roomWet
                procR += roomLpR * roomWet
                roomWrite = (roomWrite + 1) and (ROOM_RING_SIZE - 1)
            }

            // Master Soundstage Widener + Headphone Surround+ (Haas Out-of-Head Binaural Stage)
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
            }

            val finalL = dryL + (procL - dryL) * wetMix
            val finalR = dryR + (procR - dryR) * wetMix
            if (isFloat) {
                out.putFloat(softClipFloat(finalL))
                out.putFloat(softClipFloat(finalR))
            } else {
                out.putShort(toPcm(finalL))
                out.putShort(toPcm(finalR))
            }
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
        val pan = (sin(phase) * depth).toFloat().coerceIn(-0.95f, 0.95f)
        val rear = ((1.0 - cos(phase)) * 0.5 * depth).toFloat()
        val mono = (inL + inR) * 0.5f
        val fold = (0.70f * depth).coerceIn(0f, 0.85f)
        val srcL = inL + (mono - inL) * fold
        val srcR = inR + (mono - inR) * fold

        itdMidL[itdWrite] = srcL
        itdMidR[itdWrite] = srcR
        val delayL = if (pan > 0f) pan * maxItdSamples else 0f
        val delayR = if (pan < 0f) -pan * maxItdSamples else 0f
        val delL = readRingLinear(itdMidL, itdWrite, delayL, ITD_RING_SIZE)
        val delR = readRingLinear(itdMidR, itdWrite, delayR, ITD_RING_SIZE)

        shadowMidL = (1f - shadowAlpha) * delL + shadowAlpha * shadowMidL
        shadowMidR = (1f - shadowAlpha) * delR + shadowAlpha * shadowMidR
        val shadeL = (maxOf(0f, pan) * 0.52f + rear * 0.30f).coerceIn(0f, 0.78f)
        val shadeR = (maxOf(0f, -pan) * 0.52f + rear * 0.30f).coerceIn(0f, 0.78f)

        val gainL = cos((pan + 1f) * 0.25f * PI.toFloat()) * 1.34f
        val gainR = sin((pan + 1f) * 0.25f * PI.toFloat()) * 1.34f
        val outL = (delL + (shadowMidL - delL) * shadeL) * gainL
        val outR = (delR + (shadowMidR - delR) * shadeR) * gainR
        return outL to outR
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

        lowHighApL.setButterworthAllPass2(sr, highHz.toDouble())
        lowHighApR.setButterworthAllPass2(sr, highHz.toDouble())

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
        val format = pendingInFormat
        if (format != AudioProcessor.AudioFormat.NOT_SET) {
            if (format.sampleRate != sampleRate || format.channelCount != inChannels || format.encoding != encoding) {
                sampleRate = format.sampleRate
                inChannels = format.channelCount
                encoding = format.encoding
                cachedLowHz = -1f
                cachedHighHz = -1f
                for (unit in customBandPool) unit.invalidateCache()
            }
        }
        clearFilterStates()
        wetMix = if (service.imager8d.isAnyActive) 1f else 0f
    }

    override fun reset() {
        flush()
        pendingInFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingOutFormat = AudioProcessor.AudioFormat.NOT_SET
        sampleRate = 0
        inChannels = 0
        encoding = Format.NO_VALUE
        orbitPhase = 0.0
        lowOrbitPhase = 0.0
        midOrbitPhase = 0.0
        highOrbitPhase = 0.0
        for (unit in customBandPool) unit.resetPhase()
    }

    private fun clearFilterStates() {
        lowLp1L.clear(); lowLp2L.clear(); lowLp1R.clear(); lowLp2R.clear()
        lowHp1L.clear(); lowHp2L.clear(); lowHp1R.clear(); lowHp2R.clear()
        lowHighApL.clear(); lowHighApR.clear()
        highLp1L.clear(); highLp2L.clear(); highLp1R.clear(); highLp2R.clear()
        highHp1L.clear(); highHp2L.clear(); highHp1R.clear(); highHp2R.clear()

        for (unit in customBandPool) unit.clear()

        itdMidL.fill(0f); itdMidR.fill(0f); itdHighL.fill(0f); itdHighR.fill(0f)
        surroundRingL.fill(0f); surroundRingR.fill(0f)
        roomRingL.fill(0f); roomRingR.fill(0f)
        itdWrite = 0; surroundWrite = 0; roomWrite = 0
        shadowMidL = 0f; shadowMidR = 0f; shadowHighL = 0f; shadowHighR = 0f
        surroundLpL = 0f; surroundLpR = 0f; roomLpL = 0f; roomLpR = 0f
    }

    /**
     * Phase-coherent complementary band-peel DSP unit for an arbitrary [minHz..maxHz] custom band.
     */
    private class CustomBandDspUnit {
        private val minLp1L = Biquad(); private val minLp2L = Biquad()
        private val minLp1R = Biquad(); private val minLp2R = Biquad()
        private val minHp1L = Biquad(); private val minHp2L = Biquad()
        private val minHp1R = Biquad(); private val minHp2R = Biquad()

        private val maxLp1L = Biquad(); private val maxLp2L = Biquad()
        private val maxLp1R = Biquad(); private val maxLp2R = Biquad()
        private val maxHp1L = Biquad(); private val maxHp2L = Biquad()
        private val maxHp1R = Biquad(); private val maxHp2R = Biquad()
        private val maxApL = Biquad(); private val maxApR = Biquad()
        private val accMinApL = Biquad(); private val accMinApR = Biquad()
        private val accMaxApL = Biquad(); private val accMaxApR = Biquad()

        private val itdL = FloatArray(ITD_RING_SIZE)
        private val itdR = FloatArray(ITD_RING_SIZE)
        private var shadowL = 0f
        private var shadowR = 0f

        private var cachedSr = -1.0
        private var cachedMinHz = -1f
        private var cachedMaxHz = -1f
        private var useHp = false
        private var useLp = false

        private var rotateEnabled = true
        private var width = 1.45f
        private var depth = 0.85f
        private var phaseInc = 0.0
        private var angleOffsetRad = 0.0
        private var hasStaticAngle = false
        private var phase = 0.0
        private var useBinauralItd = true

        var remOutL = 0f; private set
        var remOutR = 0f; private set
        var outL = 0f; private set
        var outR = 0f; private set
        var accWetOutL = 0f; private set
        var accWetOutR = 0f; private set

        fun configure(
            sr: Double,
            minHz: Float,
            maxHz: Float,
            rotateEnabled: Boolean,
            width: Float,
            depth: Float,
            speedHz: Float,
            angleDeg: Float
        ) {
            this.rotateEnabled = rotateEnabled
            this.width = width
            this.depth = depth
            val fixedSpeed = !rotateEnabled || abs(speedHz) < 0.005f
            if (fixedSpeed) {
                this.phase = 0.0
                this.phaseInc = 0.0
            } else {
                this.phaseInc = (2.0 * PI * speedHz.toDouble()) / sr
            }
            this.angleOffsetRad = Math.toRadians(angleDeg.toDouble())
            this.hasStaticAngle = abs(angleDeg) > 0.5f
            this.useBinauralItd = maxHz > 120f

            if (sr != cachedSr || abs(minHz - cachedMinHz) > 0.5f || abs(maxHz - cachedMaxHz) > 0.5f) {
                val srChanged = sr != cachedSr
                cachedSr = sr
                cachedMinHz = minHz
                cachedMaxHz = maxHz
                useHp = minHz > 16f
                useLp = maxHz < (sr * 0.485)
                if (srChanged) clear()
                if (useHp) {
                    minLp1L.setButterworthLowPass(sr, minHz.toDouble()); minLp2L.setButterworthLowPass(sr, minHz.toDouble())
                    minLp1R.setButterworthLowPass(sr, minHz.toDouble()); minLp2R.setButterworthLowPass(sr, minHz.toDouble())
                    minHp1L.setButterworthHighPass(sr, minHz.toDouble()); minHp2L.setButterworthHighPass(sr, minHz.toDouble())
                    minHp1R.setButterworthHighPass(sr, minHz.toDouble()); minHp2R.setButterworthHighPass(sr, minHz.toDouble())
                    accMinApL.setButterworthAllPass2(sr, minHz.toDouble())
                    accMinApR.setButterworthAllPass2(sr, minHz.toDouble())
                }
                if (useLp) {
                    maxLp1L.setButterworthLowPass(sr, maxHz.toDouble()); maxLp2L.setButterworthLowPass(sr, maxHz.toDouble())
                    maxLp1R.setButterworthLowPass(sr, maxHz.toDouble()); maxLp2R.setButterworthLowPass(sr, maxHz.toDouble())
                    maxHp1L.setButterworthHighPass(sr, maxHz.toDouble()); maxHp2L.setButterworthHighPass(sr, maxHz.toDouble())
                    maxHp1R.setButterworthHighPass(sr, maxHz.toDouble()); maxHp2R.setButterworthHighPass(sr, maxHz.toDouble())
                    maxApL.setButterworthAllPass2(sr, maxHz.toDouble())
                    maxApR.setButterworthAllPass2(sr, maxHz.toDouble())
                    accMaxApL.setButterworthAllPass2(sr, maxHz.toDouble())
                    accMaxApR.setButterworthAllPass2(sr, maxHz.toDouble())
                }
            }
        }

        fun processPeel(
            inL: Float,
            inR: Float,
            prevWetL: Float,
            prevWetR: Float,
            itdWrite: Int,
            maxItdSamples: Float,
            shadowAlpha: Float
        ) {
            var alignedPrevWetL = prevWetL
            var alignedPrevWetR = prevWetR
            if (useHp) {
                alignedPrevWetL = accMinApL.process(alignedPrevWetL)
                alignedPrevWetR = accMinApR.process(alignedPrevWetR)
            }
            if (useLp) {
                alignedPrevWetL = accMaxApL.process(alignedPrevWetL)
                alignedPrevWetR = accMaxApR.process(alignedPrevWetR)
            }
            val belowL: Float
            val belowR: Float
            val aboveL: Float
            val aboveR: Float
            if (useHp) {
                belowL = minLp2L.process(minLp1L.process(inL))
                belowR = minLp2R.process(minLp1R.process(inR))
                aboveL = minHp2L.process(minHp1L.process(inL))
                aboveR = minHp2R.process(minHp1R.process(inR))
            } else {
                belowL = 0f; belowR = 0f
                aboveL = inL; aboveR = inR
            }

            val bL: Float
            val bR: Float
            if (useLp) {
                bL = maxLp2L.process(maxLp1L.process(aboveL))
                bR = maxLp2R.process(maxLp1R.process(aboveR))
                val hiRemL = maxHp2L.process(maxHp1L.process(aboveL))
                val hiRemR = maxHp2R.process(maxHp1R.process(aboveR))
                val alignedBelowL = if (useHp) maxApL.process(belowL) else 0f
                val alignedBelowR = if (useHp) maxApR.process(belowR) else 0f
                remOutL = alignedBelowL + hiRemL
                remOutR = alignedBelowR + hiRemR
            } else {
                bL = aboveL
                bR = aboveR
                remOutL = belowL
                remOutR = belowR
            }

            val mid = (bL + bR) * 0.5f
            val side = (bL - bR) * 0.5f * width
            val wL = mid + side
            val wR = mid - side

            val shouldSpatialize = depth > 0.001f && (rotateEnabled || hasStaticAngle)
            if (!shouldSpatialize) {
                itdL[itdWrite] = wL
                itdR[itdWrite] = wR
                outL = wL
                outR = wR
                accWetOutL = alignedPrevWetL + outL
                accWetOutR = alignedPrevWetR + outR
                return
            }

            val fold = (0.70f * depth).coerceIn(0f, 0.85f)
            val srcL = wL + (mid - wL) * fold
            val srcR = wR + (mid - wR) * fold
            itdL[itdWrite] = srcL
            itdR[itdWrite] = srcR

            val ang = phase + angleOffsetRad
            if (!useBinauralItd) {
                val pan = (sin(ang) * depth).toFloat().coerceIn(-0.95f, 0.95f)
                val gL = sqrt(((1f - pan) * 0.5f).coerceIn(0.04f, 1f)) * 1.414f
                val gR = sqrt(((1f + pan) * 0.5f).coerceIn(0.04f, 1f)) * 1.414f
                outL = srcL * gL
                outR = srcR * gR
            } else {
                val pan = (sin(ang) * depth).toFloat().coerceIn(-0.96f, 0.96f)
                val rear = ((1.0 - cos(ang)) * 0.5 * depth).toFloat()
                val dL = readRingLinear(itdL, itdWrite, if (pan > 0f) pan * maxItdSamples else 0f, ITD_RING_SIZE)
                val dR = readRingLinear(itdR, itdWrite, if (pan < 0f) -pan * maxItdSamples else 0f, ITD_RING_SIZE)
                shadowL = (1f - shadowAlpha) * dL + shadowAlpha * shadowL
                shadowR = (1f - shadowAlpha) * dR + shadowAlpha * shadowR
                val shL = (maxOf(0f, pan) * 0.46f + rear * 0.24f).coerceIn(0f, 0.72f)
                val shR = (maxOf(0f, -pan) * 0.46f + rear * 0.24f).coerceIn(0f, 0.72f)
                val gL = cos((pan + 1f) * 0.25f * PI.toFloat()) * 1.35f
                val gR = sin((pan + 1f) * 0.25f * PI.toFloat()) * 1.35f
                outL = (dL + (shadowL - dL) * shL) * gL
                outR = (dR + (shadowR - dR) * shR) * gR
            }

            if (phaseInc != 0.0) {
                phase = wrapPhase(phase + phaseInc)
            }
            accWetOutL = alignedPrevWetL + outL
            accWetOutR = alignedPrevWetR + outR
        }

        fun invalidateCache() {
            cachedSr = -1.0
        }

        fun resetPhase() {
            phase = 0.0
        }

        fun clear() {
            minLp1L.clear(); minLp2L.clear(); minLp1R.clear(); minLp2R.clear()
            minHp1L.clear(); minHp2L.clear(); minHp1R.clear(); minHp2R.clear()
            maxLp1L.clear(); maxLp2L.clear(); maxLp1R.clear(); maxLp2R.clear()
            maxHp1L.clear(); maxHp2L.clear(); maxHp1R.clear(); maxHp2R.clear()
            maxApL.clear(); maxApR.clear()
            accMinApL.clear(); accMinApR.clear()
            accMaxApL.clear(); accMaxApR.clear()
            itdL.fill(0f); itdR.fill(0f)
            shadowL = 0f; shadowR = 0f
            remOutL = 0f; remOutR = 0f; outL = 0f; outR = 0f
            accWetOutL = 0f; accWetOutR = 0f
        }
    }

    /** Direct Form II Transposed 2nd-order Butterworth / AllPass section (cascaded x2 = Linkwitz-Riley 4th-order). */
    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0

        fun setButterworthLowPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.00005, 0.49))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = k * k * norm
            b1 = 2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        fun setButterworthHighPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.00005, 0.49))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = 1.0 * norm
            b1 = -2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        /** Exact discrete-time 2nd-order AllPass equal to `LP_LR4(z) + HP_LR4(z)`. */
        fun setButterworthAllPass2(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.00005, 0.49))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            val a1Val = 2.0 * (k * k - 1.0) * norm
            val a2Val = (1.0 - SQRT2 * k + k * k) * norm
            b0 = a2Val
            b1 = a1Val
            b2 = 1.0
            a1 = a1Val
            a2 = a2Val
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
        private const val ITD_RING_SIZE = 512 // power of 2 (covers 0.68ms ITD up to 384 kHz)
        private const val SURROUND_RING_SIZE = 8192 // power of 2 (covers 14.2ms Haas up to 384 kHz)
        private const val ROOM_RING_SIZE = 16384 // power of 2 (covers ~38ms room reflections up to 384 kHz)
        private const val KNEE = 0.90f

        private fun wrapPhase(p: Double): Double {
            var res = p % (2.0 * PI)
            if (res < 0.0) res += 2.0 * PI
            return res
        }

        private fun readRingLinear(ring: FloatArray, writeIdx: Int, delaySamples: Float, size: Int): Float {
            val d = delaySamples.coerceIn(0f, (size - 2).toFloat())
            val base = d.toInt()
            val frac = d - base
            val mask = size - 1
            val i0 = (writeIdx - base + size) and mask
            val i1 = (i0 - 1 + size) and mask
            return ring[i0] + (ring[i1] - ring[i0]) * frac
        }

        private fun Float.finiteOr(default: Float): Float = if (isFinite()) this else default

        private fun softClipFloat(x: Float): Float {
            if (!x.isFinite()) return 0f
            val ax = abs(x)
            return if (ax <= KNEE) {
                x
            } else {
                val sign = if (x >= 0f) 1f else -1f
                sign * (KNEE + (1f - KNEE) * tanh((ax - KNEE) / (1f - KNEE)))
            }.coerceIn(-1f, 1f)
        }

        private fun toPcm(x: Float): Short {
            val clipped = softClipFloat(x)
            return (clipped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

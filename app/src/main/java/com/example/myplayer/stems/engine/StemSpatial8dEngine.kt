package com.example.myplayer.stems.engine

import com.example.myplayer.stems.model.StemType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 3D / 8D binaural spatial motion trajectories tailored for headphones, earbuds, and IEMs.
 */
enum class StemSpatialMotionMode(
    val label: String,
    val description: String
) {
    FULL_8D_DOME(
        label = "Full 8D Dome",
        description = "Left \u2194 Right, Front \u2194 Back & Overhead arcs around your head"
    ),
    ORBIT_360(
        label = "360\u00B0 Orbit",
        description = "Smooth full-circle surround around your ears"
    ),
    OVERHEAD_ARC(
        label = "Overhead Arc",
        description = "Sweeps above your head Left \u2194 Right and Front \u2194 Back"
    ),
    FRONT_BACK_SWEEP(
        label = "Front \u2194 Back",
        description = "Passes directly from front to behind your head and back"
    ),
    MULTI_STEM_3D(
        label = "Multi-Stem 3D",
        description = "Vocals, Drums, Bass & Music move along independent 3D paths"
    ),
    MANUAL_CUSTOM(
        label = "Manual 8D",
        description = "Set custom From \u2192 To paths, fixed spots, height & speed per stem"
    )
}

/**
 * 3D anchor positions around the listener's head for Manual 8D per-stem routing.
 */
enum class StemSpatialAnchor(
    val label: String,
    val shortLabel: String,
    val point: StemSpatialPoint
) {
    FRONT("Front", "F", StemSpatialPoint(0f, 0f, 1f)),
    FRONT_LEFT("Front Left", "FL", StemSpatialPoint(-0.707f, 0f, 0.707f)),
    LEFT("Left", "L", StemSpatialPoint(-1f, 0f, 0f)),
    BACK_LEFT("Back Left", "BL", StemSpatialPoint(-0.707f, 0f, -0.707f)),
    BACK("Back", "B", StemSpatialPoint(0f, 0f, -1f)),
    BACK_RIGHT("Back Right", "BR", StemSpatialPoint(0.707f, 0f, -0.707f)),
    RIGHT("Right", "R", StemSpatialPoint(1f, 0f, 0f)),
    FRONT_RIGHT("Front Right", "FR", StemSpatialPoint(0.707f, 0f, 0.707f)),
    OVERHEAD("Overhead", "TOP", StemSpatialPoint(0f, 1f, 0f)),
    CENTER("Center", "CTR", StemSpatialPoint(0f, 0.15f, 0.35f))
}

/**
 * Movement style for an individual stem in [StemSpatialMotionMode.MANUAL_CUSTOM].
 */
enum class StemManualMotionStyle(val label: String) {
    PING_PONG("From \u2194 To"),
    OVERHEAD_SWEEP("Overhead Arc"),
    ORBIT_CW("360\u00B0 CW"),
    ORBIT_CCW("360\u00B0 CCW"),
    FIXED("Fixed Spot")
}

/**
 * Per-stem manual 8D trajectory settings (Vocals, Drums, Bass, Music & BG).
 */
data class StemManualPath(
    val style: StemManualMotionStyle = StemManualMotionStyle.PING_PONG,
    val fromAnchor: StemSpatialAnchor = StemSpatialAnchor.LEFT,
    val toAnchor: StemSpatialAnchor = StemSpatialAnchor.RIGHT,
    val elevation: Float = 0.20f,
    val speedMultiplier: Float = 1.0f
) {
    fun summaryBadge(): String = when (style) {
        StemManualMotionStyle.PING_PONG -> "${fromAnchor.shortLabel}\u2194${toAnchor.shortLabel}"
        StemManualMotionStyle.OVERHEAD_SWEEP -> "${fromAnchor.shortLabel}\u2934${toAnchor.shortLabel}"
        StemManualMotionStyle.ORBIT_CW -> "360\u00B0\u21BB"
        StemManualMotionStyle.ORBIT_CCW -> "360\u00B0\u21BA"
        StemManualMotionStyle.FIXED -> "${fromAnchor.shortLabel}\u2022Fix"
    }
}

/**
 * Real-time configuration for the 3D/8D binaural stem spatializer.
 */
data class StemSpatial8dConfig(
    val enabled: Boolean = false,
    val mode: StemSpatialMotionMode = StemSpatialMotionMode.FULL_8D_DOME,
    val speedHz: Float = 0.14f,
    val depth: Float = 0.90f,
    val roomAmbience: Float = 0.42f,
    val swapLeftRight: Boolean = false,
    val manualPaths: Map<StemType, StemManualPath> = defaultManualPaths()
) {
    fun manualPathFor(stem: StemType): StemManualPath =
        manualPaths[stem] ?: defaultManualPaths().getValue(stem)

    companion object {
        fun defaultManualPaths(): Map<StemType, StemManualPath> = mapOf(
            StemType.VOCALS to StemManualPath(
                style = StemManualMotionStyle.PING_PONG,
                fromAnchor = StemSpatialAnchor.FRONT_LEFT,
                toAnchor = StemSpatialAnchor.FRONT_RIGHT,
                elevation = 0.20f,
                speedMultiplier = 0.75f
            ),
            StemType.DRUMS to StemManualPath(
                style = StemManualMotionStyle.PING_PONG,
                fromAnchor = StemSpatialAnchor.LEFT,
                toAnchor = StemSpatialAnchor.RIGHT,
                elevation = 0.25f,
                speedMultiplier = 1.15f
            ),
            StemType.BASS to StemManualPath(
                style = StemManualMotionStyle.FIXED,
                fromAnchor = StemSpatialAnchor.FRONT,
                toAnchor = StemSpatialAnchor.BACK,
                elevation = 0.0f,
                speedMultiplier = 0.50f
            ),
            StemType.OTHER to StemManualPath(
                style = StemManualMotionStyle.OVERHEAD_SWEEP,
                fromAnchor = StemSpatialAnchor.LEFT,
                toAnchor = StemSpatialAnchor.RIGHT,
                elevation = 0.65f,
                speedMultiplier = 1.0f
            )
        )
    }
}

/**
 * Normalized 3D position on the listener's upper hemisphere:
 * - [x]: -1f = Full Left, +1f = Full Right
 * - [y]:  0f = Ear level, +1f = Directly Overhead
 * - [z]: +1f = Front,     -1f = Behind
 */
data class StemSpatialPoint(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 1f
)

/**
 * Live 3D position snapshot published by [StemPlaybackMixer]
 * for rendering the real-time 8D head-stage visualizer in the Stem Studio UI.
 */
data class StemSpatialTelemetry(
    val positions: Map<StemType, StemSpatialPoint> = StemType.ORDERED.associateWith { StemSpatialPoint() },
    val directionLabel: String = "Center"
)

/**
 * Real-time 3D / 8D Binaural Spatial Audio Engine designed for headphones, earbuds, and IEMs.
 *
 * Spatializes all 4 separated stems (Vocals, Drums, Bass, Music & BG) across 3D spherical
 * coordinates `(x = Left/Right, y = Overhead Elevation, z = Front/Back)` using psychoacoustic cues:
 * - **ITD (Interaural Time Delay)**: Fractional-sample delay line (up to ~0.68 ms)
 * - **ILD + Head-Shadowing Low-Pass**: Far-ear attenuation + frequency-dependent head shadow
 * - **Front vs. Back Pinna Shaping**: Forward 3.1 kHz lift vs. rear pinna HF darkening
 * - **Overhead Elevation Cues (Blauert Bands + Ceiling Reflection)**: 7.8 kHz air boost,
 *   4.4 kHz concha notch, and ~4.3 ms ceiling early reflection tap
 * - **Binaural Room Externalization**: Lightweight cross-fed early-reflection bus
 */
class StemSpatial8dEngine(sampleRateHz: Int = 44100) {

    companion object {
        private const val TWO_PI = 2.0 * PI
        private const val SUB_BLOCK_FRAMES = 32
        private const val VOICE_DELAY_SIZE = 512
        private const val VOICE_DELAY_MASK = VOICE_DELAY_SIZE - 1
        private const val MAX_ITD_SEC = 0.00068f
        private const val CEILING_TAP_SEC = 0.0043f
    }

    private var sampleRate = sampleRateHz.coerceAtLeast(8000)
    private var phase = 0.0
    private val manualStemPhases = DoubleArray(4)
    private var smoothedWet = 0f

    private val voices = Array(4) { StemBinauralVoice() }
    private val roomBus = BinauralRoomBus(sampleRate)
    private val currentPoints = Array(4) { StemSpatialPoint() }

    /** Configures the engine for a new sample rate and clears internal delay/filter state. */
    fun configure(sampleRateHz: Int) {
        val safeSr = sampleRateHz.coerceAtLeast(8000)
        if (safeSr != sampleRate) {
            sampleRate = safeSr
            roomBus.resize(safeSr)
        }
        reset()
    }

    /** Clears filter and delay histories without losing phase continuity unless [resetPhase] is true. */
    fun reset(resetPhase: Boolean = false) {
        for (v in voices) v.reset()
        roomBus.reset()
        if (resetPhase) {
            phase = 0.0
            manualStemPhases.fill(0.0)
            smoothedWet = 0f
        }
    }

    /** Snaps a single stem's manual trajectory back to its From anchor immediately on user tap. */
    fun resetManualStemPhase(stemIndex: Int) {
        if (stemIndex in manualStemPhases.indices) {
            manualStemPhases[stemIndex] = 0.0
        }
    }

    /** Returns true when 8D is turned off and the wet/dry crossfade has fully settled at 0. */
    fun isFullyBypassed(config: StemSpatial8dConfig): Boolean {
        return !config.enabled && smoothedWet <= 1e-5f
    }

    /**
     * Mixes and spatializes 4 stereo float stem blocks into interleaved stereo [outMix].
     */
    fun processBlock(
        stemV: FloatArray,
        stemD: FloatArray,
        stemB: FloatArray,
        stemO: FloatArray,
        gains: FloatArray,
        targetGains: FloatArray,
        gainSmoothAlpha: Float,
        frames: Int,
        config: StemSpatial8dConfig,
        outMix: FloatArray
    ) {
        val sr = sampleRate.toFloat()
        val targetWet = if (config.enabled) 1f else 0f
        val wetStep = 1f / (sr * 0.025f).coerceAtLeast(1f)
        val speed = config.speedHz.coerceIn(0.04f, 0.45f).toDouble()
        val depth = config.depth.coerceIn(0.10f, 1.0f)
        val roomAmt = config.roomAmbience.coerceIn(0f, 1.0f)
        val phaseStep = TWO_PI * speed / sampleRate.toDouble()

        val stems = arrayOf(stemV, stemD, stemB, stemO)

        var frame = 0
        while (frame < frames) {
            val subCount = min(SUB_BLOCK_FRAMES, frames - frame)

            for (s in 0 until 4) {
                val pt = if (config.mode == StemSpatialMotionMode.MANUAL_CUSTOM) {
                    val stemType = StemType.ORDERED[s]
                    computeManualStemPosition(manualStemPhases[s], config.manualPathFor(stemType))
                } else {
                    computeStemPosition(phase, config.mode, s, config)
                }
                currentPoints[s] = pt
                voices[s].updateSpatialParams(pt, depth, sr)
            }

            for (b in 0 until subCount) {
                val f = frame + b
                val idxL = f * 2
                val idxR = idxL + 1

                for (s in 0 until 4) {
                    gains[s] += (targetGains[s] - gains[s]) * gainSmoothAlpha
                }

                smoothedWet = when {
                    smoothedWet < targetWet -> min(targetWet, smoothedWet + wetStep)
                    smoothedWet > targetWet -> max(targetWet, smoothedWet - wetStep)
                    else -> smoothedWet
                }

                var dryL = 0f
                var dryR = 0f
                var spatL = 0f
                var spatR = 0f
                var roomSendL = 0f
                var roomSendR = 0f

                for (s in 0 until 4) {
                    val g = gains[s]
                    val inL = stems[s][idxL] * g
                    val inR = stems[s][idxR] * g
                    dryL += inL
                    dryR += inR

                    if (smoothedWet > 1e-5f && g > 1e-5f) {
                        val voice = voices[s]
                        voice.processSample(inL, inR, depth)
                        spatL += voice.outL
                        spatR += voice.outR
                        roomSendL += voice.roomSendL
                        roomSendR += voice.roomSendR
                    }
                }

                if (smoothedWet > 1e-5f) {
                    roomBus.processSample(roomSendL, roomSendR, roomAmt)
                    val wetL = spatL + roomBus.outL
                    val wetR = spatR + roomBus.outR
                    val invWet = 1f - smoothedWet
                    val finalL = dryL * invWet + wetL * smoothedWet
                    val finalR = dryR * invWet + wetR * smoothedWet
                    if (config.swapLeftRight) {
                        outMix[idxL] = finalR
                        outMix[idxR] = finalL
                    } else {
                        outMix[idxL] = finalL
                        outMix[idxR] = finalR
                    }
                } else {
                    outMix[idxL] = dryL
                    outMix[idxR] = dryR
                }
            }

            phase = (phase + phaseStep * subCount) % TWO_PI
            if (config.mode == StemSpatialMotionMode.MANUAL_CUSTOM) {
                for (s in 0 until 4) {
                    val mult = config.manualPathFor(StemType.ORDERED[s]).speedMultiplier.coerceIn(0.25f, 2.5f).toDouble()
                    manualStemPhases[s] = (manualStemPhases[s] + phaseStep * mult * subCount) % TWO_PI
                }
            }
            frame += subCount
        }
    }

    /** Stateless single-voice helper for fixed-coordinate verification. */
    fun renderStaticPosition(
        inputMono: FloatArray,
        point: StemSpatialPoint,
        depth: Float = 1.0f,
        roomAmbience: Float = 0.0f
    ): Pair<FloatArray, FloatArray> {
        val voice = StemBinauralVoice()
        val localRoom = BinauralRoomBus(sampleRate)
        voice.updateSpatialParams(point, depth.coerceIn(0f, 1f), sampleRate.toFloat())
        val outL = FloatArray(inputMono.size)
        val outR = FloatArray(inputMono.size)
        for (i in inputMono.indices) {
            val s = inputMono[i]
            voice.processSample(s, s, depth.coerceIn(0f, 1f))
            if (roomAmbience > 1e-4f) {
                localRoom.processSample(voice.roomSendL, voice.roomSendR, roomAmbience.coerceIn(0f, 1f))
                outL[i] = voice.outL + localRoom.outL
                outR[i] = voice.outR + localRoom.outR
            } else {
                outL[i] = voice.outL
                outR[i] = voice.outR
            }
        }
        return outL to outR
    }

    /** Builds a lightweight snapshot of the current 3D stem positions for UI visualization. */
    fun snapshotTelemetry(config: StemSpatial8dConfig): StemSpatialTelemetry {
        val map = mapOf(
            StemType.VOCALS to currentPoints[0],
            StemType.DRUMS to currentPoints[1],
            StemType.BASS to currentPoints[2],
            StemType.OTHER to currentPoints[3]
        )
        val leadPoint = when (config.mode) {
            StemSpatialMotionMode.MULTI_STEM_3D -> currentPoints[3]
            else -> currentPoints[0]
        }
        val label = when {
            !config.enabled -> "Off (Stereo)"
            config.mode == StemSpatialMotionMode.MANUAL_CUSTOM -> "Manual 8D"
            else -> describeDirection(leadPoint)
        }
        return StemSpatialTelemetry(positions = map, directionLabel = label)
    }

    fun computeStemPosition(
        phaseRad: Double,
        mode: StemSpatialMotionMode,
        stemIndex: Int,
        config: StemSpatial8dConfig = StemSpatial8dConfig()
    ): StemSpatialPoint {
        return when (mode) {
            StemSpatialMotionMode.FULL_8D_DOME -> {
                val stemOffset = stemIndex * 0.14
                val p = phaseRad + stemOffset
                val az = p
                val el = (0.5 + 0.5 * sin(p * 2.0)) * (PI * 0.44)
                sphericalToPoint(az, el)
            }

            StemSpatialMotionMode.ORBIT_360 -> {
                val p = phaseRad + stemIndex * 0.10
                val az = p
                val el = (0.5 + 0.5 * sin(p * 2.0)) * (PI * 0.14)
                sphericalToPoint(az, el)
            }

            StemSpatialMotionMode.OVERHEAD_ARC -> {
                val p = phaseRad + stemIndex * 0.12
                val u = sin(p)
                val arcPlane = p * 0.25
                val x = (u * cos(arcPlane)).toFloat()
                val z = (u * sin(arcPlane)).toFloat()
                val y = sqrt(max(0.0, 1.0 - x * x - z * z)).toFloat()
                StemSpatialPoint(x = x, y = y, z = z)
            }

            StemSpatialMotionMode.FRONT_BACK_SWEEP -> {
                val p = phaseRad + stemIndex * 0.10
                val rawZ = cos(p)
                val rawX = 0.26 * sin(p)
                val rawY = 0.58 * abs(sin(p))
                normalizePoint(rawX, rawY, rawZ)
            }

            StemSpatialMotionMode.MULTI_STEM_3D -> {
                when (stemIndex) {
                    0 -> {
                        val az = 0.62 * sin(phaseRad * 0.85)
                        val el = (0.18 + 0.62 * (0.5 + 0.5 * sin(phaseRad * 0.65))) * (PI * 0.44)
                        sphericalToPoint(az, el)
                    }
                    1 -> {
                        val az = -phaseRad + PI
                        val el = (0.5 + 0.5 * cos(phaseRad)) * (PI * 0.30)
                        sphericalToPoint(az, el)
                    }
                    2 -> {
                        val az = 0.38 * sin(phaseRad * 0.5 + PI * 0.5)
                        val el = 0.06
                        sphericalToPoint(az, el)
                    }
                    else -> {
                        val az = phaseRad
                        val el = (0.5 + 0.5 * sin(phaseRad * 1.5)) * (PI * 0.45)
                        sphericalToPoint(az, el)
                    }
                }
            }

            StemSpatialMotionMode.MANUAL_CUSTOM -> {
                val stemType = StemType.ORDERED.getOrElse(stemIndex) { StemType.VOCALS }
                computeManualStemPosition(phaseRad, config.manualPathFor(stemType))
            }
        }
    }

    /**
     * Computes normalized 3D coordinates for a single stem configured with a custom [StemManualPath].
     */
    fun computeManualStemPosition(
        phaseRad: Double,
        path: StemManualPath
    ): StemSpatialPoint {
        val pFrom = path.fromAnchor.point
        val pTo = path.toAnchor.point
        val elev = path.elevation.coerceIn(0f, 1f)

        return when (path.style) {
            StemManualMotionStyle.FIXED -> {
                val targetY = max(pFrom.y, elev * 0.92f).coerceIn(0f, 1f)
                val horizNorm = sqrt((pFrom.x * pFrom.x + pFrom.z * pFrom.z).toDouble())
                if (horizNorm > 1e-4 && targetY < 0.999f) {
                    val horizScale = sqrt(max(0.0, 1.0 - targetY * targetY))
                    StemSpatialPoint(
                        x = ((pFrom.x / horizNorm) * horizScale).toFloat(),
                        y = targetY,
                        z = ((pFrom.z / horizNorm) * horizScale).toFloat()
                    )
                } else {
                    StemSpatialPoint(x = 0f, y = 1f, z = 0f)
                }
            }

            StemManualMotionStyle.PING_PONG -> {
                val t = 0.5 - 0.5 * cos(phaseRad)
                val midCurve = sin(t * PI)
                val x = pFrom.x + (pTo.x - pFrom.x) * t
                var z = pFrom.z + (pTo.z - pFrom.z) * t
                val yLin = pFrom.y + (pTo.y - pFrom.y) * t
                val y = max(yLin, midCurve * elev * 0.88)
                if (x * x + y * y + z * z < 0.08) {
                    z += midCurve * 0.45 * (1.0 - elev * 0.6)
                }
                normalizePoint(x, y, z)
            }

            StemManualMotionStyle.OVERHEAD_SWEEP -> {
                val t = 0.5 - 0.5 * cos(phaseRad)
                val midCurve = sin(t * PI)
                val domePinch = 1.0 - 0.55 * midCurve
                val x = (pFrom.x + (pTo.x - pFrom.x) * t) * domePinch
                val z = (pFrom.z + (pTo.z - pFrom.z) * t) * domePinch
                val yLin = pFrom.y + (pTo.y - pFrom.y) * t
                val y = max(yLin, midCurve * (0.60 + 0.40 * elev))
                normalizePoint(x, y, z)
            }

            StemManualMotionStyle.ORBIT_CW -> {
                val startAz = atan2(pFrom.x.toDouble(), pFrom.z.toDouble())
                val az = startAz + phaseRad
                val el = max(pFrom.y.toDouble(), elev.toDouble()) * (PI * 0.44)
                sphericalToPoint(az, el)
            }

            StemManualMotionStyle.ORBIT_CCW -> {
                val startAz = atan2(pFrom.x.toDouble(), pFrom.z.toDouble())
                val az = startAz - phaseRad
                val el = max(pFrom.y.toDouble(), elev.toDouble()) * (PI * 0.44)
                sphericalToPoint(az, el)
            }
        }
    }

    private fun sphericalToPoint(azimuthRad: Double, elevationRad: Double): StemSpatialPoint {
        val cosEl = cos(elevationRad)
        val x = (sin(azimuthRad) * cosEl).toFloat()
        val y = sin(elevationRad).coerceAtLeast(0.0).toFloat()
        val z = (cos(azimuthRad) * cosEl).toFloat()
        return StemSpatialPoint(x = x, y = y, z = z)
    }

    private fun normalizePoint(x: Double, y: Double, z: Double): StemSpatialPoint {
        val norm = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6)
        return StemSpatialPoint(
            x = (x / norm).toFloat(),
            y = (y / norm).coerceAtLeast(0.0).toFloat(),
            z = (z / norm).toFloat()
        )
    }

    private fun describeDirection(pt: StemSpatialPoint): String {
        val lr = when {
            pt.x < -0.28f -> "Left"
            pt.x > 0.28f -> "Right"
            else -> ""
        }
        val fb = when {
            pt.z > 0.30f -> "Front"
            pt.z < -0.30f -> "Back"
            else -> ""
        }
        return when {
            pt.y > 0.72f -> if (lr.isNotEmpty()) "Overhead \u2022 $lr" else "Directly Overhead"
            pt.y > 0.42f -> {
                val sub = listOf(fb, lr).filter { it.isNotEmpty() }.joinToString(" ")
                if (sub.isNotEmpty()) "Overhead \u2192 $sub" else "Overhead"
            }
            fb.isNotEmpty() && lr.isNotEmpty() -> "$fb \u2022 $lr"
            fb.isNotEmpty() -> fb
            lr.isNotEmpty() -> lr
            else -> "Center"
        }
    }

    private class StemBinauralVoice {
        private val delayBuf = FloatArray(VOICE_DELAY_SIZE)
        private var writeIdx = 0

        private var delaySamplesL = 1f
        private var delaySamplesR = 1f
        private var ceilingTapSamples = 189f
        private var ceilingMix = 0f
        private var ceilingAlpha = 0.36f
        private var gainL = 1f
        private var gainR = 1f
        private var shadowAlphaL = 1f
        private var shadowAlphaR = 1f
        private var rearAlpha = 1f
        private var frontPresenceGain = 0f
        private var elevAirGain = 0f
        private var elevNotchGain = 0f
        private var rearSendWeight = 0.25f

        private var shadowStateL = 0f
        private var shadowStateR = 0f
        private var rearState = 0f
        private var ceilingState = 0f

        private val svfFront = TptBandPass(q = 1.4f)
        private val svfNotch = TptBandPass(q = 1.8f)
        private val svfAir = TptBandPass(q = 1.6f)

        var outL = 0f
        var outR = 0f
        var roomSendL = 0f
        var roomSendR = 0f

        fun reset() {
            delayBuf.fill(0f)
            writeIdx = 0
            shadowStateL = 0f
            shadowStateR = 0f
            rearState = 0f
            ceilingState = 0f
            svfFront.reset()
            svfNotch.reset()
            svfAir.reset()
            outL = 0f
            outR = 0f
            roomSendL = 0f
            roomSendR = 0f
        }

        fun updateSpatialParams(pt: StemSpatialPoint, depth: Float, sr: Float) {
            val x = pt.x.coerceIn(-1f, 1f)
            val y = pt.y.coerceIn(0f, 1f)
            val z = pt.z.coerceIn(-1f, 1f)
            val absX = abs(x)

            val maxItd = MAX_ITD_SEC * sr
            val itd = x * maxItd * depth
            if (itd >= 0f) {
                delaySamplesR = 1.0f
                delaySamplesL = 1.0f + itd
            } else {
                delaySamplesL = 1.0f
                delaySamplesR = 1.0f - itd
            }

            ceilingTapSamples = (CEILING_TAP_SEC * sr).coerceIn(16f, (VOICE_DELAY_SIZE - 8).toFloat())
            ceilingMix = y * depth * 0.24f
            ceilingAlpha = onePoleAlpha(3200f, sr)

            val frontBackGain = 1.0f + z * 0.14f * depth
            val nearGain = 1.0f + 0.26f * absX * depth
            val farGain = (1.0f - 0.68f * absX * depth).coerceAtLeast(0.16f)
            if (x >= 0f) {
                gainR = nearGain * frontBackGain
                gainL = farGain * frontBackGain
            } else {
                gainL = nearGain * frontBackGain
                gainR = farGain * frontBackGain
            }

            val farCutoff = (17000f - 15650f * absX * depth).coerceIn(1200f, sr * 0.44f)
            val farAlpha = 1f - absX * (1f - onePoleAlpha(farCutoff, sr))
            if (x >= 0f) {
                shadowAlphaR = 1f
                shadowAlphaL = farAlpha
            } else {
                shadowAlphaL = 1f
                shadowAlphaR = farAlpha
            }

            val backness = (-z).coerceAtLeast(0f) * depth
            val frontness = z.coerceAtLeast(0f) * depth
            val rearCutoff = (18000f - 15100f * backness).coerceIn(2600f, sr * 0.44f)
            rearAlpha = onePoleAlpha(rearCutoff, sr)
            frontPresenceGain = frontness * 0.34f - backness * 0.24f

            elevAirGain = y * depth * 0.42f
            elevNotchGain = y * depth * 0.26f

            svfFront.tune(3100f, sr)
            svfNotch.tune(4400f, sr)
            svfAir.tune(7800f, sr)

            rearSendWeight = 0.22f + backness * 0.48f + y * depth * 0.28f
        }

        fun processSample(inL: Float, inR: Float, depth: Float) {
            val mono = 0.5f * (inL + inR)
            val side = 0.5f * (inL - inR)

            rearState += rearAlpha * (mono - rearState)
            var shaped = rearState

            shaped += svfFront.process(shaped) * frontPresenceGain
            shaped -= svfNotch.process(shaped) * elevNotchGain
            shaped += svfAir.process(shaped) * elevAirGain

            delayBuf[writeIdx] = shaped
            val delayedL = readFractional(delaySamplesL)
            val delayedR = readFractional(delaySamplesR)
            val rawCeiling = if (ceilingMix > 1e-4f) readFractional(ceilingTapSamples) * ceilingMix else 0f
            ceilingState += ceilingAlpha * (rawCeiling - ceilingState)
            val ceilingTap = if (ceilingMix > 1e-4f) ceilingState else 0f
            writeIdx = (writeIdx + 1) and VOICE_DELAY_MASK

            shadowStateL += shadowAlphaL * (delayedL - shadowStateL)
            shadowStateR += shadowAlphaR * (delayedR - shadowStateR)

            val sideKeep = side * (0.28f * (1f - 0.50f * depth))

            val rawL = shadowStateL * gainL + ceilingTap + sideKeep
            val rawR = shadowStateR * gainR + ceilingTap - sideKeep

            outL = if (rawL.isFinite()) rawL else 0f
            outR = if (rawR.isFinite()) rawR else 0f

            roomSendL = outL * rearSendWeight
            roomSendR = outR * rearSendWeight
        }

        private fun readFractional(delaySamples: Float): Float {
            val dInt = delaySamples.toInt()
            val frac = delaySamples - dInt
            val idx0 = (writeIdx - dInt) and VOICE_DELAY_MASK
            val idx1 = (idx0 - 1) and VOICE_DELAY_MASK
            val s0 = delayBuf[idx0]
            val s1 = delayBuf[idx1]
            return s0 + (s1 - s0) * frac
        }

        private fun onePoleAlpha(cutoffHz: Float, sr: Float): Float {
            val clamped = cutoffHz.coerceIn(100f, sr * 0.45f)
            return (1.0 - exp(-TWO_PI * clamped / sr)).toFloat().coerceIn(0.01f, 1.0f)
        }

        private class TptBandPass(q: Float) {
            private val k = 1f / q
            private var a1 = 0.5f
            private var a2 = 0.25f
            private var a3 = 0.1f
            private var ic1 = 0f
            private var ic2 = 0f

            fun reset() {
                ic1 = 0f
                ic2 = 0f
            }

            fun tune(freqHz: Float, sr: Float) {
                val clamped = freqHz.coerceIn(120f, sr * 0.42f)
                val g = tan(PI * clamped / sr).toFloat()
                a1 = 1f / (1f + g * (g + k))
                a2 = g * a1
                a3 = g * a2
            }

            fun process(x: Float): Float {
                val v3 = x - ic2
                val v1 = a1 * ic1 + a2 * v3
                val v2 = ic2 + a2 * ic1 + a3 * v3
                ic1 = 2f * v1 - ic1
                ic2 = 2f * v2 - ic2
                return k * v1
            }
        }
    }

    private class BinauralRoomBus(sampleRateHz: Int) {
        private lateinit var bufL1: FloatArray
        private lateinit var bufL2: FloatArray
        private lateinit var bufR1: FloatArray
        private lateinit var bufR2: FloatArray
        private var idxL1 = 0
        private var idxL2 = 0
        private var idxR1 = 0
        private var idxR2 = 0
        private var dampL = 0f
        private var dampR = 0f
        private var dampAlpha = 0.45f

        var outL = 0f
        var outR = 0f

        init {
            resize(sampleRateHz)
        }

        fun resize(sr: Int) {
            val safeSr = sr.coerceAtLeast(8000)
            bufL1 = FloatArray((safeSr * 0.0113f).toInt().coerceAtLeast(32))
            bufR1 = FloatArray((safeSr * 0.0179f).toInt().coerceAtLeast(48))
            bufL2 = FloatArray((safeSr * 0.0267f).toInt().coerceAtLeast(64))
            bufR2 = FloatArray((safeSr * 0.0371f).toInt().coerceAtLeast(80))
            dampAlpha = (1.0 - exp(-TWO_PI * 4800.0 / safeSr)).toFloat().coerceIn(0.05f, 0.95f)
            reset()
        }

        fun reset() {
            bufL1.fill(0f)
            bufL2.fill(0f)
            bufR1.fill(0f)
            bufR2.fill(0f)
            idxL1 = 0
            idxL2 = 0
            idxR1 = 0
            idxR2 = 0
            dampL = 0f
            dampR = 0f
            outL = 0f
            outR = 0f
        }

        fun processSample(sendL: Float, sendR: Float, roomAmt: Float) {
            if (roomAmt <= 1e-4f) {
                outL = 0f
                outR = 0f
                return
            }
            val tapL1 = bufL1[idxL1]
            val tapR1 = bufR1[idxR1]
            val tapL2 = bufL2[idxL2]
            val tapR2 = bufR2[idxR2]

            dampL += dampAlpha * (0.55f * tapL1 + 0.45f * tapR2 - dampL)
            dampR += dampAlpha * (0.55f * tapR1 + 0.45f * tapL2 - dampR)

            val fb = 0.34f * roomAmt
            bufL1[idxL1] = (sendL + dampR * fb).coerceIn(-2f, 2f)
            bufR1[idxR1] = (sendR + dampL * fb).coerceIn(-2f, 2f)
            bufL2[idxL2] = (0.7f * tapR1 + dampL * fb * 0.8f).coerceIn(-2f, 2f)
            bufR2[idxR2] = (0.7f * tapL1 + dampR * fb * 0.8f).coerceIn(-2f, 2f)

            idxL1 = if (idxL1 + 1 >= bufL1.size) 0 else idxL1 + 1
            idxR1 = if (idxR1 + 1 >= bufR1.size) 0 else idxR1 + 1
            idxL2 = if (idxL2 + 1 >= bufL2.size) 0 else idxL2 + 1
            idxR2 = if (idxR2 + 1 >= bufR2.size) 0 else idxR2 + 1

            val wetScale = roomAmt * 0.42f
            outL = if (dampL.isFinite()) dampL * wetScale else 0f
            outR = if (dampR.isFinite()) dampR * wetScale else 0f
        }
    }
}

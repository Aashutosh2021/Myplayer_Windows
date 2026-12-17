package com.example.myplayer.stems.model

import java.io.File
import kotlin.math.sqrt

/**
 * The 4 isolated stems produced by on-device 4-stem separation.
 * - [OTHER] contains background music, guitars, synths, piano, and backing harmony.
 */
enum class StemType(
    val id: String,
    val label: String,
    val shortLabel: String,
    val fileName: String,
    val accentHex: Long
) {
    VOCALS("vocals", "Vocals", "VOC", "vocals.wav", 0xFFFF5E7E),
    DRUMS("drums", "Drums", "DRM", "drums.wav", 0xFFF59E0B),
    BASS("bass", "Bass", "BAS", "bass.wav", 0xFF8B5CF6),
    OTHER("other", "Music & BG", "MUS", "other.wav", 0xFF38BDF8);

    companion object {
        val ORDERED: List<StemType> = listOf(VOCALS, DRUMS, BASS, OTHER)
    }
}

/**
 * 3 RAM-guided local 4-stem ONNX model options (NONE bundled in installer — downloaded on demand by user).
 */
enum class StemModelTier(
    val id: String,
    val title: String,
    val ramBadge: String,
    val subtitle: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedSha256: String?,
    val approxSizeMb: Int,
    val minRecommendedRamMb: Int,
    val sampleRateHz: Int,
    val segmentSeconds: Float,
    val overlapRatio: Float
) {
    LITE_4GB(
        id = "lite_4gb",
        title = "Lite 4-Stem (Compact)",
        ramBadge = "For 4–6 GB RAM",
        subtitle = "Compact HTDemucs ONNX • ~91 MB • Lowest storage & memory footprint",
        fileName = "htdemucs_compact_91mb.onnx",
        downloadUrl = "https://huggingface.co/marxizo/audio-splitter-models/resolve/main/htdemucs.onnx",
        expectedSha256 = null,
        approxSizeMb = 91,
        minRecommendedRamMb = 0,
        sampleRateHz = 44100,
        segmentSeconds = 7.8f,
        overlapRatio = 0.10f
    ),
    BALANCED_6GB(
        id = "balanced_6gb",
        title = "Balanced 4-Stem (FP16)",
        ramBadge = "For 6–8 GB RAM",
        subtitle = "HTDemucs FP16 weights • ~166 MB • Studio quality, half download size",
        fileName = "htdemucs_fp16weights.onnx",
        downloadUrl = "https://huggingface.co/StemSplitio/htdemucs-onnx/resolve/main/htdemucs_fp16weights.onnx",
        expectedSha256 = null,
        approxSizeMb = 166,
        minRecommendedRamMb = 5500,
        sampleRateHz = 44100,
        segmentSeconds = 7.8f,
        overlapRatio = 0.10f
    ),
    PRO_6GB_PLUS(
        id = "pro_6gb_plus",
        title = "Pro Studio HTDemucs",
        ramBadge = "For 8 GB+ RAM",
        subtitle = "Full FP32 HTDemucs v4 • ~316 MB • Maximum Moises-grade clarity",
        fileName = "htdemucs_fp32.onnx",
        downloadUrl = "https://huggingface.co/StemSplitio/htdemucs-onnx/resolve/main/htdemucs.onnx",
        expectedSha256 = null,
        approxSizeMb = 316,
        minRecommendedRamMb = 7500,
        sampleRateHz = 44100,
        segmentSeconds = 7.8f,
        overlapRatio = 0.10f
    )
}

enum class StemMixPreset(val label: String) {
    ORIGINAL("Original"),
    KARAOKE("Karaoke"),
    ACAPELLA("Acapella"),
    DRUMLESS("No Drums"),
    BASS_BOOST("Bass Focus")
}

/**
 * 3D / 8D binaural spatial motion trajectories tailored for headphones, earbuds, and IEMs.
 */
enum class StemSpatialMotionMode(
    val label: String,
    val description: String
) {
    MANUAL_3D(
        label = "Manual 3D",
        description = "Drag Vocals, Drums, Bass & Music anywhere in the 3D room — sound follows your finger"
    ),
    MANUAL_CUSTOM(
        label = "Manual 8D",
        description = "Set custom From \u2192 To paths, fixed spots, height & speed per stem"
    ),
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
 * Replay behavior for a user-taught 3D finger gesture path in [StemSpatialMotionMode.MANUAL_3D].
 */
enum class StemGestureLoopMode(val label: String) {
    PING_PONG("Ping-Pong"),
    LOOP("Loop")
}

/**
 * 1-finger drag plane in the Manual 3D room:
 * - [FLAT_XZ]: Left ↔ Right & Front ↔ Back horizontal plane
 * - [VERTICAL_Y]: Up ↕ Down overhead elevation (with subtle lateral sweep)
 */
enum class StemDragAxisMode(val label: String) {
    FLAT_XZ("Flat (L-R / F-B)"),
    VERTICAL_Y("Up \u2195 Down")
}

/** Single timestamped 3D sample captured during finger-path recording. */
data class StemPathKeyframe(
    val timeMs: Long,
    val x: Float,
    val y: Float,
    val z: Float
)

/**
 * User-recorded 3D gesture trajectory for one stem (e.g. Vocals sweeping Left ↔ Right,
 * Drums bouncing Up ↕ Down). Samples smoothly in real-time on the audio thread.
 */
data class StemRecordedGesture(
    val keyframes: List<StemPathKeyframe>,
    val durationMs: Long,
    val loopMode: StemGestureLoopMode = StemGestureLoopMode.PING_PONG,
    val speedMultiplier: Float = 1.0f
) {
    fun isValid(): Boolean = keyframes.size >= 2 && durationMs >= 250L

    fun summaryBadge(): String = when (loopMode) {
        StemGestureLoopMode.PING_PONG -> "\u221E\u2194"
        StemGestureLoopMode.LOOP -> "\u221E\u21BB"
    }

    /** Evaluates smooth 3D coordinates at [elapsedMs] using linear interpolation + Ping-Pong/Loop wrap. */
    fun sampleAt(elapsedMs: Double): StemSpatialPoint {
        if (keyframes.isEmpty()) return StemSpatialPoint()
        if (keyframes.size == 1 || durationMs <= 0L) {
            val k = keyframes.first()
            return StemSpatialPoint(k.x, k.y, k.z)
        }
        val dur = durationMs.toDouble()
        val tMs: Double = when (loopMode) {
            StemGestureLoopMode.LOOP -> {
                val mod = elapsedMs % dur
                if (mod < 0.0) mod + dur else mod
            }
            StemGestureLoopMode.PING_PONG -> {
                val cycle = dur * 2.0
                val raw = elapsedMs % cycle
                val mod = if (raw < 0.0) raw + cycle else raw
                if (mod <= dur) mod else (cycle - mod)
            }
        }
        var lo = 0
        var hi = keyframes.lastIndex
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (keyframes[mid].timeMs.toDouble() <= tMs) lo = mid else hi = mid
        }
        val a = keyframes[lo]
        val b = keyframes[hi]
        val span = (b.timeMs - a.timeMs).toDouble()
        val frac = if (span > 1e-4) ((tMs - a.timeMs.toDouble()) / span).toFloat().coerceIn(0f, 1f) else 0f
        return StemSpatialPoint(
            x = (a.x + (b.x - a.x) * frac).coerceIn(-1f, 1f),
            y = (a.y + (b.y - a.y) * frac).coerceIn(0f, 1f),
            z = (a.z + (b.z - a.z) * frac).coerceIn(-1f, 1f)
        )
    }

    companion object {
        const val MIN_DURATION_MS = 250L
        const val MAX_KEYFRAMES = 400

        /**
         * Normalizes, validates, downsamples, and smooths raw pointer samples into a clean
         * loopable 3D gesture. Returns null for accidental short taps or negligible movement.
         */
        fun fromRawSamples(
            raw: List<StemPathKeyframe>,
            loopMode: StemGestureLoopMode = StemGestureLoopMode.PING_PONG,
            speedMultiplier: Float = 1.0f
        ): StemRecordedGesture? {
            if (raw.size < 2) return null
            val t0 = raw.first().timeMs
            val normalized = raw.map { k ->
                StemPathKeyframe(
                    timeMs = (k.timeMs - t0).coerceAtLeast(0L),
                    x = k.x.coerceIn(-1f, 1f),
                    y = k.y.coerceIn(0f, 1f),
                    z = k.z.coerceIn(-1f, 1f)
                )
            }
            val dur = normalized.last().timeMs
            if (dur < MIN_DURATION_MS) return null

            var travel = 0f
            for (i in 1 until normalized.size) {
                val dx = normalized[i].x - normalized[i - 1].x
                val dy = normalized[i].y - normalized[i - 1].y
                val dz = normalized[i].z - normalized[i - 1].z
                travel += sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
            }
            if (travel < 0.08f) return null

            val sampled = if (normalized.size > MAX_KEYFRAMES) {
                val step = (normalized.size - 1).toFloat() / (MAX_KEYFRAMES - 1).toFloat()
                (0 until MAX_KEYFRAMES).map { i ->
                    normalized[(i * step).toInt().coerceIn(0, normalized.lastIndex)]
                }
            } else {
                normalized
            }

            // 3-point binomial smoothing on interior points to eliminate jitter
            val smoothed = sampled.mapIndexed { idx, k ->
                if (idx == 0 || idx == sampled.lastIndex) {
                    k
                } else {
                    val p = sampled[idx - 1]
                    val n = sampled[idx + 1]
                    k.copy(
                        x = ((p.x + k.x * 2f + n.x) * 0.25f).coerceIn(-1f, 1f),
                        y = ((p.y + k.y * 2f + n.y) * 0.25f).coerceIn(0f, 1f),
                        z = ((p.z + k.z * 2f + n.z) * 0.25f).coerceIn(-1f, 1f)
                    )
                }
            }
            return StemRecordedGesture(
                keyframes = smoothed,
                durationMs = dur,
                loopMode = loopMode,
                speedMultiplier = speedMultiplier.coerceIn(0.25f, 2.5f)
            )
        }
    }
}

/** Named user-saved Manual 3D layout & recorded stem gesture choreography. */
data class StemGesturePreset(
    val id: String,
    val name: String,
    val manualPositions: Map<StemType, StemSpatialPoint>,
    val recordedGestures: Map<StemType, StemRecordedGesture>
)

/**
 * Real-time configuration for the 3D/8D binaural stem spatializer.
 */
data class StemSpatial8dConfig(
    val enabled: Boolean = false,
    val mode: StemSpatialMotionMode = StemSpatialMotionMode.MANUAL_3D,
    val speedHz: Float = 0.14f,
    val depth: Float = 0.90f,
    val roomAmbience: Float = 0.42f,
    val swapLeftRight: Boolean = false,
    val manualPositions: Map<StemType, StemSpatialPoint> = defaultManualPositions(),
    val manualPaths: Map<StemType, StemManualPath> = defaultManualPaths(),
    val recordedGestures: Map<StemType, StemRecordedGesture> = emptyMap()
) {
    fun manualPositionFor(stem: StemType): StemSpatialPoint =
        manualPositions[stem] ?: defaultManualPositions().getValue(stem)

    fun manualPathFor(stem: StemType): StemManualPath =
        manualPaths[stem] ?: defaultManualPaths().getValue(stem)

    fun recordedGestureFor(stem: StemType): StemRecordedGesture? =
        recordedGestures[stem]?.takeIf { it.isValid() }

    fun hasAnyRecordedGesture(): Boolean =
        StemType.ORDERED.any { recordedGestureFor(it) != null }

    companion object {
        fun defaultManualPositions(): Map<StemType, StemSpatialPoint> = mapOf(
            StemType.VOCALS to StemSpatialPoint(x = 0.0f, y = 0.25f, z = 0.72f),
            StemType.DRUMS to StemSpatialPoint(x = -0.74f, y = 0.18f, z = 0.24f),
            StemType.BASS to StemSpatialPoint(x = -0.40f, y = 0.05f, z = -0.68f),
            StemType.OTHER to StemSpatialPoint(x = 0.74f, y = 0.30f, z = -0.14f)
        )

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
) {
    fun shortDirectionBadge(): String {
        if (y > 0.72f) return "TOP"
        val fb = when {
            z > 0.26f -> "F"
            z < -0.26f -> "B"
            else -> ""
        }
        val lr = when {
            x < -0.26f -> "L"
            x > 0.26f -> "R"
            else -> ""
        }
        val base = (fb + lr).ifEmpty { "CTR" }
        return if (y > 0.40f) "$base\u2191" else base
    }

    fun describeLocation(): String {
        val lr = when {
            x < -0.22f -> "Left"
            x > 0.22f -> "Right"
            else -> ""
        }
        val fb = when {
            z > 0.22f -> "Front"
            z < -0.22f -> "Back"
            else -> ""
        }
        val spot = when {
            y > 0.78f && lr.isEmpty() && fb.isEmpty() -> "Overhead"
            fb.isNotEmpty() && lr.isNotEmpty() -> "$fb $lr"
            fb.isNotEmpty() -> fb
            lr.isNotEmpty() -> lr
            else -> "Center"
        }
        val heightPct = (y.coerceIn(0f, 1f) * 100f).toInt()
        return if (heightPct >= 15) "$spot \u2022 ${heightPct}% Up" else spot
    }
}

/**
 * Live 3D position snapshot published by [com.example.myplayer.stems.engine.StemPlaybackMixer]
 * for rendering the real-time 8D head-stage visualizer in the Stem Studio UI.
 */
data class StemSpatialTelemetry(
    val positions: Map<StemType, StemSpatialPoint> = StemType.ORDERED.associateWith { StemSpatialPoint() },
    val directionLabel: String = "Center"
)

data class StemMixState(
    val gains: Map<StemType, Float> = StemType.ORDERED.associateWith { 1.0f },
    val muted: Set<StemType> = emptySet(),
    val soloed: Set<StemType> = emptySet(),
    val activePreset: StemMixPreset? = StemMixPreset.ORIGINAL
) {
    fun effectiveGain(type: StemType): Float {
        if (soloed.isNotEmpty()) {
            return if (type in soloed && type !in muted) (gains[type] ?: 1f).coerceIn(0f, 1.5f) else 0f
        }
        if (type in muted) return 0f
        return (gains[type] ?: 1f).coerceIn(0f, 1.5f)
    }

    companion object {
        fun forPreset(preset: StemMixPreset): StemMixState = when (preset) {
            StemMixPreset.ORIGINAL -> StemMixState(activePreset = preset)
            StemMixPreset.KARAOKE -> StemMixState(
                gains = mapOf(
                    StemType.VOCALS to 0f,
                    StemType.DRUMS to 1.0f,
                    StemType.BASS to 1.0f,
                    StemType.OTHER to 1.0f
                ),
                muted = setOf(StemType.VOCALS),
                activePreset = preset
            )
            StemMixPreset.ACAPELLA -> StemMixState(
                gains = mapOf(
                    StemType.VOCALS to 1.20f,
                    StemType.DRUMS to 0f,
                    StemType.BASS to 0f,
                    StemType.OTHER to 0f
                ),
                soloed = setOf(StemType.VOCALS),
                activePreset = preset
            )
            StemMixPreset.DRUMLESS -> StemMixState(
                gains = mapOf(
                    StemType.VOCALS to 1.0f,
                    StemType.DRUMS to 0f,
                    StemType.BASS to 1.0f,
                    StemType.OTHER to 1.0f
                ),
                muted = setOf(StemType.DRUMS),
                activePreset = preset
            )
            StemMixPreset.BASS_BOOST -> StemMixState(
                gains = mapOf(
                    StemType.VOCALS to 0.90f,
                    StemType.DRUMS to 1.15f,
                    StemType.BASS to 1.40f,
                    StemType.OTHER to 0.85f
                ),
                activePreset = preset
            )
        }
    }
}

data class SeparatedStemTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val sampleRateHz: Int,
    val stemFiles: Map<StemType, File>
) {
    fun allFilesExist(): Boolean = StemType.ORDERED.all { stemFiles[it]?.exists() == true }
}

sealed interface StemSeparationState {
    data object Idle : StemSeparationState
    data class DownloadingModel(val tier: StemModelTier, val progress: Float) : StemSeparationState
    data class Decoding(val trackTitle: String, val progress: Float) : StemSeparationState
    data class Separating(
        val trackTitle: String,
        val completedChunks: Int,
        val totalChunks: Int,
        val progress: Float
    ) : StemSeparationState
    data class SavingStems(val trackTitle: String, val progress: Float) : StemSeparationState
    data class Ready(val track: SeparatedStemTrack) : StemSeparationState
    data class Error(val message: String, val recoverable: Boolean = true) : StemSeparationState
}

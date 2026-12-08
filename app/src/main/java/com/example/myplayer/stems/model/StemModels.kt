package com.example.myplayer.stems.model

import java.io.File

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

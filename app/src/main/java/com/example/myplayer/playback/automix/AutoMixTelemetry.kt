package com.example.myplayer.playback.automix

import androidx.compose.runtime.Immutable

/** Live lifecycle phase of a dual-deck AutoMix Pro or MixIt transition. */
enum class AutoMixPhase {
    IDLE,
    PRE_ANALYZING,
    ARMED,
    BLENDING,
    MIX_COMPLETED
}

/**
 * UI-ready snapshot of the active AutoMix Pro / MixIt transition for Now Playing badges
 * and the live dual-deck studio popup.
 */
@Immutable
data class AutoMixTelemetry(
    val phase: AutoMixPhase = AutoMixPhase.IDLE,
    val styleLabel: String = "",
    val syncedBpm: Double? = null,
    val outgoingBpm: Double? = null,
    val incomingBpm: Double? = null,
    val keyPairLabel: String? = null,
    val harmonicTier: HarmonicCompatibilityTier? = null,
    val isVocalProtected: Boolean = false,
    val isCustomMixIt: Boolean = false,
    val bars: Int? = null,
    val blendProgress: Float = 0f,
    val transitionDurationMs: Long = 0L,
    val cueOutMs: Long = 0L,
    val cueInMs: Long = 0L,
    val outgoingTitle: String = "",
    val outgoingArtist: String = "",
    val outgoingArtUri: String? = null,
    val outgoingDurationMs: Long = 0L,
    val outgoingWaveform: FloatArray = FloatArray(0),
    val incomingTitle: String = "",
    val incomingArtist: String = "",
    val incomingArtUri: String? = null,
    val incomingDurationMs: Long = 0L,
    val incomingWaveform: FloatArray = FloatArray(0)
) {
    val clampedProgress: Float
        get() = blendProgress.coerceIn(0f, 1f)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AutoMixTelemetry) return false
        return phase == other.phase &&
            styleLabel == other.styleLabel &&
            syncedBpm == other.syncedBpm &&
            keyPairLabel == other.keyPairLabel &&
            isVocalProtected == other.isVocalProtected &&
            isCustomMixIt == other.isCustomMixIt &&
            blendProgress == other.blendProgress &&
            cueOutMs == other.cueOutMs &&
            cueInMs == other.cueInMs &&
            outgoingTitle == other.outgoingTitle &&
            incomingTitle == other.incomingTitle &&
            outgoingWaveform.contentEquals(other.outgoingWaveform) &&
            incomingWaveform.contentEquals(other.incomingWaveform)
    }

    override fun hashCode(): Int {
        var result = phase.hashCode()
        result = 31 * result + styleLabel.hashCode()
        result = 31 * result + (syncedBpm?.hashCode() ?: 0)
        result = 31 * result + (keyPairLabel?.hashCode() ?: 0)
        result = 31 * result + blendProgress.hashCode()
        result = 31 * result + outgoingTitle.hashCode()
        result = 31 * result + incomingTitle.hashCode()
        return result
    }
}

package com.example.myplayer.myplayerfx

import com.example.myplayer.myplayerfx.audio.DolbyAtmosMode
import com.example.myplayer.myplayerfx.audio.EightDParams
import com.example.myplayer.myplayerfx.audio.LoudnessParams
import com.example.myplayer.myplayerfx.audio.ReverbParams
import com.example.myplayer.myplayerfx.audio.SpatialMode
import com.example.myplayer.myplayerfx.audio.SpatialParams
import com.example.myplayer.myplayerfx.audio.VolumeCurve
import com.example.myplayer.myplayerfx.stage.StageSettings
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.pow

@Serializable
data class ReverbSettings(
    val enabled: Boolean = false,
    val mix: Float = 0.5f,
    val roomSize: Float = 0.55f,
    val damping: Float = 0.45f,
    val wet: Float = 0.6f,
    val dry: Float = 1f,
    val width: Float = 1f,
    val preDelayMs: Float = 12f,
    val lowCutHz: Float = 180f,
    val presetId: String? = "room",
) {
    fun toParams() = ReverbParams(enabled, mix, roomSize, damping, wet, dry, width, preDelayMs, lowCutHz)
}

@Serializable
data class EightDSettings(
    val enabled: Boolean = false,
    val rotationSpeedHz: Float = 0.15f,
    val depth: Float = 0.85f,
    val reverbLevel: Float = 0.4f,
) {
    fun normalized() = copy(
        rotationSpeedHz = rotationSpeedHz.coerceIn(0.01f, 2.0f),
        depth = depth.coerceIn(0f, 1f),
        reverbLevel = reverbLevel.coerceIn(0f, 1f),
    )

    fun toParams() = EightDParams(enabled, rotationSpeedHz, depth, reverbLevel)
}

@Serializable
data class LoudnessSettings(
    val enabled: Boolean = false,
    val boostDb: Float = 4f,
    val compression: Float = 0.3f,
    val presetName: String = "Punchy",
) {
    fun toParams() = LoudnessParams(enabled, boostDb, compression)
}

@Serializable
data class SpatialSettings(
    val enabled: Boolean = false,
    val isSpeakersMode: Boolean = false,
    val headShadowHz: Float = 700f,
    val crossfeedDb: Float = -4.5f,
    val speakerAngleDeg: Float = 30f,
    val amount: Float = 1f,
    val mono: Boolean = false,
    val surround: Boolean = false,
    val atmosModeId: String = DolbyAtmosMode.STUDIO_7_1_4.id,
    val atmosObjectSeparation: Float = 0.82f,
    val atmosDomeImmersion: Float = 0.85f,
) {
    fun toParams() = SpatialParams(
        enabled = enabled,
        mode = if (isSpeakersMode) SpatialMode.Speakers else SpatialMode.Crossfeed,
        cutoffHz = headShadowHz,
        feedDb = abs(crossfeedDb),
        speakerAngle = speakerAngleDeg,
        amount = amount,
        surround = surround,
        atmosMode = DolbyAtmosMode.fromId(atmosModeId),
        atmosObjectSeparation = atmosObjectSeparation,
        atmosDomeImmersion = atmosDomeImmersion,
        mono = mono,
    )
}

@Serializable
data class PlaybackSettings(
    val speed: Float = 1f,
    /** off: pitch follows speed, like a record played fast or slow */
    val preservePitch: Boolean = true,
    /** semitones, while pitch is preserved */
    val pitchSemitones: Float = 0f,
) {
    val pitch: Float
        get() = if (preservePitch) 2f.pow(pitchSemitones / 12f) else speed

    val isNormal: Boolean get() = speed == 1f && pitch == 1f
}

@Serializable
data class VolumeSettings(
    val enabled: Boolean = false,
    val exponent: Float = 2f,
    val limit: Float = 1f,
) {
    fun toCurve() = VolumeCurve(enabled, exponent, limit)
}

@Serializable
data class MultibandOrbitSettings(
    val orbitModeName: String = "OFF",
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
    val customBandsRaw: String = "",
    val stereoImagerEnabled: Boolean = false,
    val lowWidth: Float = 0.0f,
    val midWidth: Float = 1.0f,
    val highWidth: Float = 1.0f,
    val lowCrossoverHz: Float = 160f,
    val highCrossoverHz: Float = 3565f,
    val soundstageWidth: Float = 1.0f,
    val headphoneSurroundPlus: Boolean = false,
)

/** a saved set of audio fx: every effect on the page as it sounded, picked again with one tap */
@Serializable
data class FxPreset(
    val id: String,
    val name: String,
    val reverb: ReverbSettings = ReverbSettings(),
    val eightD: EightDSettings = EightDSettings(),
    val loudness: LoudnessSettings = LoudnessSettings(),
    val spatial: SpatialSettings = SpatialSettings(),
    val playback: PlaybackSettings = PlaybackSettings(),
    val volume: VolumeSettings = VolumeSettings(),
    // saved without the outputs you marked as speakers, those belong to the machine and stay when a preset is picked
    val stage: StageSettings = StageSettings(),
    val multiband: MultibandOrbitSettings? = null,
)

package com.example.myplayer.ui.myplayer

import android.content.Context
import com.example.myplayer.myplayerfx.AudioFxService
import com.example.myplayer.myplayerfx.EightDSettings
import com.example.myplayer.myplayerfx.FxPreset
import com.example.myplayer.myplayerfx.LoudnessSettings
import com.example.myplayer.myplayerfx.MultibandOrbitSettings
import com.example.myplayer.myplayerfx.PlaybackSettings
import com.example.myplayer.myplayerfx.ReverbSettings
import com.example.myplayer.myplayerfx.SpatialSettings
import com.example.myplayer.myplayerfx.VolumeSettings
import com.example.myplayer.myplayerfx.audio.AutoSenseLoudnessParams
import com.example.myplayer.myplayerfx.audio.AutoSenseTargetMode
import com.example.myplayer.myplayerfx.audio.CustomSpatialBand
import com.example.myplayer.myplayerfx.audio.DolbyAtmosMode
import com.example.myplayer.myplayerfx.audio.EightDParams
import com.example.myplayer.myplayerfx.audio.LoudnessParams
import com.example.myplayer.myplayerfx.audio.ReplayGainMode
import com.example.myplayer.myplayerfx.audio.ReplayGainParams
import com.example.myplayer.myplayerfx.audio.ReverbParams
import com.example.myplayer.myplayerfx.audio.SpatialImager8dParams
import com.example.myplayer.myplayerfx.audio.SpatialMode
import com.example.myplayer.myplayerfx.audio.SpatialOrbitMode
import com.example.myplayer.myplayerfx.audio.SpatialParams
import com.example.myplayer.myplayerfx.audio.VolumeCurve
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.myplayerfx.stage.StageNative
import com.example.myplayer.myplayerfx.stage.StageOutput
import com.example.myplayer.myplayerfx.stage.StageSettings
import com.example.myplayer.playback.dsp.MasterAudioDspProcessor
import com.example.myplayer.playback.dsp.MyPlayerCrossmixStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.pow

/**
 * Real-time Audio Lab DSP Bridge.
 * Connects the Compose Audio Lab UI (10-Band Rainbow Equalizer, AutoEQ, Reverb, Loudness,
 * Spatial 3D, Dolby Atmos Surround, Playback Speed/Pitch, Exponential Volume, 8D, 3D Stage,
 * Mixer, FX Presets, and MyPlayer Crossfade) directly to [MasterAudioDspProcessor],
 * [AudioFxService], [MixerStore], and [DesktopMyPlayerDspPipeline].
 */
object MyPlayerAudioFxDspBridge {
    private const val PREFS_NAME = "myplayer_ui_prefs"
    private const val KEY_STAGE_JSON = "fx_stage_json"
    private const val KEY_PRESETS_JSON = "fx_presets_json"
    private const val KEY_PICKED_PRESET_ID = "fx_picked_preset_id"

    private val fxJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ---- 0. Equalizer (10 bands, +-12 dB) ----
    @Volatile var eqEnabled: Boolean = false
    @Volatile private var eqGainsDb: FloatArray = FloatArray(10)
    @Volatile var eqPreampDb: Float = 0f
    @Volatile var eqAutoPreamp: Boolean = true

    // ---- 1. Reverb ----
    @Volatile var reverbEnabled: Boolean = false
    @Volatile var reverbMix: Float = 0.50f
    @Volatile var reverbRoomSize: Float = 0.55f
    @Volatile var reverbDamping: Float = 0.45f
    @Volatile var reverbWet: Float = 0.60f
    @Volatile var reverbDry: Float = 1.00f
    @Volatile var reverbWidth: Float = 1.00f
    @Volatile var reverbPreDelayMs: Float = 12f
    @Volatile var reverbLowCutHz: Float = 180f
    @Volatile var reverbPresetId: String? = "room"

    // ---- 2. Loudness ----
    @Volatile var loudnessEnabled: Boolean = false
    @Volatile var loudnessBoostDb: Float = 4.0f
    @Volatile var loudnessCompression: Float = 0.30f
    @Volatile var loudnessPresetName: String = "Punchy"
    @Volatile var evenOutSongs: Boolean = true
    @Volatile var replayGainMode: ReplayGainMode = ReplayGainMode.Track
    @Volatile var replayGainPreampDb: Float = 3.0f

    // ---- 2b. Auto-Sense Loudness Match (Real-Time K-Weighted LUFS Normalizer) ----
    @Volatile var autoSenseEnabled: Boolean = true
    @Volatile var autoSenseMode: AutoSenseTargetMode = AutoSenseTargetMode.BALANCED
    @Volatile var autoSenseTargetLufs: Float = -14.0f
    @Volatile var autoSenseMaxBoostDb: Float = 9.0f
    @Volatile var autoSenseMaxCutDb: Float = 12.0f
    @Volatile var autoSenseLockedLabel: String? = null

    val liveAutoSenseMeasuredLufs: Float
        get() = audioFx?.autoSenseMeasuredLufs ?: -14.0f

    val liveAutoSenseAppliedGainDb: Float
        get() = audioFx?.autoSenseAppliedGainDb ?: 0.0f

    /** Updates Auto-Sense Loudness Match configuration and pushes immediately to [AudioFxService]. */
    fun setAutoSense(
        enabled: Boolean,
        mode: AutoSenseTargetMode = autoSenseMode,
        targetLufs: Float = mode.defaultTargetLufs,
        context: Context? = appContextRef
    ) {
        autoSenseEnabled = enabled
        autoSenseMode = mode
        autoSenseTargetLufs = targetLufs.coerceIn(-24.0f, -8.0f)
        if (context != null) saveFineTune(context)
        pushFx()
    }

    /** Locks the currently playing song's perceived loudness as the reference target for all songs. */
    fun lockCurrentSongLoudness(context: Context, trackTitle: String? = null): Float {
        val measured = liveAutoSenseMeasuredLufs.coerceIn(-24.0f, -8.0f)
        autoSenseEnabled = true
        autoSenseMode = AutoSenseTargetMode.USER_LOCK
        autoSenseTargetLufs = measured
        autoSenseLockedLabel = trackTitle?.takeIf { it.isNotBlank() }
        saveFineTune(context)
        pushFx()
        return measured
    }

    // ---- 3. Spatial / surround / mono ----
    @Volatile var spatialEnabled: Boolean = false
    @Volatile var spatialIsSpeakersMode: Boolean = false
    @Volatile var headShadowHz: Float = 700f
    @Volatile var crossfeedDb: Float = -4.5f
    @Volatile var speakerAngleDeg: Float = 30f
    @Volatile var spatialAmount: Float = 1.0f
    @Volatile var monoEnabled: Boolean = false
    @Volatile var dolbySurroundEnabled: Boolean = false
    @Volatile var dolbyAtmosMode: DolbyAtmosMode = DolbyAtmosMode.STUDIO_7_1_4
    @Volatile var atmosObjectSeparation: Float = 0.82f
    @Volatile var atmosDomeImmersion: Float = 0.85f

    // ---- 3b. 8D / 16D Multi-Band Spatial Orbit + 3-Band Stereo Imager + Headphone Surround+ ----
    @Volatile var orbitMode: SpatialOrbitMode = SpatialOrbitMode.OFF
    @Volatile var orbitSpeedHz: Float = 0.12f
    @Volatile var orbitDepth: Float = 0.85f
    @Volatile var lowOrbitDepth: Float = 0.22f
    @Volatile var lowOrbitSpeedHz: Float = 0.06f
    @Volatile var lowOrbitAngleDeg: Float = 0f
    @Volatile var midOrbitDepth: Float = 0.85f
    @Volatile var midOrbitSpeedHz: Float = 0.12f
    @Volatile var midOrbitAngleDeg: Float = 0f
    @Volatile var highOrbitDepth: Float = 0.85f
    @Volatile var highOrbitSpeedHz: Float = -0.16f
    @Volatile var highOrbitAngleDeg: Float = 120f
    @Volatile var stereoImagerEnabled: Boolean = false
    @Volatile var lowWidth: Float = 0.0f
    @Volatile var midWidth: Float = 1.0f
    @Volatile var highWidth: Float = 1.0f
    @Volatile var lowCrossoverHz: Float = 160f
    @Volatile var highCrossoverHz: Float = 3565f
    @Volatile var headphoneSurroundPlus: Boolean = false
    @Volatile var soundstageWidth: Float = 1.0f
    // Unrestricted Custom Band Split (up to 12 simultaneous bands, any Min..Max Hz)
    @Volatile var customBands: List<CustomSpatialBand> = CustomSpatialBand.DEFAULT_5_BANDS

    // ---- 3c. Mochi 8D Orbit + Room Reverb ----
    @Volatile var eightDEnabled: Boolean = false
    @Volatile var eightDRotationSpeedHz: Float = 0.15f
    @Volatile var eightDDepth: Float = 0.85f
    @Volatile var eightDReverbLevel: Float = 0.4f
    private var lastEightDEnabled: Boolean = false
    private var lastEightDReverbLevel: Float = 0.4f

    var onUpdateEightDReverb: ((enabled: Boolean, reverbLevel: Float) -> Unit)? = null
        set(value) {
            field = value
            value?.invoke(eightDEnabled, eightDReverbLevel)
        }

    // ---- 3d. Mochi 3D Stage (HRTF Spatial Room) ----
    private val _stage = MutableStateFlow(StageSettings())
    val stage: StateFlow<StageSettings> = _stage.asStateFlow()

    private val emptyStageLevels = FloatArray(StageNative.Kinds)
    val stageLevels: FloatArray
        get() = audioFx?.stageLevels ?: emptyStageLevels

    // ---- 3e. Saved FX Presets ----
    private val _fxPresets = MutableStateFlow<List<FxPreset>>(emptyList())
    val fxPresets: StateFlow<List<FxPreset>> = _fxPresets.asStateFlow()

    private val _pickedFxPresetId = MutableStateFlow<String?>(null)
    val pickedFxPresetId: StateFlow<String?> = _pickedFxPresetId.asStateFlow()

    /** MyPlayer volume curve, applied by DesktopMyPlayerDspPipeline / MyPlayerVolumeSink. */
    @Volatile var exponentialVolumeEnabled: Boolean = false
    @Volatile var volumeExponent: Float = 2.0f
    @Volatile var volumeLimit: Float = 1.0f

    // ---- 4. MyPlayer Smooth Crossfade, Crossmix Style & Pause Fade ----
    @Volatile var crossfadeEnabled: Boolean = true
    @Volatile var manualCrossfadeEnabled: Boolean = false
    @Volatile var crossfadeSeconds: Float = 5.0f
    @Volatile var crossmixStyle: MyPlayerCrossmixStyle = MyPlayerCrossmixStyle.SilkBlend
    @Volatile var keepGaplessAlbums: Boolean = true
    @Volatile var pauseFadeEnabled: Boolean = true
    @Volatile var pauseFadeSeconds: Float = 2.0f
    val pauseFadeDurationSec: Float get() = pauseFadeSeconds

    val isAnyCrossfadeActive: Boolean
        get() = crossfadeEnabled

    // ---- Speed / pitch: applied through DesktopAudioBackend / PlaybackParameters ----
    @Volatile private var lastSpeed = 1.0f
    val configuredPlaybackSpeed: Float get() = lastSpeed
    private var lastPitch = 1.0f
    @Volatile private var preservePitch: Boolean = true
    @Volatile private var pitchSemitones: Float = 0f

    /** Assigning the hook immediately applies the last known speed/pitch (service may start after the UI). */
    var onUpdatePlaybackSpeedPitch: ((speed: Float, pitch: Float) -> Unit)? = null
        set(value) {
            field = value
            value?.invoke(lastSpeed, lastPitch)
        }

    var onUpdateCrossfadeConfig: ((enabled: Boolean, seconds: Int) -> Unit)? = null
        set(value) {
            field = value
            value?.invoke(crossfadeEnabled, crossfadeSeconds.toInt().coerceIn(1, 12))
        }

    fun getInterpolated15BandGains(): FloatArray {
        return MasterAudioDspProcessor.map10BandsTo15Bands(eqGainsDb)
    }

    private var audioFx: AudioFxService? = null
    private var masterDsp: MasterAudioDspProcessor? = null
    private var appContextRef: Context? = null
    @Volatile private var fineTuneLoaded: Boolean = false

    var onFxActivityChanged: (() -> Unit)? = null

    var mixerStore: MixerStore? = null
    val audioFxService: AudioFxService?
        get() = audioFx

    /** Called once when the player is built; whatever the UI already set is pushed right away. */
    fun attach(
        fx: AudioFxService,
        dsp: MasterAudioDspProcessor? = null,
        mixer: MixerStore? = null,
        context: Context? = null,
    ) {
        audioFx = fx
        if (dsp != null) {
            masterDsp = dsp
        }
        if (mixer != null) {
            mixerStore = mixer
        }
        if (context != null) {
            appContextRef = context.applicationContext
            if (!fineTuneLoaded) {
                loadFineTune(context)
            }
        }
        pushFx()
        pushEqToMasterDsp()
    }

    fun attachMasterDsp(dsp: MasterAudioDspProcessor) {
        masterDsp = dsp
        pushEqToMasterDsp()
    }

    /** Applies the 10-band Rainbow Equalizer & AutoEQ directly to MasterAudioDspProcessor! */
    fun setEq(enabled: Boolean, gains10: List<Float>, preampDb: Float) {
        eqGainsDb = FloatArray(10) { gains10.getOrElse(it) { 0f }.coerceIn(-12f, 12f) }
        eqPreampDb = preampDb.coerceIn(-12f, 12f)
        eqEnabled = enabled
        pushEqToMasterDsp()
    }

    fun getEqGains10(): FloatArray = eqGainsDb.clone()

    private fun pushEqToMasterDsp() {
        masterDsp?.updateFromAudioLab10Band(
            enabled = eqEnabled,
            gains10 = eqGainsDb,
            preampDb = eqPreampDb,
            autoPreamp = eqAutoPreamp
        )
        onFxActivityChanged?.invoke()
    }

    fun syncFromUiState(state: MyPlayerUiStateHolder, loudnessPreset: MyPlayerLoudnessPreset = MyPlayerLoudnessPreset.PUNCHY) {
        eqAutoPreamp = state.autoPreamp
        setEq(state.eqEnabled, state.eqBands, state.preampDb)

        reverbEnabled = state.reverbEnabled
        reverbMix = state.reverbMix
        reverbRoomSize = state.reverbRoomSize
        reverbDamping = state.reverbDamping
        reverbWet = state.reverbWet
        reverbPresetId = state.reverbPreset.lowercase()

        loudnessEnabled = state.loudnessEnabled
        evenOutSongs = state.evenOutSongs
        replayGainMode = if (state.replayGainMode.equals("Album", ignoreCase = true)) {
            ReplayGainMode.Album
        } else {
            ReplayGainMode.Track
        }
        replayGainPreampDb = state.replayGainPreampDb

        spatialEnabled = state.spatialAudioEnabled
        spatialIsSpeakersMode = (state.spatialMode == "Speakers")
        headShadowHz = state.headShadowHz
        crossfeedDb = state.crossfeedDb
        spatialAmount = state.spatialAmount

        monoEnabled = state.monoAudio
        dolbySurroundEnabled = state.dolbyAtmosSurround
        exponentialVolumeEnabled = state.exponentialVolume

        // Sync Crossfade settings from Audio Lab / Onboarding / Tour
        val xfadeOn = state.autoCrossfade
        val xfadeSec = state.crossfadeLengthSec.coerceIn(1f, 12f)
        val xfadeChanged = (xfadeOn != crossfadeEnabled) || (xfadeSec != crossfadeSeconds)
        crossfadeEnabled = xfadeOn
        manualCrossfadeEnabled = state.manualCrossfade
        crossfadeSeconds = xfadeSec
        keepGaplessAlbums = state.keepGaplessAlbums
        pauseFadeEnabled = state.enablePauseFade
        pauseFadeSeconds = state.pauseFadeLengthSec
        if (xfadeChanged) {
            onUpdateCrossfadeConfig?.invoke(xfadeOn, xfadeSec.toInt().coerceIn(1, 12))
        }

        preservePitch = state.preservePitch
        pitchSemitones = state.pitchSemitones

        pushFx()

        val spd = state.playbackSpeed.coerceIn(0.1f, 8.0f)
        val effPitch = if (state.preservePitch) {
            2.0f.pow(state.pitchSemitones / 12.0f)
        } else {
            spd
        }.coerceIn(0.1f, 8.0f)
        if (spd != lastSpeed || effPitch != lastPitch) {
            lastSpeed = spd
            lastPitch = effPitch
            onUpdatePlaybackSpeedPitch?.invoke(spd, effPitch)
        }
    }

    /** Updates Mochi 3D Stage (HRTF spatial room) state, persists JSON, and pushes to [AudioFxService]. */
    fun updateStage(context: Context, transform: (StageSettings) -> StageSettings) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val next = transform(_stage.value)
        _stage.value = next
        runCatching { fxJson.encodeToString(StageSettings.serializer(), next) }
            .getOrNull()
            ?.let { encoded ->
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_STAGE_JSON, encoded)
                    .apply()
            }
        pushStageToFx(appCtx, next)
    }

    private fun pushStageToFx(context: Context? = appContextRef, settings: StageSettings = _stage.value) {
        if (settings.enabled && context != null) {
            StageNative.ensureHrtfLoaded(context)
        }
        val fx = audioFx ?: return
        val isSpeaker = if (context != null) {
            StageOutput.detect(context).isSpeaker(settings)
        } else {
            false
        }
        fx.stage = settings.toParams(isSpeaker)
    }

    fun saveFxPreset(context: Context, name: String) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val preset = FxPreset(
            id = "fx_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Preset" },
            reverb = ReverbSettings(
                enabled = reverbEnabled,
                mix = reverbMix,
                roomSize = reverbRoomSize,
                damping = reverbDamping,
                wet = reverbWet,
                dry = reverbDry,
                width = reverbWidth,
                preDelayMs = reverbPreDelayMs,
                lowCutHz = reverbLowCutHz,
                presetId = reverbPresetId,
            ),
            eightD = EightDSettings(
                enabled = eightDEnabled,
                rotationSpeedHz = eightDRotationSpeedHz,
                depth = eightDDepth,
                reverbLevel = eightDReverbLevel,
            ).normalized(),
            loudness = LoudnessSettings(
                enabled = loudnessEnabled,
                boostDb = loudnessBoostDb,
                compression = loudnessCompression,
                presetName = loudnessPresetName,
            ),
            spatial = SpatialSettings(
                enabled = spatialEnabled,
                isSpeakersMode = spatialIsSpeakersMode,
                headShadowHz = headShadowHz,
                crossfeedDb = crossfeedDb,
                speakerAngleDeg = speakerAngleDeg,
                amount = spatialAmount,
                mono = monoEnabled,
                surround = dolbySurroundEnabled,
                atmosModeId = dolbyAtmosMode.id,
                atmosObjectSeparation = atmosObjectSeparation,
                atmosDomeImmersion = atmosDomeImmersion,
            ),
            playback = PlaybackSettings(
                speed = lastSpeed,
                preservePitch = preservePitch,
                pitchSemitones = pitchSemitones,
            ),
            volume = VolumeSettings(
                enabled = exponentialVolumeEnabled,
                exponent = volumeExponent,
                limit = volumeLimit,
            ),
            stage = _stage.value.copy(outputKinds = emptyMap()),
            multiband = MultibandOrbitSettings(
                orbitModeName = orbitMode.name,
                orbitSpeedHz = orbitSpeedHz,
                orbitDepth = orbitDepth,
                lowOrbitDepth = lowOrbitDepth,
                lowOrbitSpeedHz = lowOrbitSpeedHz,
                lowOrbitAngleDeg = lowOrbitAngleDeg,
                midOrbitDepth = midOrbitDepth,
                midOrbitSpeedHz = midOrbitSpeedHz,
                midOrbitAngleDeg = midOrbitAngleDeg,
                highOrbitDepth = highOrbitDepth,
                highOrbitSpeedHz = highOrbitSpeedHz,
                highOrbitAngleDeg = highOrbitAngleDeg,
                customBandsRaw = CustomSpatialBand.serializeList(customBands),
                stereoImagerEnabled = stereoImagerEnabled,
                lowWidth = lowWidth,
                midWidth = midWidth,
                highWidth = highWidth,
                lowCrossoverHz = lowCrossoverHz,
                highCrossoverHz = highCrossoverHz,
                soundstageWidth = soundstageWidth,
                headphoneSurroundPlus = headphoneSurroundPlus,
            ),
        )
        _fxPresets.value = _fxPresets.value + preset
        _pickedFxPresetId.value = preset.id
        persistFxPresets(appCtx)
    }

    fun applyFxPreset(context: Context, id: String, state: MyPlayerUiStateHolder) {
        val preset = _fxPresets.value.firstOrNull { it.id == id } ?: return
        val appCtx = context.applicationContext
        appContextRef = appCtx

        val eightD = preset.eightD.normalized()
        eightDEnabled = eightD.enabled
        eightDRotationSpeedHz = eightD.rotationSpeedHz
        eightDDepth = eightD.depth
        eightDReverbLevel = eightD.reverbLevel
        val mb = preset.multiband
        if (mb != null) {
            orbitMode = runCatching { SpatialOrbitMode.valueOf(mb.orbitModeName) }
                .getOrDefault(if (eightD.enabled) SpatialOrbitMode.MODE_8D else SpatialOrbitMode.OFF)
            orbitSpeedHz = mb.orbitSpeedHz.coerceIn(0.01f, 2.0f)
            orbitDepth = mb.orbitDepth.coerceIn(0f, 1f)
            lowOrbitDepth = mb.lowOrbitDepth.coerceIn(0f, 1f)
            lowOrbitSpeedHz = mb.lowOrbitSpeedHz.coerceIn(-2.0f, 2.0f)
            lowOrbitAngleDeg = mb.lowOrbitAngleDeg.coerceIn(-180f, 180f)
            midOrbitDepth = mb.midOrbitDepth.coerceIn(0f, 1f)
            midOrbitSpeedHz = mb.midOrbitSpeedHz.coerceIn(-2.0f, 2.0f)
            midOrbitAngleDeg = mb.midOrbitAngleDeg.coerceIn(-180f, 180f)
            highOrbitDepth = mb.highOrbitDepth.coerceIn(0f, 1f)
            highOrbitSpeedHz = mb.highOrbitSpeedHz.coerceIn(-2.0f, 2.0f)
            highOrbitAngleDeg = mb.highOrbitAngleDeg.coerceIn(-180f, 180f)
            customBands = CustomSpatialBand.deserializeList(mb.customBandsRaw.ifBlank { null })
            stereoImagerEnabled = mb.stereoImagerEnabled
            lowWidth = mb.lowWidth.coerceIn(0f, 2f)
            midWidth = mb.midWidth.coerceIn(0f, 2f)
            highWidth = mb.highWidth.coerceIn(0f, 2f)
            lowCrossoverHz = mb.lowCrossoverHz.coerceIn(40f, 1000f)
            highCrossoverHz = mb.highCrossoverHz.coerceIn(800f, 16_000f)
            soundstageWidth = mb.soundstageWidth
            headphoneSurroundPlus = mb.headphoneSurroundPlus
            eightDEnabled = orbitMode != SpatialOrbitMode.OFF
        } else {
            // Keep unified 8D/16D orbit processor in sync with saved FX presets
            orbitMode = if (eightD.enabled) {
                if (orbitMode == SpatialOrbitMode.MODE_16D || orbitMode == SpatialOrbitMode.MODE_5BAND_SPLIT) orbitMode else SpatialOrbitMode.MODE_8D
            } else {
                SpatialOrbitMode.OFF
            }
            orbitSpeedHz = eightD.rotationSpeedHz.coerceIn(0.01f, 2.0f)
            orbitDepth = eightD.depth.coerceIn(0f, 1f)
        }

        reverbDry = preset.reverb.dry
        reverbWidth = preset.reverb.width
        reverbPreDelayMs = preset.reverb.preDelayMs
        reverbLowCutHz = preset.reverb.lowCutHz
        reverbPresetId = preset.reverb.presetId

        loudnessBoostDb = preset.loudness.boostDb
        loudnessCompression = preset.loudness.compression
        loudnessPresetName = preset.loudness.presetName

        speakerAngleDeg = preset.spatial.speakerAngleDeg
        dolbyAtmosMode = DolbyAtmosMode.fromId(preset.spatial.atmosModeId)
        atmosObjectSeparation = preset.spatial.atmosObjectSeparation.coerceIn(0f, 1f)
        atmosDomeImmersion = preset.spatial.atmosDomeImmersion.coerceIn(0f, 1f)

        volumeExponent = preset.volume.exponent.coerceIn(1f, 5f)
        volumeLimit = preset.volume.limit.coerceIn(0.05f, 1f)

        val preservedOutputKinds = _stage.value.outputKinds
        _stage.value = preset.stage.copy(outputKinds = preservedOutputKinds)

        state.reverbEnabled = preset.reverb.enabled
        state.reverbMix = preset.reverb.mix
        state.reverbRoomSize = preset.reverb.roomSize
        state.reverbDamping = preset.reverb.damping
        state.reverbWet = preset.reverb.wet
        preset.reverb.presetId?.let { pid ->
            state.reverbPreset = MyPlayerReverbPreset.entries
                .firstOrNull { it.label.equals(pid, ignoreCase = true) }?.label
                ?: pid.replaceFirstChar { it.uppercase() }
        }

        state.loudnessEnabled = preset.loudness.enabled

        state.spatialAudioEnabled = preset.spatial.enabled
        state.spatialMode = if (preset.spatial.isSpeakersMode) "Speakers" else "Crossfeed"
        state.headShadowHz = preset.spatial.headShadowHz
        state.crossfeedDb = preset.spatial.crossfeedDb
        state.spatialAmount = preset.spatial.amount
        state.monoAudio = preset.spatial.mono
        state.dolbyAtmosSurround = preset.spatial.surround

        state.playbackSpeed = preset.playback.speed.coerceIn(0.1f, 8.0f)
        state.preservePitch = preset.playback.preservePitch
        state.pitchSemitones = preset.playback.pitchSemitones
        state.playbackSpeedMode = if (preset.playback.isNormal) "Normal" else "Custom"

        state.exponentialVolume = preset.volume.enabled

        _pickedFxPresetId.value = preset.id
        state.saveAudioLabToPrefs()
        saveFineTune(appCtx)
        syncFromUiState(state)
    }

    fun releaseFxPreset(context: Context) {
        if (_pickedFxPresetId.value == null) return
        _pickedFxPresetId.value = null
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PICKED_PRESET_ID)
            .apply()
    }

    fun renameFxPreset(context: Context, id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        _fxPresets.value = _fxPresets.value.map {
            if (it.id == id) it.copy(name = trimmed) else it
        }
        persistFxPresets(context.applicationContext)
    }

    fun deleteFxPreset(context: Context, id: String) {
        _fxPresets.value = _fxPresets.value.filterNot { it.id == id }
        if (_pickedFxPresetId.value == id) {
            _pickedFxPresetId.value = null
        }
        persistFxPresets(context.applicationContext)
    }

    private fun persistFxPresets(context: Context) {
        val presetsJson = runCatching {
            fxJson.encodeToString(ListSerializer(FxPreset.serializer()), _fxPresets.value)
        }.getOrNull()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            if (presetsJson != null) putString(KEY_PRESETS_JSON, presetsJson)
            val picked = _pickedFxPresetId.value
            if (picked != null) putString(KEY_PICKED_PRESET_ID, picked) else remove(KEY_PICKED_PRESET_ID)
            apply()
        }
    }

    /** Fine-tune sliders that live only inside the Audio FX screen are remembered here. */
    fun saveFineTune(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val stageJson = runCatching { fxJson.encodeToString(StageSettings.serializer(), _stage.value) }.getOrNull()
        val presetsJson = runCatching {
            fxJson.encodeToString(ListSerializer(FxPreset.serializer()), _fxPresets.value)
        }.getOrNull()
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            putFloat("fx_reverb_dry", reverbDry)
            putFloat("fx_reverb_width", reverbWidth)
            putFloat("fx_reverb_predelay", reverbPreDelayMs)
            putFloat("fx_reverb_lowcut", reverbLowCutHz)
            putString("fx_reverb_preset", reverbPresetId ?: "room")
            putFloat("fx_loud_boost", loudnessBoostDb)
            putFloat("fx_loud_comp", loudnessCompression)
            putString("fx_loud_preset", loudnessPresetName)
            putBoolean("fx_autosense_on", autoSenseEnabled)
            putString("fx_autosense_mode", autoSenseMode.id)
            putFloat("fx_autosense_target_lufs", autoSenseTargetLufs)
            putFloat("fx_autosense_max_boost", autoSenseMaxBoostDb)
            putFloat("fx_autosense_max_cut", autoSenseMaxCutDb)
            if (autoSenseLockedLabel != null) {
                putString("fx_autosense_locked_label", autoSenseLockedLabel)
            } else {
                remove("fx_autosense_locked_label")
            }
            putFloat("fx_speaker_angle", speakerAngleDeg)
            putString("fx_atmos_mode", dolbyAtmosMode.id)
            putFloat("fx_atmos_sep", atmosObjectSeparation)
            putFloat("fx_atmos_immersion", atmosDomeImmersion)
            putString("fx_myplayer_crossmix_style", crossmixStyle.name)
            putString("fx_orbit_mode", orbitMode.name)
            putFloat("fx_orbit_speed", orbitSpeedHz)
            putFloat("fx_orbit_depth", orbitDepth)
            putFloat("fx_16d_low_depth", lowOrbitDepth)
            putFloat("fx_16d_low_speed", lowOrbitSpeedHz)
            putFloat("fx_16d_low_angle", lowOrbitAngleDeg)
            putFloat("fx_16d_mid_depth", midOrbitDepth)
            putFloat("fx_16d_mid_speed", midOrbitSpeedHz)
            putFloat("fx_16d_mid_angle", midOrbitAngleDeg)
            putFloat("fx_16d_high_depth", highOrbitDepth)
            putFloat("fx_16d_high_speed", highOrbitSpeedHz)
            putFloat("fx_16d_high_angle", highOrbitAngleDeg)
            putBoolean("fx_imager_on", stereoImagerEnabled)
            putFloat("fx_imager_low_w", lowWidth)
            putFloat("fx_imager_mid_w", midWidth)
            putFloat("fx_imager_high_w", highWidth)
            putFloat("fx_imager_low_xover", lowCrossoverHz)
            putFloat("fx_imager_high_xover", highCrossoverHz)
            putBoolean("fx_hp_surround_plus", headphoneSurroundPlus)
            putFloat("fx_soundstage_width", soundstageWidth)
            putString("fx_custom_bands_v2", CustomSpatialBand.serializeList(customBands))
            putBoolean("fx_eight_d_on", eightDEnabled)
            putFloat("fx_eight_d_speed", eightDRotationSpeedHz)
            putFloat("fx_eight_d_depth", eightDDepth)
            putFloat("fx_eight_d_reverb", eightDReverbLevel)
            putFloat("fx_vol_exponent", volumeExponent)
            putFloat("fx_vol_limit", volumeLimit)
            if (stageJson != null) putString(KEY_STAGE_JSON, stageJson)
            if (presetsJson != null) putString(KEY_PRESETS_JSON, presetsJson)
            val picked = _pickedFxPresetId.value
            if (picked != null) putString(KEY_PICKED_PRESET_ID, picked) else remove(KEY_PICKED_PRESET_ID)
            apply()
        }
    }

    fun loadFineTune(context: Context) {
        fineTuneLoaded = true
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val p = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        reverbDry = p.getFloat("fx_reverb_dry", reverbDry)
        reverbWidth = p.getFloat("fx_reverb_width", reverbWidth)
        reverbPreDelayMs = p.getFloat("fx_reverb_predelay", reverbPreDelayMs)
        reverbLowCutHz = p.getFloat("fx_reverb_lowcut", reverbLowCutHz)
        val savedRevPreset = p.getString("fx_reverb_preset", null)
            ?: p.getString("al_reverb_preset", null)
        if (!savedRevPreset.isNullOrBlank()) {
            reverbPresetId = savedRevPreset.lowercase()
        }
        loudnessBoostDb = p.getFloat("fx_loud_boost", loudnessBoostDb)
        loudnessCompression = p.getFloat("fx_loud_comp", loudnessCompression)
        loudnessPresetName = p.getString("fx_loud_preset", loudnessPresetName) ?: loudnessPresetName
        autoSenseEnabled = p.getBoolean("fx_autosense_on", autoSenseEnabled)
        autoSenseMode = AutoSenseTargetMode.fromId(p.getString("fx_autosense_mode", autoSenseMode.id))
        autoSenseTargetLufs = p.getFloat("fx_autosense_target_lufs", autoSenseTargetLufs).coerceIn(-24.0f, -8.0f)
        autoSenseMaxBoostDb = p.getFloat("fx_autosense_max_boost", autoSenseMaxBoostDb).coerceIn(0.0f, 12.0f)
        autoSenseMaxCutDb = p.getFloat("fx_autosense_max_cut", autoSenseMaxCutDb).coerceIn(0.0f, 18.0f)
        autoSenseLockedLabel = p.getString("fx_autosense_locked_label", null)?.takeIf { it.isNotBlank() }
        speakerAngleDeg = p.getFloat("fx_speaker_angle", speakerAngleDeg)
        dolbyAtmosMode = DolbyAtmosMode.fromId(p.getString("fx_atmos_mode", dolbyAtmosMode.id))
        atmosObjectSeparation = p.getFloat("fx_atmos_sep", atmosObjectSeparation).coerceIn(0f, 1f)
        atmosDomeImmersion = p.getFloat("fx_atmos_immersion", atmosDomeImmersion).coerceIn(0f, 1f)
        crossfadeEnabled = p.getBoolean("al_auto_xfade", crossfadeEnabled)
        manualCrossfadeEnabled = p.getBoolean("al_manual_xfade", manualCrossfadeEnabled)
        crossfadeSeconds = p.getFloat("al_xfade_len", crossfadeSeconds).coerceIn(1f, 12f)
        keepGaplessAlbums = p.getBoolean("al_gapless", p.getBoolean("al_gapless_albums", keepGaplessAlbums))
        p.getString("fx_myplayer_crossmix_style", null)?.takeIf { it.isNotBlank() }?.let { savedStyle ->
            runCatching { MyPlayerCrossmixStyle.valueOf(savedStyle) }.getOrNull()?.let { crossmixStyle = it }
        }
        p.getString("fx_orbit_mode", null)?.let { modeName ->
            runCatching { SpatialOrbitMode.valueOf(modeName) }.getOrNull()?.let { orbitMode = it }
        }
        orbitSpeedHz = p.getFloat("fx_orbit_speed", orbitSpeedHz).coerceIn(0.01f, 2.0f)
        orbitDepth = p.getFloat("fx_orbit_depth", orbitDepth).coerceIn(0f, 1f)
        stereoImagerEnabled = p.getBoolean("fx_imager_on", stereoImagerEnabled)
        lowWidth = p.getFloat("fx_imager_low_w", lowWidth).coerceIn(0f, 2f)
        midWidth = p.getFloat("fx_imager_mid_w", midWidth).coerceIn(0f, 2f)
        highWidth = p.getFloat("fx_imager_high_w", highWidth).coerceIn(0f, 2f)
        lowCrossoverHz = p.getFloat("fx_imager_low_xover", lowCrossoverHz).coerceIn(40f, 1000f)
        highCrossoverHz = p.getFloat("fx_imager_high_xover", highCrossoverHz).coerceIn(800f, 16_000f)
        headphoneSurroundPlus = p.getBoolean("fx_hp_surround_plus", headphoneSurroundPlus)
        soundstageWidth = p.getFloat("fx_soundstage_width", soundstageWidth)
        lowOrbitDepth = p.getFloat("fx_16d_low_depth", p.getFloat("fx_low_orbit_depth", lowOrbitDepth)).coerceIn(0f, 1f)
        lowOrbitSpeedHz = p.getFloat("fx_16d_low_speed", p.getFloat("fx_low_orbit_speed", lowOrbitSpeedHz)).coerceIn(-2.0f, 2.0f)
        lowOrbitAngleDeg = p.getFloat("fx_16d_low_angle", p.getFloat("fx_low_orbit_angle", lowOrbitAngleDeg)).coerceIn(-180f, 180f)
        midOrbitDepth = p.getFloat("fx_16d_mid_depth", p.getFloat("fx_mid_orbit_depth", midOrbitDepth)).coerceIn(0f, 1f)
        midOrbitSpeedHz = p.getFloat("fx_16d_mid_speed", p.getFloat("fx_mid_orbit_speed", midOrbitSpeedHz)).coerceIn(-2.0f, 2.0f)
        midOrbitAngleDeg = p.getFloat("fx_16d_mid_angle", p.getFloat("fx_mid_orbit_angle", midOrbitAngleDeg)).coerceIn(-180f, 180f)
        highOrbitDepth = p.getFloat("fx_16d_high_depth", p.getFloat("fx_high_orbit_depth", highOrbitDepth)).coerceIn(0f, 1f)
        highOrbitSpeedHz = p.getFloat("fx_16d_high_speed", p.getFloat("fx_high_orbit_speed", highOrbitSpeedHz)).coerceIn(-2.0f, 2.0f)
        highOrbitAngleDeg = p.getFloat("fx_16d_high_angle", p.getFloat("fx_high_orbit_angle", highOrbitAngleDeg)).coerceIn(-180f, 180f)
        customBands = CustomSpatialBand.deserializeList(p.getString("fx_custom_bands_v2", null))
        val legacyEightDOn = p.getBoolean("fx_eight_d_on", false)
        eightDRotationSpeedHz = p.getFloat("fx_eight_d_speed", eightDRotationSpeedHz).coerceIn(0.01f, 2.0f)
        eightDDepth = p.getFloat("fx_eight_d_depth", eightDDepth).coerceIn(0f, 1f)
        eightDReverbLevel = p.getFloat("fx_eight_d_reverb", eightDReverbLevel).coerceIn(0f, 1f)
        // Migrate legacy standalone 8D toggle into unified orbitMode if orbitMode was unset
        if (legacyEightDOn && orbitMode == SpatialOrbitMode.OFF && p.getString("fx_orbit_mode", null) == null) {
            orbitMode = SpatialOrbitMode.MODE_8D
            orbitSpeedHz = eightDRotationSpeedHz.coerceIn(0.01f, 2.0f)
            orbitDepth = eightDDepth.coerceIn(0f, 1f)
        }
        eightDEnabled = orbitMode != SpatialOrbitMode.OFF
        volumeExponent = p.getFloat("fx_vol_exponent", volumeExponent).coerceIn(1f, 5f)
        volumeLimit = p.getFloat("fx_vol_limit", volumeLimit).coerceIn(0.05f, 1f)
        p.getString(KEY_STAGE_JSON, null)?.let { raw ->
            runCatching { fxJson.decodeFromString(StageSettings.serializer(), raw) }.getOrNull()?.let {
                _stage.value = it
            }
        }
        p.getString(KEY_PRESETS_JSON, null)?.let { raw ->
            runCatching { fxJson.decodeFromString(ListSerializer(FxPreset.serializer()), raw) }.getOrNull()?.let {
                _fxPresets.value = it
            }
        }
        _pickedFxPresetId.value = p.getString(KEY_PICKED_PRESET_ID, null)
            ?.takeIf { id -> _fxPresets.value.any { it.id == id } }
        pushFx()
        pushEqToMasterDsp()
    }

    private fun notifyEightDReverbIfChanged() {
        if (eightDEnabled != lastEightDEnabled || eightDReverbLevel != lastEightDReverbLevel) {
            lastEightDEnabled = eightDEnabled
            lastEightDReverbLevel = eightDReverbLevel
            onUpdateEightDReverb?.invoke(eightDEnabled, eightDReverbLevel)
        }
    }

    fun pushFx() {
        // Keep unified 8D/16D state consistent across Multiband8d16dAudioProcessor, FxPresets, and 8D Room Reverb
        val orbitActive = orbitMode != SpatialOrbitMode.OFF
        eightDEnabled = orbitActive
        eightDRotationSpeedHz = orbitSpeedHz.coerceIn(0.01f, 2.0f)
        eightDDepth = orbitDepth.coerceIn(0f, 1f)
        notifyEightDReverbIfChanged()
        val fx = audioFx ?: return
        fx.reverb = ReverbParams(
            reverbEnabled, reverbMix, reverbRoomSize, reverbDamping, reverbWet,
            reverbDry, reverbWidth, reverbPreDelayMs, reverbLowCutHz,
        )
        fx.loudness = LoudnessParams(loudnessEnabled, loudnessBoostDb, loudnessCompression)
        fx.autoSense = AutoSenseLoudnessParams(
            enabled = autoSenseEnabled,
            mode = autoSenseMode,
            targetLufs = autoSenseTargetLufs.coerceIn(-24.0f, -8.0f),
            maxBoostDb = autoSenseMaxBoostDb.coerceIn(0.0f, 12.0f),
            maxCutDb = autoSenseMaxCutDb.coerceIn(0.0f, 18.0f),
            lockedReferenceLabel = autoSenseLockedLabel
        )
        fx.spatial = SpatialParams(
            enabled = spatialEnabled,
            mode = if (spatialIsSpeakersMode) SpatialMode.Speakers else SpatialMode.Crossfeed,
            cutoffHz = headShadowHz,
            feedDb = kotlin.math.abs(crossfeedDb),
            speakerAngle = speakerAngleDeg,
            amount = spatialAmount,
            surround = dolbySurroundEnabled,
            atmosMode = dolbyAtmosMode,
            atmosObjectSeparation = atmosObjectSeparation,
            atmosDomeImmersion = atmosDomeImmersion,
            mono = monoEnabled,
        )
        fx.imager8d = SpatialImager8dParams(
            orbitMode = orbitMode,
            orbitSpeedHz = orbitSpeedHz,
            orbitDepth = orbitDepth,
            lowOrbitDepth = lowOrbitDepth,
            lowOrbitSpeedHz = lowOrbitSpeedHz,
            lowOrbitAngleDeg = lowOrbitAngleDeg,
            midOrbitDepth = midOrbitDepth,
            midOrbitSpeedHz = midOrbitSpeedHz,
            midOrbitAngleDeg = midOrbitAngleDeg,
            highOrbitDepth = highOrbitDepth,
            highOrbitSpeedHz = highOrbitSpeedHz,
            highOrbitAngleDeg = highOrbitAngleDeg,
            customBands = customBands,
            soundstageWidth = soundstageWidth,
            imagerEnabled = stereoImagerEnabled,
            lowWidth = lowWidth,
            midWidth = midWidth,
            highWidth = highWidth,
            lowCrossoverHz = lowCrossoverHz,
            highCrossoverHz = highCrossoverHz,
            headphoneSurroundPlus = headphoneSurroundPlus,
        )
        fx.eightD = EightDParams(
            enabled = eightDEnabled,
            rotationSpeedHz = eightDRotationSpeedHz.coerceIn(0.01f, 2.0f),
            depth = eightDDepth.coerceIn(0f, 1f),
            reverbLevel = eightDReverbLevel.coerceIn(0f, 1f),
        )
        fx.normalize = evenOutSongs
        fx.replayGain = ReplayGainParams(replayGainMode, replayGainPreampDb)
        val curve = VolumeCurve(
            enabled = exponentialVolumeEnabled,
            exponent = volumeExponent.coerceIn(1f, 5f),
            limit = volumeLimit.coerceIn(0.05f, 1f),
        )
        if (curve != fx.volumeCurve) fx.volumeCurve = curve
        pushStageToFx(appContextRef, _stage.value)
        onFxActivityChanged?.invoke()
    }
}
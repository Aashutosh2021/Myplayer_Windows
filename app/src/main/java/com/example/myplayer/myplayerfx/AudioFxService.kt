package com.example.myplayer.myplayerfx

import com.example.myplayer.myplayerfx.audio.AutoSenseLoudnessParams
import com.example.myplayer.myplayerfx.audio.EightDParams
import com.example.myplayer.myplayerfx.audio.LoudnessParams
import com.example.myplayer.myplayerfx.audio.ReplayGainParams
import com.example.myplayer.myplayerfx.audio.ReverbParams
import com.example.myplayer.myplayerfx.audio.SpatialImager8dParams
import com.example.myplayer.myplayerfx.audio.SpatialParams
import com.example.myplayer.myplayerfx.audio.VolumeCurve
import com.example.myplayer.myplayerfx.stage.StageNative
import com.example.myplayer.myplayerfx.stage.StageParams
import javax.inject.Inject
import javax.inject.Singleton

/** the audio fx settings every player's effects read at the start of each buffer */
@Singleton
class AudioFxService @Inject constructor() {
    @Volatile
    var eightD: EightDParams = EightDParams()

    @Volatile
    var reverb: ReverbParams = ReverbParams()

    @Volatile
    var loudness: LoudnessParams = LoudnessParams()

    /** Smooth sleep-timer fade-out gain multiplier (0f..1f), applied uniformly across playback decks. */
    @Volatile
    var sleepTimerGainMultiplier: Float = 1.0f

    /** Real-time K-weighted Auto-Sense loudness normalizer (matches quiet & loud songs automatically). */
    @Volatile
    var autoSense: AutoSenseLoudnessParams = AutoSenseLoudnessParams()

    /** Live measured K-weighted loudness of the currently playing song (in LUFS). */
    @Volatile
    var autoSenseMeasuredLufs: Float = -70f

    /** Live gain currently applied by Auto-Sense Loudness in dB (+ boost for quiet songs, - cut for loud songs). */
    @Volatile
    var autoSenseAppliedGainDb: Float = 0f

    @Volatile
    var spatial: SpatialParams = SpatialParams()

    /** 3d sims as the stage room reads it; while it plays, spatial's own stereo modes step aside */
    @Volatile
    var stage: StageParams = StageParams.Off

    /** how loud each kind of sound in the room is right now (0..1, StageSource order), written by the playback thread for the room's dots */
    val stageLevels = FloatArray(StageNative.Kinds)

    @Volatile
    var imager8d: SpatialImager8dParams = SpatialImager8dParams()

    /** replaced, never mutated: the sink notices a new curve by identity */
    @Volatile
    var volumeCurve: VolumeCurve = VolumeCurve()

    /** "even out songs": youtube's loudness numbers, or a file's own replaygain */
    @Volatile
    var normalize: Boolean = true

    @Volatile
    var replayGain: ReplayGainParams = ReplayGainParams()

    /** how much the loudness stage is pulling peaks down right now, in db (0 or less), for the meter */
    @Volatile
    var loudnessReductionDb: Float = 0f

    /**
     * Returns true when any user-enabled Audio FX Lab stage (8D/16D/Band Split, Stereo Imager,
     * Soundstage, Spatial, Dolby Atmos, Mono, 3D Stage, Reverb, Loudness, or Mixer) is active.
     */
    fun hasActiveFx(mixerActive: Boolean = false): Boolean =
        imager8d.isAnyActive ||
            spatial.enabled ||
            spatial.surround ||
            spatial.mono ||
            stage.enabled ||
            reverb.enabled ||
            loudness.enabled ||
            mixerActive

    /**
     * When true (Bit-Perfect Mode or Exclusive Output), all MyPlayerFX DSP stages
     * (Stage, 8D/16D, Spatial, Reverb, Loudness) and digital attenuation are bypassed.
     */
    @Volatile
    var bitPerfectBypass: Boolean = false

    /**
     * When true (USB DAC connected with Software Volume disabled), keeps digital sink gain at
     * unity (1.0f) so the DAC handles volume in hardware.
     */
    @Volatile
    var hardwareVolumeBypass: Boolean = false
}


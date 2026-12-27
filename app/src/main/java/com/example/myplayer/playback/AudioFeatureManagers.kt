package com.example.myplayer.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.example.myplayer.data.local.dao.CachedLyricsDao
import com.example.myplayer.data.local.dao.PlaylistTransitionDao
import com.example.myplayer.di.AppContainer
import com.example.myplayer.mixit.MixItPlanner
import com.example.myplayer.myplayerfx.AudioFxService
import com.example.myplayer.myplayerfx.DesktopMyPlayerDspPipeline
import com.example.myplayer.playback.automix.AutoMixCamelotClassifier
import com.example.myplayer.playback.automix.AutoMixPhase
import com.example.myplayer.playback.automix.AutoMixTelemetry
import com.example.myplayer.playback.automix.CamelotKey
import com.example.myplayer.playback.automix.CrossmixAnalysisRepository
import com.example.myplayer.playback.automix.CrossmixPlan
import com.example.myplayer.playback.automix.CrossmixPlanner
import com.example.myplayer.playback.automix.CrossmixRole
import com.example.myplayer.playback.automix.CrossmixSettings
import com.example.myplayer.playback.automix.CrossmixTrackInput
import com.example.myplayer.playback.automix.HarmonicCompatibilityTier
import com.example.myplayer.playback.automix.TrackAnalysis
import com.example.myplayer.playback.dsp.MyPlayerCrossmixAudioProcessor
import com.example.myplayer.playback.dsp.MyPlayerCrossmixRole
import com.example.myplayer.playback.dsp.MyPlayerCrossmixStyle
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(UnstableApi::class)
@Singleton
class AudioFeatureManagers @Inject constructor(
    private val context: Context = Context.DEFAULT,
    private val okHttpClient: OkHttpClient = OkHttpClient(),
    private val analysisRepository: CrossmixAnalysisRepository? = null,
    private val playlistTransitionDao: PlaylistTransitionDao? = null,
    private val cachedLyricsDao: CachedLyricsDao? = null,
) {
    constructor() : this(Context.DEFAULT, OkHttpClient(), null, null, null)
    constructor(okHttpClient: OkHttpClient) : this(Context.DEFAULT, okHttpClient, null, null, null)
    constructor(context: Context, okHttpClient: OkHttpClient) : this(context, okHttpClient, null, null, null)

    @Volatile var autoMixProEnabled: Boolean = true
    @Volatile var isCrossfading: Boolean = false
        private set

    var nextQueueMediaItemProvider: (() -> MediaItem?)? = null

    private var crossfadeJob: Job? = null
    private var preparePlanJob: Job? = null
    private var telemetryClearJob: Job? = null
    private var monitorScope: CoroutineScope? = null

    private var activePlaylistId: Long? = null
    private var activePlaylistMixItEnabled: Boolean = false
    private var preparedTransition: PreparedTransition? = null
    private var preparingKey: String? = null
    @Volatile private var abortRequested: Boolean = false
    @Volatile private var autoMixSpeedShifted: Boolean = false

    private val _automixTelemetry = sharedTelemetry
    val automixTelemetry: StateFlow<AutoMixTelemetry> = _automixTelemetry.asStateFlow()

    private val resolvedAnalysisRepo: CrossmixAnalysisRepository by lazy {
        analysisRepository
            ?: (AppContainer.resolveDependency(CrossmixAnalysisRepository::class.java) as? CrossmixAnalysisRepository)
            ?: CrossmixAnalysisRepository(context)
    }
    private val resolvedTransitionDao: PlaylistTransitionDao? by lazy {
        playlistTransitionDao
            ?: (AppContainer.resolveDependency(PlaylistTransitionDao::class.java) as? PlaylistTransitionDao)
    }
    private val resolvedLyricsDao: CachedLyricsDao? by lazy {
        cachedLyricsDao
            ?: (AppContainer.resolveDependency(CachedLyricsDao::class.java) as? CachedLyricsDao)
    }

    private data class PreparedTransition(
        val key: String,
        val plan: CrossmixPlan,
        val outAnalysis: TrackAnalysis?,
        val inAnalysis: TrackAnalysis?,
        val keyPairLabel: String?,
        val harmonicTier: HarmonicCompatibilityTier?,
        val isCustomMixIt: Boolean,
    )

    companion object {
        private const val CROSSFADE_FRAME_MS = 50L
        private const val INCOMING_START_WAIT_MS = 10_000L
        private const val PRE_ANALYSIS_WINDOW_MS = 32_000L

        internal val sharedTelemetry = MutableStateFlow(AutoMixTelemetry())

        internal fun shouldRunCrossfadeMonitor(
            bitPerfectBlocked: Boolean,
            crossfadeStoreEnabled: Boolean,
            dspCrossfadeEnabled: Boolean,
            activePlaylistMixItEnabled: Boolean
        ): Boolean = !bitPerfectBlocked && (crossfadeStoreEnabled || dspCrossfadeEnabled || activePlaylistMixItEnabled)

        internal fun equalPowerGains(progress: Float): Pair<Float, Float> {
            val p = progress.coerceIn(0f, 1f)
            val theta = p * (PI / 2.0)
            return cos(theta).toFloat().coerceIn(0f, 1f) to sin(theta).toFloat().coerceIn(0f, 1f)
        }
    }

    fun setPlaylistMixContext(playlistId: Long?, mixItEnabled: Boolean) {
        val changed = activePlaylistId != playlistId || activePlaylistMixItEnabled != mixItEnabled
        activePlaylistId = playlistId
        activePlaylistMixItEnabled = mixItEnabled
        if (changed) {
            preparedTransition = null
            preparingKey = null
            if (!isCrossfading && _automixTelemetry.value.phase == AutoMixPhase.ARMED) {
                _automixTelemetry.value = AutoMixTelemetry()
            }
        }
    }

    fun toggleSystemAudioEffects(audioSessionId: Int, enable: Boolean) {
        // Desktop Windows: Audio FX handled natively via DesktopMyPlayerDspPipeline & DesktopAudioBackend
    }

    /**
     * Windows Dual-Deck AutoMix Pro / MixIt / Equal-Power Crossfade Monitor.
     * Supports both local multi-item queues and 1-item online queues via [nextQueueMediaItemProvider].
     */
    fun attachCrossfadeMonitor(
        scope: CoroutineScope,
        player: Player,
        isEnabled: () -> Boolean,
        crossfadeDurationSec: Int = 5,
        crossfadeSecondsProvider: () -> Float = {
            if (MyPlayerAudioFxDspBridge.crossfadeEnabled) MyPlayerAudioFxDspBridge.crossfadeSeconds
            else crossfadeDurationSec.toFloat()
        },
        onTriggerNextTrack: (() -> Unit)? = null
    ) {
        monitorScope = scope
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch(Dispatchers.Main) {
            var lastTriggeredKey: String? = null
            var lastPreparedCheckKey: String? = null

            while (isActive) {
                delay(75L)

                val audioFx = AppContainer.resolveDependency(AudioFxService::class.java) as? AudioFxService
                val bitPerfectBlocked = DesktopAudioBackend.bitPerfectActive || audioFx?.bitPerfectBypass == true
                val mixEnabled = shouldRunCrossfadeMonitor(
                    bitPerfectBlocked = bitPerfectBlocked,
                    crossfadeStoreEnabled = isEnabled(),
                    dspCrossfadeEnabled = MyPlayerAudioFxDspBridge.crossfadeEnabled,
                    activePlaylistMixItEnabled = activePlaylistMixItEnabled
                )

                if (!mixEnabled) {
                    if (!isCrossfading && player.volume < 1f) player.volume = 1f
                    DesktopMyPlayerDspPipeline.crossfadeBassCutFactor = 0f
                    if (!isCrossfading && _automixTelemetry.value.phase == AutoMixPhase.ARMED) {
                        _automixTelemetry.value = AutoMixTelemetry()
                    }
                    continue
                }

                if (!player.isPlaying || player.repeatMode == Player.REPEAT_MODE_ONE) {
                    continue
                }

                val duration = player.duration
                val position = player.currentPosition
                val currentItem = player.currentMediaItem ?: continue
                val currentMediaId = currentItem.mediaId
                val nextItem = resolveNextMediaItem(player)
                val transitionKey = if (nextItem != null) "$currentMediaId->${nextItem.mediaId}" else currentMediaId

                if (!isCrossfading && position < 2_000L) {
                    lastTriggeredKey = null
                    if (transitionKey != lastPreparedCheckKey) {
                        lastPreparedCheckKey = transitionKey
                        if (_automixTelemetry.value.phase == AutoMixPhase.ARMED) {
                            _automixTelemetry.value = AutoMixTelemetry()
                        }
                    }
                }

                if (duration <= 10_000L || position <= 1_500L) continue

                val remainingMs = duration - position
                val baseFadeSec = crossfadeSecondsProvider().coerceIn(1f, 12f)
                val defaultWindowMs = (baseFadeSec * 1000f).toLong().coerceIn(1000L, (duration / 2).coerceAtLeast(1500L))

                // Pre-analyze outgoing & incoming tracks before the crossfade window opens
                if ((autoMixProEnabled || activePlaylistMixItEnabled) &&
                    nextItem != null &&
                    nextItem.mediaId != currentMediaId &&
                    remainingMs in 1_500L..PRE_ANALYSIS_WINDOW_MS &&
                    preparedTransition?.key != transitionKey &&
                    preparingKey != transitionKey
                ) {
                    prepareAutoMixOrMixItAsync(
                        scope = scope,
                        outgoingKey = transitionKey,
                        outgoingItem = currentItem,
                        outgoingDurationMs = duration,
                        incomingItem = nextItem,
                    )
                }

                val activePrepared = preparedTransition?.takeIf { it.key == transitionKey }
                val activePlan = activePrepared?.plan
                val planWindowMs = activePlan?.let { (duration - it.outStartMs).coerceIn(1_200L, 28_000L) }
                val triggerWindowMs = planWindowMs ?: defaultWindowMs
                val overlapMs = activePlan?.let {
                    (it.effectiveLengthBeats * it.outBeatMs).toLong().coerceIn(1_200L, 28_000L)
                } ?: defaultWindowMs

                val shouldTrigger = remainingMs in 350L..triggerWindowMs &&
                    lastTriggeredKey != transitionKey &&
                    nextItem != null

                if (shouldTrigger) {
                    lastTriggeredKey = transitionKey
                    executeDualDeckTransition(
                        scope = scope,
                        player = player,
                        outgoingItem = currentItem,
                        outgoingMediaId = currentMediaId,
                        incomingItem = nextItem,
                        outgoingDurationMs = duration,
                        outgoingPosAtStartMs = position.coerceAtLeast(0L),
                        requestedOverlapMs = overlapMs.coerceAtMost(remainingMs.coerceAtLeast(1_000L)),
                        prepared = activePrepared,
                        style = MyPlayerAudioFxDspBridge.crossmixStyle,
                        onTriggerNextTrack = onTriggerNextTrack,
                    )
                } else if (!isCrossfading && !DesktopAudioBackend.isCrossfading && player.volume < 1f && remainingMs > triggerWindowMs) {
                    player.volume = 1f
                }
            }
        }
    }

    private fun resolveNextMediaItem(player: Player): MediaItem? {
        nextQueueMediaItemProvider?.invoke()?.let { return it }
        if (player.mediaItemCount > 1 && player.hasNextMediaItem()) {
            val nextIdx = player.currentMediaItemIndex + 1
            val wrapped = if (nextIdx >= player.mediaItemCount && player.repeatMode == Player.REPEAT_MODE_ALL) 0 else nextIdx
            return player.getMediaItemAt(wrapped)
        }
        return null
    }

    private fun prepareAutoMixOrMixItAsync(
        scope: CoroutineScope,
        outgoingKey: String,
        outgoingItem: MediaItem,
        outgoingDurationMs: Long,
        incomingItem: MediaItem,
    ) {
        preparingKey = outgoingKey
        preparePlanJob?.cancel()
        preparePlanJob = scope.launch(Dispatchers.IO) {
            try {
                val outId = outgoingItem.mediaId
                val inId = incomingItem.mediaId
                val customTransition = activePlaylistId?.takeIf { activePlaylistMixItEnabled }?.let { pid ->
                    runCatching { resolvedTransitionDao?.getTransitionSync(pid, outId, inId) }.getOrNull()
                }
                val outAnalysis = runCatching { resolvedAnalysisRepo.analyze(outgoingItem, wholeTrack = true) }.getOrNull()
                val inAnalysis = runCatching { resolvedAnalysisRepo.analyze(incomingItem, wholeTrack = customTransition != null) }.getOrNull()

                val outTitle = outgoingItem.mediaMetadata.title?.toString().orEmpty()
                val outArtist = outgoingItem.mediaMetadata.artist?.toString().orEmpty()
                val inTitle = incomingItem.mediaMetadata.title?.toString().orEmpty()
                val inArtist = incomingItem.mediaMetadata.artist?.toString().orEmpty()

                val outLyrics = runCatching {
                    resolvedLyricsDao?.getLyricsForSongOrMetadata(outId, outTitle, outArtist)?.syncedLyrics
                }.getOrNull()
                val inLyrics = runCatching {
                    resolvedLyricsDao?.getLyricsForSongOrMetadata(inId, inTitle, inArtist)?.syncedLyrics
                }.getOrNull()

                val plan = when {
                    customTransition != null -> MixItPlanner.buildPlan(
                        transition = customTransition,
                        outDurationMs = outgoingDurationMs,
                        inDurationMs = (inAnalysis?.analyzedMs ?: 180_000L),
                        outAnalysis = outAnalysis,
                        inAnalysis = inAnalysis,
                    )
                    autoMixProEnabled -> CrossmixPlanner.plan(
                        outgoing = CrossmixTrackInput(outId, outgoingDurationMs, outAnalysis, outLyrics),
                        incoming = CrossmixTrackInput(inId, inAnalysis?.analyzedMs ?: 180_000L, inAnalysis, inLyrics),
                        settings = CrossmixSettings.Default,
                    )
                    else -> null
                } ?: return@launch

                val keyOut = outAnalysis?.key?.let { AutoMixCamelotClassifier.parseToCamelotKey(it) } ?: CamelotKey.UNKNOWN
                val keyIn = inAnalysis?.key?.let { AutoMixCamelotClassifier.parseToCamelotKey(it) } ?: CamelotKey.UNKNOWN
                val harmonic = if (keyOut.isValid && keyIn.isValid) {
                    AutoMixCamelotClassifier.evaluateCompatibility(keyOut, keyIn)
                } else null

                preparedTransition = PreparedTransition(
                    key = outgoingKey,
                    plan = plan,
                    outAnalysis = outAnalysis,
                    inAnalysis = inAnalysis,
                    keyPairLabel = harmonic?.keyPairLabel,
                    harmonicTier = harmonic?.tier,
                    isCustomMixIt = customTransition != null,
                )

                val durMs = (plan.effectiveLengthBeats * plan.outBeatMs).toLong().coerceIn(1_500L, 28_000L)
                _automixTelemetry.value = AutoMixTelemetry(
                    phase = AutoMixPhase.ARMED,
                    styleLabel = plan.displayLabel,
                    syncedBpm = outAnalysis?.bpm?.toDouble(),
                    outgoingBpm = outAnalysis?.bpm?.toDouble(),
                    incomingBpm = inAnalysis?.bpm?.toDouble(),
                    keyPairLabel = harmonic?.keyPairLabel,
                    harmonicTier = harmonic?.tier,
                    isVocalProtected = plan.yieldAmount > 0.01f,
                    isCustomMixIt = customTransition != null,
                    bars = (plan.lengthBeats / 4).takeIf { it >= 1 },
                    blendProgress = 0f,
                    transitionDurationMs = durMs,
                    cueOutMs = plan.outStartMs,
                    cueInMs = plan.inStartMs,
                    outgoingTitle = outTitle.ifBlank { "Track 1" },
                    outgoingArtist = outArtist,
                    outgoingArtUri = outgoingItem.mediaMetadata.artworkUri?.toString(),
                    outgoingDurationMs = outgoingDurationMs,
                    outgoingWaveform = outAnalysis?.waveform ?: FloatArray(0),
                    incomingTitle = inTitle.ifBlank { "Track 2" },
                    incomingArtist = inArtist,
                    incomingArtUri = incomingItem.mediaMetadata.artworkUri?.toString(),
                    incomingDurationMs = inAnalysis?.analyzedMs ?: 0L,
                    incomingWaveform = inAnalysis?.waveform ?: FloatArray(0),
                )
            } finally {
                if (preparingKey == outgoingKey) preparingKey = null
            }
        }
    }

    private suspend fun executeDualDeckTransition(
        scope: CoroutineScope,
        player: Player,
        outgoingItem: MediaItem,
        outgoingMediaId: String,
        incomingItem: MediaItem?,
        outgoingDurationMs: Long,
        outgoingPosAtStartMs: Long,
        requestedOverlapMs: Long,
        prepared: PreparedTransition?,
        style: MyPlayerCrossmixStyle,
        onTriggerNextTrack: (() -> Unit)?,
    ) {
        abortRequested = false
        isCrossfading = true
        val startOutgoingVol = player.volume.coerceIn(0.1f, 1.0f)
        val plan = prepared?.plan

        val outProc = DesktopAudioBackend.outgoingCrossmixProcessor
        val inProc = DesktopAudioBackend.incomingCrossmixProcessor()
        val scripted = plan != null && inProc != null

        var handedOff = false
        var speedShifted = false

        try {
            if (scripted && plan != null && inProc != null) {
                val outSpeed = if (plan.beatMatched) plan.outSpeed.coerceIn(0.88f, 1.15f) else 1f
                if (abs(outSpeed - 1f) > 0.002f) {
                    DesktopAudioBackend.setSpeed(outSpeed)
                    autoMixSpeedShifted = true
                }
                outProc.arm(
                    MyPlayerCrossmixAudioProcessor.Script(
                        role = CrossmixRole.Outgoing,
                        style = plan.style,
                        variation = plan.variation,
                        lengthBeats = plan.effectiveLengthBeats,
                        anchorMs = outgoingPosAtStartMs.toDouble(),
                        mediaPerBeatMs = plan.outBeatMs,
                        musicalBeatMs = plan.outBeatMs,
                        endBeat = plan.effectiveLengthBeats + plan.effectiveTailBeats,
                        calibrationMs = outgoingPosAtStartMs.toDouble(),
                        calibrationNanos = System.nanoTime(),
                        yieldAmount = plan.yieldAmount,
                        swapBeat = plan.effectiveSwapBeat,
                        mixIt = plan.mixIt,
                    )
                )
            } else {
                outProc.arm(MyPlayerCrossmixRole.Outgoing, style, initialProgress = 0f)
            }

            handedOff = DesktopAudioBackend.beginCrossfadeHandoff(requestedOverlapMs, managedExternally = true)
            if (!handedOff) {
                outProc.clear()
                val outSteps = 10
                val outDelay = (requestedOverlapMs / (outSteps * 2)).coerceIn(30L, 100L)
                for (s in 1..outSteps) {
                    if (abortRequested) return
                    val p = s.toFloat() / outSteps.toFloat()
                    player.volume = cos(p * (PI / 2.0)).toFloat().coerceIn(0.05f, 1.0f)
                    delay(outDelay)
                }
            }

            if (handedOff && scripted && plan != null && inProc != null) {
                val inStartMs = plan.inStartMs.coerceAtLeast(0L)
                DesktopAudioBackend.pendingStartPositionMs = inStartMs
                if (plan.beatMatched) {
                    val targetInSpeed = plan.inSpeed.coerceIn(0.85f, 1.18f)
                    if (abs(targetInSpeed - 1f) > 0.002f) {
                        DesktopAudioBackend.setSpeed(targetInSpeed)
                        player.playbackParameters = PlaybackParameters(targetInSpeed, 1f)
                        speedShifted = true
                        autoMixSpeedShifted = true
                    }
                }
                inProc.arm(
                    MyPlayerCrossmixAudioProcessor.Script(
                        role = CrossmixRole.Incoming,
                        style = plan.style,
                        variation = plan.variation,
                        lengthBeats = plan.effectiveLengthBeats,
                        anchorMs = plan.inMediaAt(0f),
                        mediaPerBeatMs = plan.inMediaPerBeat,
                        musicalBeatMs = plan.inMediaPerBeat,
                        endBeat = plan.inSettledBeat,
                        calibrationMs = inStartMs.toDouble(),
                        calibrationNanos = System.nanoTime(),
                        yieldAmount = plan.yieldAmount,
                        swapBeat = plan.effectiveSwapBeat,
                        mixIt = plan.mixIt,
                    )
                )
                DesktopAudioBackend.outgoingEnvelope = 1.0f
                player.volume = 1.0f
            } else {
                inProc?.arm(MyPlayerCrossmixRole.Incoming, style, initialProgress = 0f)
                DesktopAudioBackend.outgoingEnvelope = startOutgoingVol
                player.volume = 0.04f
            }

            DesktopAudioBackend.isAutoCrossfadePending = handedOff
            if (player.mediaItemCount > 1 && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            } else {
                onTriggerNextTrack?.invoke()
            }

            // Wait for incoming track to start producing audio
            var waitedMs = 0L
            while (!abortRequested && waitedMs < INCOMING_START_WAIT_MS) {
                val newId = player.currentMediaItem?.mediaId ?: ""
                if (newId != outgoingMediaId && player.isPlaying) break
                delay(50L)
                waitedMs += 50L
            }
            if (abortRequested) return

            val effectiveDurationMs = requestedOverlapMs.coerceIn(800L, 28_000L)
            telemetryClearJob?.cancel()
            val baseTelemetry = _automixTelemetry.value.takeIf { it.phase == AutoMixPhase.ARMED }
                ?: AutoMixTelemetry(
                    phase = AutoMixPhase.BLENDING,
                    styleLabel = plan?.displayLabel ?: style.label,
                    syncedBpm = prepared?.outAnalysis?.bpm?.toDouble(),
                    outgoingBpm = prepared?.outAnalysis?.bpm?.toDouble(),
                    incomingBpm = prepared?.inAnalysis?.bpm?.toDouble(),
                    keyPairLabel = prepared?.keyPairLabel,
                    harmonicTier = prepared?.harmonicTier,
                    isVocalProtected = (plan?.yieldAmount ?: 0f) > 0.01f,
                    isCustomMixIt = prepared?.isCustomMixIt == true,
                    transitionDurationMs = effectiveDurationMs,
                    outgoingTitle = outgoingItem.mediaMetadata.title?.toString() ?: "Track 1",
                    outgoingArtist = outgoingItem.mediaMetadata.artist?.toString().orEmpty(),
                    outgoingArtUri = outgoingItem.mediaMetadata.artworkUri?.toString(),
                    outgoingDurationMs = outgoingDurationMs,
                    incomingTitle = incomingItem?.mediaMetadata?.title?.toString() ?: "Track 2",
                    incomingArtist = incomingItem?.mediaMetadata?.artist?.toString().orEmpty(),
                    incomingArtUri = incomingItem?.mediaMetadata?.artworkUri?.toString(),
                    incomingDurationMs = prepared?.inAnalysis?.analyzedMs ?: 0L,
                )
            _automixTelemetry.value = baseTelemetry.copy(phase = AutoMixPhase.BLENDING, blendProgress = 0f)

            var heardMs = 0L
            var lastClockMs = System.currentTimeMillis()
            while (!abortRequested && heardMs < effectiveDurationMs) {
                delay(CROSSFADE_FRAME_MS)
                if (handedOff && !DesktopAudioBackend.isCrossfading) break

                val now = System.currentTimeMillis()
                val wallDelta = (now - lastClockMs).coerceIn(0L, 250L)
                lastClockMs = now
                if (player.isPlaying) {
                    heardMs += wallDelta
                }

                val progress = (heardMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
                _automixTelemetry.value = _automixTelemetry.value.copy(blendProgress = progress)

                if (scripted && plan != null && inProc != null) {
                    if (!outProc.currentBeat.isNaN() && !inProc.currentBeat.isNaN()) {
                        val beatDelta = (inProc.currentBeat - outProc.currentBeat).toDouble()
                        val errMs = beatDelta * plan.inMediaPerBeat
                        if (errMs in -350.0..350.0) {
                            inProc.setBeatLockDelay(maxOf(0.0, errMs))
                        }
                    }
                } else {
                    outProc.updateProgress(progress)
                    inProc?.updateProgress(progress)
                    val (outGain, inGain) = equalPowerGains(progress)
                    DesktopAudioBackend.outgoingEnvelope = (startOutgoingVol * outGain).coerceIn(0f, 1f)
                    DesktopMyPlayerDspPipeline.crossfadeBassCutFactor =
                        (sin(progress * PI).toFloat() * 0.65f).coerceIn(0f, 0.75f)
                    player.volume = inGain.coerceIn(0.04f, 1.0f)
                }
            }

            if (!abortRequested) {
                inProc?.finish()
                player.volume = 1.0f
                if (speedShifted || autoMixSpeedShifted) {
                    val userSpeed = MyPlayerAudioFxDspBridge.configuredPlaybackSpeed.coerceIn(0.1f, 8.0f)
                    DesktopAudioBackend.setSpeed(userSpeed)
                    player.playbackParameters = PlaybackParameters(userSpeed, player.playbackParameters.pitch)
                    autoMixSpeedShifted = false
                }
                DesktopAudioBackend.finishCrossfadeHandoff()
                _automixTelemetry.value = _automixTelemetry.value.copy(
                    phase = AutoMixPhase.MIX_COMPLETED,
                    blendProgress = 1f,
                )
                telemetryClearJob = scope.launch(Dispatchers.Main) {
                    delay(3_200L)
                    if (_automixTelemetry.value.phase == AutoMixPhase.MIX_COMPLETED) {
                        _automixTelemetry.value = AutoMixTelemetry()
                    }
                }
            }
        } finally {
            DesktopMyPlayerDspPipeline.crossfadeBassCutFactor = 0f
            if (abortRequested) {
                DesktopAudioBackend.abortActiveCrossfade()
            }
            if (speedShifted || autoMixSpeedShifted) {
                val userSpeed = MyPlayerAudioFxDspBridge.configuredPlaybackSpeed.coerceIn(0.1f, 8.0f)
                DesktopAudioBackend.setSpeed(userSpeed)
                player.playbackParameters = PlaybackParameters(userSpeed, player.playbackParameters.pitch)
                autoMixSpeedShifted = false
            }
            player.volume = 1.0f
            isCrossfading = false
        }
    }

    fun abortActiveCrossfade(scope: CoroutineScope? = null) {
        abortRequested = true
        isCrossfading = false
        preparePlanJob?.cancel()
        preparePlanJob = null
        preparedTransition = null
        preparingKey = null
        telemetryClearJob?.cancel()
        telemetryClearJob = null
        DesktopAudioBackend.abortActiveCrossfade()
        if (autoMixSpeedShifted) {
            val userSpeed = MyPlayerAudioFxDspBridge.configuredPlaybackSpeed.coerceIn(0.1f, 8.0f)
            DesktopAudioBackend.setSpeed(userSpeed)
            autoMixSpeedShifted = false
        }
        _automixTelemetry.value = AutoMixTelemetry()
    }

    /**
     * DOWNLOAD SYNCED LYRICS (.lrc companion file from LRCLIB next to downloaded audio)
     */
    suspend fun downloadLrcCompanionFile(
        trackTitle: String,
        artistName: String,
        durationSeconds: Long,
        targetAudioFile: File
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val t = URLEncoder.encode(trackTitle, "UTF-8")
            val a = URLEncoder.encode(artistName, "UTF-8")
            val url = "https://lrclib.net/api/get?track_name=$t&artist_name=$a&duration=$durationSeconds"
            val req = Request.Builder().url(url).header("User-Agent", "MyPlayer/7.5").build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val json = JSONObject(resp.body?.string() ?: return@withContext null)
                val syncedLyrics = json.optString("syncedLyrics").takeIf { it.isNotBlank() }
                    ?: json.optString("plainLyrics").takeIf { it.isNotBlank() }
                    ?: return@withContext null

                val lrcFile = File(targetAudioFile.parentFile, "${targetAudioFile.nameWithoutExtension}.lrc")
                lrcFile.writeText(syncedLyrics)
                lrcFile
            }
        }.getOrNull()
    }

    /**
     * BACKGROUND PLAYBACK (Desktop no-op parity helpers)
     */
    fun isBatteryUnrestricted(): Boolean = true
    fun buildBatteryExemptionIntent(): Intent = Intent()

    fun release() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        abortActiveCrossfade(monitorScope)
    }
}
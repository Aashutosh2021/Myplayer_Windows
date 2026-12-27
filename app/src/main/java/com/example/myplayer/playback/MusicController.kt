package com.example.myplayer.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.myplayer.data.local.dao.DownloadedSongDao
import com.example.myplayer.playback.PlaybackCompletionGuard
import com.example.myplayer.data.local.entity.DownloadedSongEntity
import com.example.myplayer.data.local.entity.SongEntity
import com.example.myplayer.data.local.datastore.SettingsDataStore
import com.example.myplayer.data.online.model.OnlineSong
import com.example.myplayer.data.repository.MusicRepository
import com.example.myplayer.data.repository.PlayableSong
import com.example.myplayer.di.AppContainer
import com.example.myplayer.myplayerfx.AudioFxService
import com.example.myplayer.playback.automix.AutoMixTelemetry
import kotlinx.coroutines.flow.firstOrNull
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

interface SyncPlaybackInterceptor {
    fun onPlayRequested(song: SongEntity, startIndex: Int): Boolean
    fun onPauseRequested(): Boolean = false
    fun onResumeRequested(): Boolean = false
    fun onSeekRequested(positionMs: Long): Boolean = false
    fun onTrackSkipRequested(isNext: Boolean): Boolean = false
    fun onPlayerIsPlayingChanged(isPlaying: Boolean, positionMs: Long) {}
}

@Singleton
class MusicController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val settingsDataStore: SettingsDataStore,
    private val playbackCompletionGuard: PlaybackCompletionGuard,
    private val sleepTimerManager: SleepTimerManager,
    private val playbackErrorHandler: PlaybackErrorHandler,
    private val playbackStateManager: PlaybackStateManager,
    private val playbackRouter: PlaybackRouter,
    private val playbackEventBus: PlaybackEventBus,
    private val downloadedSongDao: DownloadedSongDao,
    private val playedSongHistoryDao: com.example.myplayer.data.local.dao.PlayedSongHistoryDao,
    private val playbackSourceResolver: PlaybackSourceResolver,
    private val mediaItemFactory: MediaItemFactory,
    private val audioFeatureManagers: AudioFeatureManagers? = null,
    private val windowsAudioMonitor: WindowsAudioMonitor? = null,
) : PlaybackRouterDelegate {
    private val resolvedAudioFeatureManagers: AudioFeatureManagers?
        get() = audioFeatureManagers ?: (AppContainer.resolveDependency(AudioFeatureManagers::class.java) as? AudioFeatureManagers)

    private val resolvedWindowsAudioMonitor: WindowsAudioMonitor?
        get() = windowsAudioMonitor ?: AppContainer.get(WindowsAudioMonitor::class.java)

    private val resolvedAudioFxService: AudioFxService?
        get() = AppContainer.get(AudioFxService::class.java)

    val automixTelemetry: StateFlow<AutoMixTelemetry> =
        audioFeatureManagers?.automixTelemetry ?: AudioFeatureManagers.sharedTelemetry.asStateFlow()

    fun setPlaylistMixContext(playlistId: Long?, mixItEnabled: Boolean) {
        resolvedAudioFeatureManagers?.setPlaylistMixContext(playlistId, mixItEnabled)
    }

    @Volatile private var pendingNextQueueTrack: Pair<String, Int>? = null
    // IMPORTANT: MediaController.verifyApplicationThread() enforces that ALL MediaController
    // API calls (currentPosition, duration, seekTo, play, pause, setMediaItem, etc.) must
    // be made from the application (Main) thread. This scope must stay on Dispatchers.Main.
    // Heavy background work (DB, network) inside coroutines uses withContext(Dispatchers.IO).
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    // Keep a local copy of the queue so we can map MediaItem → SongEntity
    private val _songQueue = java.util.Collections.synchronizedList(mutableListOf<SongEntity>())
    // Tracks manually queued ("Play Next" / "Add to Queue") song keys so they play right after
    // the active track in FIFO order and override Shuffle mode (matching Spotify / YouTube Music).
    private val priorityQueuedKeys = LinkedHashSet<String>()
    private val _playbackQueue = MutableStateFlow<List<SongEntity>>(emptyList())
    val playbackQueue: StateFlow<List<SongEntity>> = _playbackQueue.asStateFlow()

    private val _playbackSourceContext = MutableStateFlow(PlaybackSourceContext.RECOMMENDED)
    val playbackSourceContext: StateFlow<PlaybackSourceContext> = _playbackSourceContext.asStateFlow()

    private val _contextTitle = MutableStateFlow("Recommended")
    val contextTitle: StateFlow<String> = _contextTitle.asStateFlow()

    fun setPlaybackSourceContext(context: PlaybackSourceContext, title: String = "") {
        _playbackSourceContext.value = context
        _contextTitle.value = if (title.isNotBlank()) title else when (context) {
            PlaybackSourceContext.RECOMMENDED -> "Recommended"
            PlaybackSourceContext.DOWNLOADS -> "Downloaded songs"
            PlaybackSourceContext.PLAYLIST -> "Playlist songs"
            PlaybackSourceContext.QUEUE -> "Queue"
        }
    }

    @Volatile var syncPlaybackInterceptor: SyncPlaybackInterceptor? = null

    // Playback history stack (Phase R9/R10)
    private val playbackHistory = java.util.Stack<Int>()
    private var isNavigatingHistory = false
    private var lastIndex = C.INDEX_UNSET
    @Volatile private var currentQueueIndex: Int = 0
    @Volatile private var lastSkipToNextEventMs: Long = 0L
    @Volatile private var lastSkipToNextMediaId: String? = null

    // Online playback recovery & bounded retry state
    private val onlineRetryCount = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private var activeRecoveryJob: Job? = null
    private var currentRecoveryToken: Long = 0L
    private var isCurrentTrackAutoplayRecommendation: Boolean = false

    val currentSong: StateFlow<SongEntity?> = playbackStateManager.currentSong
    val currentOnlineSong: StateFlow<OnlineSong?> = playbackStateManager.currentOnlineSong
    val isPlaying: StateFlow<Boolean> = playbackStateManager.isPlaying
    val playbackError: StateFlow<String?> = playbackErrorHandler.playbackError
    val currentPosition: StateFlow<Long> = playbackStateManager.currentPosition
    val currentDuration: StateFlow<Long> = playbackStateManager.currentDuration
    val isShuffleOn: StateFlow<Boolean> = playbackStateManager.isShuffleOn
    val repeatMode: StateFlow<Int> = playbackStateManager.repeatMode
    val sleepTimerRemainingSeconds: StateFlow<Long> = sleepTimerManager.sleepTimerRemainingSeconds
    val sleepTimerPauseWhenSongEnd: StateFlow<Boolean> = sleepTimerManager.pauseWhenSongEnd
    val bluetoothCodecTelemetry: StateFlow<BluetoothCodecTelemetry> =
        resolvedWindowsAudioMonitor?.telemetry ?: MutableStateFlow(BluetoothCodecTelemetry())
    val currentAudioQuality: StateFlow<AudioQualityInfo> = playbackRouter.currentAudioQuality

    private val zeroVolumeObserver = ZeroVolumePlaybackObserver(
        isPlayingProvider = { playbackStateManager.isPlaying.value },
        isCastingProvider = { false },
        playerVolumeProvider = { DesktopAudioBackend.currentVolume() },
        onAutoPause = { pause() },
        onAutoResume = { play() },
        onEnsureMinPlayerVolume = { minVol -> setPlayerVolume(minVol) }
    )

    private var positionJob: Job? = null

    private val playbackPrefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getPersistedRepeatMode(): Int =
        playbackPrefs.getInt(KEY_REPEAT_MODE, Player.REPEAT_MODE_OFF)

    private fun saveRepeatMode(mode: Int) {
        playbackPrefs.edit().putInt(KEY_REPEAT_MODE, mode).apply()
    }

    private fun getPersistedShuffleMode(): Boolean =
        playbackPrefs.getBoolean(KEY_SHUFFLE_MODE, false)

    private fun saveShuffleMode(enabled: Boolean) {
        playbackPrefs.edit().putBoolean(KEY_SHUFFLE_MODE, enabled).apply()
    }

    init {
        // Restore persisted repeat and shuffle states immediately for UI/state flows
        val savedRepeat = getPersistedRepeatMode()
        val savedShuffle = getPersistedShuffleMode()
        playbackStateManager.updateRepeatMode(savedRepeat)
        playbackStateManager.updateShuffle(savedShuffle)

        initializeMediaController()
        resolvedAudioFeatureManagers?.nextQueueMediaItemProvider = { resolveNextQueuedMediaItem() }

        scope.launch {
            playbackEventBus.events.collect { event ->
                if (event is PlaybackEvent.PlayRequestReady) {
                    cancelActiveRecovery("Received PlayRequestReady")
                    Log.d("MusicController", "Received PlayRequestReady event: playing ${event.requests.size} items")
                    val targetReq = event.requests.getOrNull(event.startIndex)
                    if (targetReq != null) {
                        isCurrentTrackAutoplayRecommendation = (targetReq.playbackSource == PlaybackSourceType.RECOMMENDATION)
                        val artUrl = targetReq.albumArt?.ifBlank { "https://img.youtube.com/vi/${targetReq.songId}/hqdefault.jpg" }
                            ?: "https://img.youtube.com/vi/${targetReq.songId}/hqdefault.jpg"
                        val newEntity = SongEntity(
                            id = targetReq.songId,
                            title = targetReq.title,
                            artist = targetReq.artist,
                            album = if (targetReq.playbackSource == PlaybackSourceType.RECOMMENDATION) "Recommended" else "Online",
                            duration = 0L,
                            path = targetReq.streamUrl ?: targetReq.localUri ?: "online://${targetReq.songId}",
                            albumArt = artUrl,
                            dateAdded = System.currentTimeMillis(),
                            videoId = targetReq.songId
                        )
                        val playIndex = if (_songQueue.isNotEmpty() &&
                            (_songQueue.last().id == newEntity.id || _songQueue.last().videoId == newEntity.videoId)
                        ) {
                            _songQueue[_songQueue.lastIndex] = newEntity
                            _songQueue.lastIndex
                        } else {
                            _songQueue.add(newEntity)
                            _songQueue.lastIndex
                        }
                        _playbackQueue.value = _songQueue.toList()
                        playOnlineQueueIndex(playIndex)
                    }
                } else if (event is PlaybackEvent.SkipToNextRequested) {
                    val activeMediaId = mediaController?.currentMediaItem?.mediaId
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    val isDuplicateForSameTrack = !activeMediaId.isNullOrBlank() &&
                        activeMediaId == lastSkipToNextMediaId &&
                        (nowMs - lastSkipToNextEventMs) < 2_500L
                    if (isDuplicateForSameTrack) {
                        Log.d("MusicController", "Ignoring duplicate SkipToNextRequested for $activeMediaId")
                    } else {
                        lastSkipToNextMediaId = activeMediaId
                        lastSkipToNextEventMs = nowMs
                        if (!activeMediaId.isNullOrBlank()) {
                            playbackCompletionGuard.isAlreadyHandled(activeMediaId)
                        }
                        val isAutoTransition = (resolvedAudioFeatureManagers?.isCrossfading == true) ||
                            DesktopAudioBackend.isAutoCrossfadePending
                        skipToNext(fromAutoCrossfade = isAutoTransition)
                    }
                } else if (event is PlaybackEvent.SkipToPreviousRequested) {
                    skipToPrevious()
                }
            }
        }

        // Phase 1 Smart Playback Essentials: Zero-Volume Auto-Pause/Resume, BT Resume & Scheduled Sleep Timer
        zeroVolumeObserver.start(scope)
        resolvedWindowsAudioMonitor?.onBluetoothConnectedForResume = {
            if (!playbackStateManager.isPlaying.value &&
                (_songQueue.isNotEmpty() || currentSong.value != null || currentOnlineSong.value != null)
            ) {
                scope.launch(Dispatchers.Main.immediate) {
                    play()
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            settingsDataStore.zeroVolumeAutoPause.collect { enabled ->
                zeroVolumeObserver.enabled = enabled
            }
        }
        scope.launch(Dispatchers.IO) {
            settingsDataStore.resumeOnBluetoothConnect.collect { enabled ->
                resolvedWindowsAudioMonitor?.resumeOnConnectEnabled = enabled
            }
        }
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                val schedEnabled = settingsDataStore.sleepTimerScheduleEnabled.firstOrNull() ?: false
                if (schedEnabled && playbackStateManager.isPlaying.value) {
                    val mode = settingsDataStore.sleepTimerScheduleMode.firstOrNull() ?: "daily"
                    val timeHHmm = settingsDataStore.sleepTimerScheduleTime.firstOrNull() ?: "23:00"
                    val mins = settingsDataStore.sleepTimerScheduleMinutes.firstOrNull() ?: 30
                    val fade = settingsDataStore.sleepTimerFadeSeconds.firstOrNull() ?: 45
                    val stopAfter = settingsDataStore.sleepTimerStopAfterSong.firstOrNull() ?: false
                    sleepTimerManager.tryArmScheduledTimer(
                        scope = scope,
                        scheduleEnabled = schedEnabled,
                        mode = mode,
                        startHHmm = timeHHmm,
                        durationMinutes = mins,
                        fadeOutSeconds = fade,
                        stopAfterCurrentSong = stopAfter,
                        onFadeGainChanged = { gain ->
                            resolvedAudioFxService?.sleepTimerGainMultiplier = gain
                        },
                        onTimerEnd = {
                            pause()
                        }
                    )
                }
                delay(60_000L)
            }
        }
    }

    private fun initializeMediaController() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post {
                initializeMediaController()
            }
            return
        }

        try {
            context.startService(android.content.Intent(context, MusicService::class.java))
        } catch (_: Exception) {}

        val sessionToken = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, sessionToken)
            .setApplicationLooper(Looper.getMainLooper())
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    Log.w("MusicController", "MediaController disconnected from MusicService session. Rebuilding connection...")
                    mediaController = null
                    scope.launch(Dispatchers.Main.immediate) {
                        delay(500)
                        initializeMediaController()
                    }
                }
            })
            .buildAsync()

        mediaControllerFuture = future
        future.addListener({
            try {
                mediaController = future.get()
                setupController()
                Log.d("MusicController", "MediaController successfully connected to MusicService on thread ${Thread.currentThread().name}")
            } catch (e: Exception) {
                Log.e("MusicController", "Failed to connect MediaController", e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun setupController() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { setupController() }
            return
        }
        val controller = mediaController ?: return
        val savedRepeat = getPersistedRepeatMode()
        val savedShuffle = getPersistedShuffleMode()
        val effectiveSavedRepeat = if (controller.mediaItemCount <= 1 && savedRepeat == Player.REPEAT_MODE_ALL) {
            Player.REPEAT_MODE_OFF
        } else {
            savedRepeat
        }
        controller.repeatMode = effectiveSavedRepeat
        controller.shuffleModeEnabled = savedShuffle
        playbackStateManager.updateRepeatMode(savedRepeat)
        playbackStateManager.updateShuffle(savedShuffle)
        updateCurrentSong()

        controller.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                super.onMediaItemTransition(mediaItem, reason)
                val controller = mediaController
                if (controller != null) {
                    val mediaId = mediaItem?.mediaId
                    val resolvedQueueIdx = _songQueue.indexOfFirst {
                        !mediaId.isNullOrBlank() && (it.id == mediaId || it.videoId == mediaId)
                    }.takeIf { it != -1 } ?: currentQueueIndex

                    Log.d("MusicController", "[TRANSITION] reason=$reason queueIdx=$resolvedQueueIdx mediaId=$mediaId")

                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                        playbackStateManager.isShuffleOn.value &&
                        lastIndex != C.INDEX_UNSET &&
                        controller.mediaItemCount == _songQueue.size
                    ) {
                        val priorityIdx = synchronized(_songQueue) {
                            val nextPriority = resolvePriorityNextIndexLocked(lastIndex)
                            if (nextPriority != null && nextPriority != resolvedQueueIdx) {
                                consumePriorityAtLocked(nextPriority)
                                nextPriority
                            } else {
                                null
                            }
                        }
                        if (priorityIdx != null && priorityIdx in 0 until controller.mediaItemCount) {
                            Log.d("MusicController", "[TRANSITION] Redirecting shuffled auto-advance to priority queued index $priorityIdx")
                            playbackHistory.push(lastIndex)
                            currentQueueIndex = priorityIdx
                            lastIndex = priorityIdx
                            pendingNextQueueTrack = null
                            controller.seekTo(priorityIdx, C.TIME_UNSET)
                            return
                        }
                    }

                    if (!mediaId.isNullOrBlank()) {
                        synchronized(_songQueue) {
                            priorityQueuedKeys.remove(mediaId)
                            _songQueue.getOrNull(resolvedQueueIdx)?.let { priorityQueuedKeys.remove(queueKey(it)) }
                        }
                    }

                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                        // Only allow single-item repeat when user explicitly selected REPEAT_MODE_ONE
                        if (playbackStateManager.repeatMode.value != Player.REPEAT_MODE_ONE) {
                            Log.d("MusicController", "Single track repeat intercepted - advancing queue")
                            handlePlaybackEnded()
                            return
                        }
                    }

                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                        playbackHistory.clear()
                        lastIndex = resolvedQueueIdx
                        isNavigatingHistory = false
                    } else {
                        if (lastIndex != C.INDEX_UNSET && lastIndex != resolvedQueueIdx) {
                            if (!isNavigatingHistory) {
                                playbackHistory.push(lastIndex)
                            }
                        }
                        lastIndex = resolvedQueueIdx
                        isNavigatingHistory = false
                    }

                    currentQueueIndex = resolvedQueueIdx
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                        if (sleepTimerManager.notifySongTransitionOrEnded(scope)) {
                            updateCurrentSong()
                            return
                        }
                        if (resolvedAudioFeatureManagers?.isCrossfading != true &&
                            !DesktopAudioBackend.isCrossfading &&
                            !sleepTimerManager.isFading
                        ) {
                            DesktopAudioBackend.setCrossfadeEnvelope(1.0f)
                        }
                    }
                    playbackRouter.onTrackTransition(scope, this@MusicController, resolvedQueueIdx)
                }

                updateCurrentSong()
                DesktopAudioBackend.setCurrentTrackIsOnline(
                    mediaItem?.let { isOnlineTrack(it.mediaId, it.localConfiguration?.uri?.toString()) } == true
                )
                playbackStateManager.updatePosition(0L)
                playbackStateManager.updateDuration(0L)
                playbackCompletionGuard.reset()

                mediaItem?.let { item ->
                    val vId = extractVideoId(item.mediaId, item.localConfiguration?.uri?.toString())
                    if (vId != null) {
                        onlineRetryCount.remove(vId)
                    }
                    val isOnline = isOnlineTrack(item.mediaId, item.localConfiguration?.uri?.toString())
                    val songId = item.mediaId
                    val queueEntity = _songQueue.firstOrNull { it.id == songId || it.videoId == songId }
                    val title = item.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                        ?: queueEntity?.title
                        ?: ""
                    val artist = item.mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
                        ?: queueEntity?.artist
                        ?: ""
                    val art = item.mediaMetadata.artworkUri?.toString()
                        ?: queueEntity?.albumArt
                        ?: if (isOnline && !songId.isNullOrBlank()) "https://img.youtube.com/vi/$songId/hqdefault.jpg" else null
                    val dur = queueEntity?.duration?.takeIf { it > 0L }
                        ?: mediaController?.duration?.coerceAtLeast(0L)
                        ?: 0L

                    playbackEventBus.emit(
                        PlaybackEvent.SongStarted(
                            songId = songId,
                            title = title,
                            artist = artist,
                            isOnline = isOnline
                        )
                    )

                    if (!songId.isNullOrBlank() && title.isNotBlank()) {
                        scope.launch(Dispatchers.IO) {
                            try {
                                playedSongHistoryDao.insertOrUpdate(
                                    com.example.myplayer.data.local.entity.PlayedSongHistoryEntity(
                                        id = songId,
                                        title = title,
                                        artist = artist,
                                        thumbnailUrl = art,
                                        durationMs = dur,
                                        isOnline = isOnline,
                                        playedAt = System.currentTimeMillis()
                                    )
                                )
                            } catch (e: Exception) {
                                Log.e("MusicController", "Failed to record played history for $songId: ${e.message}")
                            }
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                super.onIsPlayingChanged(isPlaying)
                playbackStateManager.updatePlayingState(isPlaying)
                if (isPlaying) {
                    startPositionUpdater()
                    val mediaId = mediaController?.currentMediaItem?.mediaId
                    if (mediaId != null) {
                        onlineRetryCount.remove(mediaId)
                        extractVideoId(mediaId, mediaController?.currentMediaItem?.localConfiguration?.uri?.toString())?.let {
                            onlineRetryCount.remove(it)
                        }
                    }
                } else {
                    stopPositionUpdater()
                }
                val pos = mediaController?.currentPosition ?: 0L
                syncPlaybackInterceptor?.onPlayerIsPlayingChanged(isPlaying, pos)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    playbackStateManager.updateDuration(mediaController?.duration ?: 0L)
                } else if (playbackState == Player.STATE_ENDED) {
                    if (activeRecoveryJob?.isActive == true) {
                        Log.d("MusicController", "Ignoring STATE_ENDED while online recovery is active")
                        return
                    }
                    val mediaId = mediaController?.currentMediaItem?.mediaId
                    if (!playbackCompletionGuard.isAlreadyHandled(mediaId)) {
                        handlePlaybackEnded()
                    } else {
                        Log.d("MusicController", "PlaybackCompletionGuard rejected duplicate completion for $mediaId")
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val controller = mediaController ?: return
                val currentItem = controller.currentMediaItem
                val mediaId = currentItem?.mediaId ?: ""
                val uriStr = currentItem?.localConfiguration?.uri?.toString()
                val isOnline = isOnlineTrack(mediaId, uriStr)
                val videoId = if (isOnline) extractVideoId(mediaId, uriStr) else null
                val isRetryable = isOnline && !videoId.isNullOrBlank() && isRetryableOnlineError(error)

                if (isOnline && videoId != null) {
                    Log.w("MusicController", "[ONLINE_PLAYBACK_ERROR] videoId=$videoId errorCode=${error.errorCode} errorCodeName=${error.errorCodeName}")
                } else {
                    Log.w("MusicController", "Player error for $mediaId: ${error.errorCodeName} (isOnline=$isOnline)")
                }

                if (!isRetryable || videoId.isNullOrBlank()) {
                    handleOnlineFailureExhausted(mediaId, videoId ?: "", error)
                    return
                }

                val retryAttempt = (onlineRetryCount[videoId] ?: 0) + 1
                onlineRetryCount[videoId] = retryAttempt

                if (retryAttempt > MAX_ONLINE_RETRIES) {
                    Log.e("MusicController", "[ONLINE_RECOVERY_EXHAUSTED] videoId=$videoId exceeded $MAX_ONLINE_RETRIES attempts")
                    onlineRetryCount.remove(videoId)
                    handleOnlineFailureExhausted(mediaId, videoId, error)
                    return
                }

                playbackStateManager.updateMachineState(PlaybackMachineState.RECOVERING)
                val token = ++currentRecoveryToken
                activeRecoveryJob?.cancel()
                activeRecoveryJob = scope.launch {
                    val delayMs = RETRY_DELAYS_MS.getOrElse(retryAttempt - 1) { 1500L }
                    if (delayMs > 0L) {
                        delay(delayMs)
                    }
                    if (token != currentRecoveryToken || !isActive) {
                        Log.d("MusicController", "Recovery cancelled before attempt $retryAttempt for $videoId")
                        return@launch
                    }

                    val isStreamExpired = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    Log.i("MusicController", "[ONLINE_RECOVERY_RESOLVE] videoId=$videoId attempt=$retryAttempt/$MAX_ONLINE_RETRIES expired=$isStreamExpired")
                    val freshUrl = withContext(Dispatchers.IO) {
                        try {
                            playbackSourceResolver.resolveFreshStreamUrl(videoId)
                        } catch (e: Exception) {
                            Log.e("MusicController", "Exception while resolving stream URL for $videoId", e)
                            null
                        }
                    }

                    if (token != currentRecoveryToken || !isActive) {
                        Log.d("MusicController", "Recovery cancelled after resolution for $videoId")
                        return@launch
                    }

                    if (!freshUrl.isNullOrBlank()) {
                        Log.i("MusicController", "[ONLINE_RECOVERY_SUCCESS] videoId=$videoId on attempt $retryAttempt")
                        withContext(Dispatchers.Main) {
                            if (token != currentRecoveryToken || !isActive) return@withContext
                            val ctrl = mediaController ?: return@withContext
                            val activeMediaId = ctrl.currentMediaItem?.mediaId
                            if (activeMediaId != null && activeMediaId != mediaId && activeMediaId != videoId) {
                                Log.w("MusicController", "Active track changed during recovery from $mediaId to $activeMediaId")
                                return@withContext
                            }

                            val qIndex = _songQueue.indexOfFirst { it.id == mediaId || it.videoId == videoId }
                            val queueEntity = if (qIndex != -1) _songQueue[qIndex] else null
                            if (qIndex != -1 && queueEntity != null) {
                                _songQueue[qIndex] = queueEntity.copy(path = freshUrl)
                                _playbackQueue.value = _songQueue.toList()
                            }
                            val onlineSong = playbackStateManager.currentOnlineSong.value
                            if (onlineSong != null && (onlineSong.videoId == videoId || onlineSong.videoId == mediaId)) {
                                playbackStateManager.updateCurrentOnlineSong(onlineSong.copy(streamUrl = freshUrl))
                            }

                            val currentItemMeta = ctrl.currentMediaItem?.mediaMetadata
                            val title = currentItemMeta?.title?.toString() ?: queueEntity?.title ?: "Online Song"
                            val artist = currentItemMeta?.artist?.toString() ?: queueEntity?.artist ?: ""
                            val artworkUri = currentItemMeta?.artworkUri?.toString()
                                ?: queueEntity?.albumArt
                                ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"

                            val freshMediaItem = mediaItemFactory.createMediaItem(
                                songId = mediaId.ifBlank { videoId },
                                path = freshUrl,
                                title = title,
                                artist = artist,
                                albumArt = artworkUri
                            )

                            val resumePos = ctrl.currentPosition.coerceAtLeast(0L)

                            if (ctrl.mediaItemCount <= 1) {
                                ctrl.setMediaItem(freshMediaItem, resumePos)
                            } else {
                                val idx = ctrl.currentMediaItemIndex
                                if (idx in 0 until ctrl.mediaItemCount) {
                                    ctrl.replaceMediaItem(idx, freshMediaItem)
                                    ctrl.seekTo(idx, resumePos)
                                } else {
                                    ctrl.setMediaItem(freshMediaItem, resumePos)
                                }
                            }
                            ctrl.prepare()
                            ctrl.play()
                            playbackStateManager.updatePlayingState(true)
                            playbackErrorHandler.clearPlaybackError()
                        }
                    } else {
                        Log.e("MusicController", "[ONLINE_RECOVERY_FAILED] videoId=$videoId attempt $retryAttempt returned null")
                        withContext(Dispatchers.Main) {
                            if (token != currentRecoveryToken || !isActive) return@withContext
                            if (retryAttempt < MAX_ONLINE_RETRIES) {
                                onPlayerError(error)
                            } else {
                                onlineRetryCount.remove(videoId)
                                handleOnlineFailureExhausted(mediaId, videoId, error)
                            }
                        }
                    }
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                super.onShuffleModeEnabledChanged(shuffleModeEnabled)
                playbackStateManager.updateShuffle(shuffleModeEnabled)
                saveShuffleMode(shuffleModeEnabled)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                super.onRepeatModeChanged(repeatMode)
                // Do not overwrite user's REPEAT_MODE_ALL when ExoPlayer has a 1-item online queue
                val userMode = playbackStateManager.repeatMode.value
                if (repeatMode == Player.REPEAT_MODE_OFF && userMode == Player.REPEAT_MODE_ALL) {
                    return
                }
                playbackStateManager.updateRepeatMode(repeatMode)
                saveRepeatMode(repeatMode)
            }
        })
    }

    private fun handlePlaybackEnded() {
        if (sleepTimerManager.notifySongTransitionOrEnded(scope)) {
            return
        }
        val controller = mediaController
        val mediaId = controller?.currentMediaItem?.mediaId ?: ""

        // 1. Repeat One: replay the current song immediately
        if (playbackStateManager.repeatMode.value == Player.REPEAT_MODE_ONE) {
            playbackCompletionGuard.reset()
            if (controller != null && controller.mediaItemCount > 0) {
                controller.seekTo(0L)
                controller.play()
            } else if (currentQueueIndex in _songQueue.indices) {
                playOnlineQueueIndex(currentQueueIndex)
            }
            return
        }

        val currentIndex = synchronized(_songQueue) {
            _songQueue.indexOfFirst {
                !mediaId.isBlank() && (it.id == mediaId || it.videoId == mediaId)
            }.takeIf { it != -1 } ?: currentQueueIndex
        }

        // 1b. Manually queued priority track ("Play Next" / "Add to Queue") always plays next,
        // even when Shuffle is ON.
        val priorityNext = synchronized(_songQueue) {
            resolvePriorityNextIndexLocked(currentIndex)?.let { idx ->
                consumePriorityAtLocked(idx)
                idx to _songQueue[idx]
            }
        }
        if (priorityNext != null) {
            val (priorityIdx, prioritySong) = priorityNext
            if (currentIndex in _songQueue.indices) playbackHistory.push(currentIndex)
            Log.d("MusicController", "Advancing to manually queued priority song at index $priorityIdx")
            pendingNextQueueTrack = null
            if (controller != null && !isOnlineEntity(prioritySong) &&
                controller.mediaItemCount == _songQueue.size &&
                priorityIdx in 0 until controller.mediaItemCount
            ) {
                controller.seekTo(priorityIdx, C.TIME_UNSET)
                controller.play()
            } else {
                playOnlineQueueIndex(priorityIdx)
            }
            return
        }

        // 2. Multi-item pure local queue inside ExoPlayer
        if (controller != null && controller.mediaItemCount > 1 && controller.hasNextMediaItem()) {
            controller.seekToNext()
            return
        }

        // 3. Shuffle Mode: pick a random unplayed song from _songQueue
        if (playbackStateManager.isShuffleOn.value && _songQueue.size > 1) {
            val validIndices = _songQueue.indices.filter { it != currentIndex }
            val nextIndex = validIndices.randomOrNull() ?: 0
            if (currentIndex in _songQueue.indices) playbackHistory.push(currentIndex)
            Log.d("MusicController", "Shuffle selected next queue song at index $nextIndex")
            playOnlineQueueIndex(nextIndex)
            return
        }

        // 4. Normal Sequential Next in _songQueue
        if (currentIndex != -1 && currentIndex + 1 < _songQueue.size) {
            playbackHistory.push(currentIndex)
            Log.d("MusicController", "Advancing to next queue song at index ${currentIndex + 1}")
            playOnlineQueueIndex(currentIndex + 1)
            return
        }

        // 5. Repeat All: loop back to index 0
        if (playbackStateManager.repeatMode.value == Player.REPEAT_MODE_ALL && _songQueue.isNotEmpty()) {
            playbackCompletionGuard.reset()
            if (currentIndex in _songQueue.indices) playbackHistory.push(currentIndex)
            Log.d("MusicController", "Queue loop under REPEAT_MODE_ALL, restarting from index 0")
            playOnlineQueueIndex(0)
            return
        }

        // 6. Queue finished & Repeat Off -> request Autoplay Recommendation
        Log.d("MusicController", "Queue ended, emitting SongCompleted for autoplay recommendation")
        playbackEventBus.emit(PlaybackEvent.SongCompleted(mediaId))
    }

    private fun runOnApplicationThread(action: (MediaController) -> Unit) {
        val controller = mediaController ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (controller.isConnected) {
                action(controller)
            }
        } else {
            Handler(Looper.getMainLooper()).post {
                val c = mediaController
                if (c != null && c.isConnected) {
                    action(c)
                }
            }
        }
    }

    private fun startPositionUpdater() {
        positionJob?.cancel()
        positionJob = scope.launch(Dispatchers.Main.immediate) {
            val controller = mediaController
            Log.d("MusicController", "PositionUpdater: started on thread=${Thread.currentThread().name} connected=${controller?.isConnected} state=${controller?.playbackState}")
            while (isActive) {
                val ctrl = mediaController
                if (ctrl != null && ctrl.isConnected) {
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        val pos = ctrl.currentPosition
                        playbackStateManager.updatePosition(pos)
                        val dur = ctrl.duration
                        if (dur > 0L) {
                            playbackStateManager.updateDuration(dur)
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            val c = mediaController
                            if (c != null && c.isConnected) {
                                val pos = c.currentPosition
                                playbackStateManager.updatePosition(pos)
                                val dur = c.duration
                                if (dur > 0L) {
                                    playbackStateManager.updateDuration(dur)
                                }
                            }
                        }
                    }
                }
                delay(500L)
            }
        }
    }

    private fun stopPositionUpdater() {
        positionJob?.cancel()
        positionJob = null
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val controller = mediaController
            if (controller != null && controller.isConnected) {
                playbackStateManager.updatePosition(controller.currentPosition)
            }
        } else {
            scope.launch(Dispatchers.Main.immediate) {
                val controller = mediaController
                if (controller != null && controller.isConnected) {
                    playbackStateManager.updatePosition(controller.currentPosition)
                }
            }
        }
    }

    /**
     * Resolves locally downloaded artwork (`filesDir/artwork/<id>.jpg` or companion `.jpg`)
     * before falling back to remote URLs so offline playback always displays the song poster
     * even when the song's DB/playlist metadata still holds a remote URL.
     */
    private fun resolveOfflineArtworkUri(song: SongEntity): String? {
        val artDir = java.io.File(context.filesDir, "artwork")
        val candidateIds = listOfNotNull(
            song.videoId?.takeIf { it.isNotBlank() },
            song.id.removePrefix("online://").removePrefix("spotify:").takeIf { it.isNotBlank() },
            song.id.takeIf { it.isNotBlank() }
        ).distinct()
        for (cid in candidateIds) {
            val localArtFile = java.io.File(artDir, "$cid.jpg")
            if (localArtFile.exists() && localArtFile.length() > 512L) {
                return Uri.fromFile(localArtFile).toString()
            }
        }
        val audioFile = DesktopAudioBackend.resolveLocalFile(song.path)
        if (audioFile != null) {
            val companionJpg = audioFile.parentFile?.let { java.io.File(it, "${audioFile.nameWithoutExtension}.jpg") }
            if (companionJpg != null && companionJpg.exists() && companionJpg.length() > 512L) {
                return Uri.fromFile(companionJpg).toString()
            }
        }
        return when {
            !song.albumArt.isNullOrBlank() -> song.albumArt
            !song.videoId.isNullOrBlank() -> "https://img.youtube.com/vi/${song.videoId}/hqdefault.jpg"
            else -> null
        }
    }

    private fun updateCurrentSong() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { updateCurrentSong() }
            return
        }
        val controller = mediaController ?: return
        val currentItem = controller.currentMediaItem
        val mediaId = currentItem?.mediaId
        val uriStr = currentItem?.localConfiguration?.uri?.toString()

        val song = if (currentItem != null) {
            _songQueue.firstOrNull {
                (!mediaId.isNullOrBlank() && (it.id == mediaId || it.videoId == mediaId)) ||
                (!uriStr.isNullOrBlank() && it.path == uriStr)
            } ?: if (controller.mediaItemCount == _songQueue.size && controller.currentMediaItemIndex in _songQueue.indices) {
                val candidate = _songQueue[controller.currentMediaItemIndex]
                if (mediaId.isNullOrBlank() || candidate.id == mediaId || candidate.videoId == mediaId) {
                    candidate
                } else null
            } else null
        } else null

        if (song != null) {
            val resolvedArt = resolveOfflineArtworkUri(song)
            val songWithArt = if (song.albumArt != resolvedArt && !resolvedArt.isNullOrBlank()) {
                song.copy(albumArt = resolvedArt)
            } else {
                song
            }
            playbackStateManager.updateCurrentSong(songWithArt)
        } else if (currentItem != null) {
            val metadata = currentItem.mediaMetadata
            val ytId = mediaId?.takeIf { it.isNotBlank() }
            val localArtFile = ytId?.let { java.io.File(java.io.File(context.filesDir, "artwork"), "$it.jpg") }
            val resolvedArt = when {
                localArtFile != null && localArtFile.exists() && localArtFile.length() > 512L ->
                    Uri.fromFile(localArtFile).toString()
                metadata.artworkUri != null ->
                    metadata.artworkUri.toString()
                mediaId != null ->
                    "https://img.youtube.com/vi/$mediaId/hqdefault.jpg"
                else -> null
            }
            val fallbackSong = SongEntity(
                id = mediaId ?: java.util.UUID.randomUUID().toString(),
                title = metadata.title?.toString() ?: "Unknown Track",
                artist = metadata.artist?.toString() ?: "Unknown Artist",
                album = metadata.albumTitle?.toString() ?: "Music",
                duration = controller.duration.coerceAtLeast(0L),
                path = uriStr ?: "",
                albumArt = resolvedArt,
                dateAdded = System.currentTimeMillis(),
                videoId = mediaId
            )
            playbackStateManager.updateCurrentSong(fallbackSong)
        }

        if (currentItem != null) {
            val isLocal = isLocalFilePath(uriStr) || (song != null && isLocalFilePath(song.path))
            val isOnline = !isLocal && (uriStr?.startsWith("http") == true || uriStr?.startsWith("online://") == true || (mediaId != null && mediaId.length == 11))
            if (isOnline && !mediaId.isNullOrBlank()) {
                val metadata = currentItem.mediaMetadata
                val art = song?.albumArt ?: metadata.artworkUri?.toString() ?: "https://img.youtube.com/vi/$mediaId/hqdefault.jpg"
                val onlineSong = OnlineSong(
                    videoId = mediaId,
                    title = song?.title ?: metadata.title?.toString() ?: "Unknown Track",
                    artist = song?.artist ?: metadata.artist?.toString() ?: "Unknown Artist",
                    thumbnailUrl = art,
                    durationMs = controller.duration.coerceAtLeast(0L),
                    durationText = "",
                    streamUrl = uriStr ?: "online://$mediaId"
                )
                playbackStateManager.updateCurrentOnlineSong(onlineSong)
            } else if (isLocal) {
                playbackStateManager.updateCurrentOnlineSong(null)
            }
        }
    }

    // ── Online Playback Recovery Helpers ──────────────────────────────────────

    private fun isLocalFilePath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        if (path.startsWith("http://", ignoreCase = true) ||
            path.startsWith("https://", ignoreCase = true) ||
            path.startsWith("online://", ignoreCase = true)
        ) {
            return false
        }
        if (path.startsWith("/") ||
            path.startsWith("content://", ignoreCase = true) ||
            path.startsWith("file:", ignoreCase = true) ||
            path.matches(Regex("^[a-zA-Z]:[\\\\/].*"))
        ) {
            return DesktopAudioBackend.resolveLocalFile(path) != null || java.io.File(path).exists()
        }
        return DesktopAudioBackend.resolveLocalFile(path) != null
    }

    private fun isOnlineTrack(mediaId: String?, uriStr: String?): Boolean {
        if (mediaId.isNullOrBlank() && uriStr.isNullOrBlank()) return false
        if (isLocalFilePath(uriStr)) return false
        if (uriStr?.startsWith("http://", ignoreCase = true) == true ||
            uriStr?.startsWith("https://", ignoreCase = true) == true ||
            uriStr?.startsWith("online://", ignoreCase = true) == true) {
            return true
        }
        val queueItem = _songQueue.firstOrNull { it.id == mediaId || it.videoId == mediaId }
        if (queueItem != null) {
            val path = queueItem.path
            if (isLocalFilePath(path)) return false
            if (path.startsWith("http") || path.startsWith("online://")) return true
            if (!queueItem.videoId.isNullOrBlank()) return true
        }
        val onlineSong = playbackStateManager.currentOnlineSong.value
        if (onlineSong != null && (onlineSong.videoId == mediaId || onlineSong.streamUrl == uriStr)) {
            return true
        }
        if (mediaId != null && mediaId.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) {
            return true
        }
        return false
    }

    private fun extractVideoId(mediaId: String?, uriStr: String?): String? {
        val queueItem = _songQueue.firstOrNull { it.id == mediaId || it.videoId == mediaId }
        queueItem?.videoId?.let { if (it.isNotBlank()) return it }
        val onlineSong = playbackStateManager.currentOnlineSong.value
        if (onlineSong != null && onlineSong.videoId.isNotBlank()) {
            if (onlineSong.videoId == mediaId || onlineSong.streamUrl == uriStr) {
                return onlineSong.videoId
            }
        }
        if (mediaId != null) {
            if (mediaId.startsWith("online://")) return mediaId.removePrefix("online://")
            if (mediaId.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) return mediaId
        }
        if (uriStr != null && uriStr.startsWith("online://")) {
            return uriStr.removePrefix("online://")
        }
        playbackSourceResolver.lookupMappedYouTubeId(mediaId)?.let { return it }
        playbackSourceResolver.lookupMappedYouTubeId(queueItem?.id)?.let { return it }
        return queueItem?.id?.takeIf { it.matches(Regex("^[a-zA-Z0-9_-]{11}$")) }
    }

    private fun isRetryableOnlineError(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> true
            else -> {
                val cause = error.cause
                cause is java.io.IOException ||
                cause is java.net.SocketTimeoutException ||
                cause is java.net.UnknownHostException ||
                cause is androidx.media3.datasource.HttpDataSource.HttpDataSourceException
            }
        }
    }

    private fun handleOnlineFailureExhausted(mediaId: String, videoId: String, error: PlaybackException) {
        val isAutoplayTrack = isCurrentTrackAutoplayRecommendation ||
            _songQueue.firstOrNull { it.id == mediaId || it.videoId == videoId }?.album == "Recommended"

        if (isAutoplayTrack) {
            Log.w("MusicController", "[AUTOPLAY_SKIP_FAILED_TRACK] videoId=$videoId, advancing to next recommendation")
            playbackEventBus.emit(PlaybackEvent.SongError(mediaId.ifBlank { videoId }, "Exhausted retries"))
            playbackEventBus.emit(PlaybackEvent.AutoplayRequested)
        } else {
            val ctrl = mediaController
            val currentMediaId = mediaId.ifBlank { videoId }
            val currentIndex = _songQueue.indexOfFirst {
                it.id == currentMediaId || it.videoId == currentMediaId
            }
            val hasNextInQueue = (ctrl?.hasNextMediaItem() == true) || (currentIndex != -1 && currentIndex + 1 < _songQueue.size)
            playbackEventBus.emit(PlaybackEvent.SongError(currentMediaId, error.message ?: "Playback failed"))
            playbackErrorHandler.handleError(error, hasNextInQueue, isOnline = true, videoId = videoId)
            if (hasNextInQueue) {
                skipToNext()
            } else {
                playbackStateManager.updatePlayingState(false)
                playbackStateManager.updateMachineState(PlaybackMachineState.FAILED)
            }
        }
    }

    private fun cancelActiveRecovery(reason: String) {
        if (activeRecoveryJob != null) {
            Log.d("MusicController", "Cancelling active recovery: $reason")
            activeRecoveryJob?.cancel()
            activeRecoveryJob = null
        }
        currentRecoveryToken++
        onlineRetryCount.clear()
    }

    // ── Local Playback ────────────────────────────────────────────────────────

    fun playSongs(songs: List<SongEntity>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        pendingNextQueueTrack = null
        resolvedAudioFeatureManagers?.abortActiveCrossfade(scope)
        cancelActiveRecovery("playSongs")
        isCurrentTrackAutoplayRecommendation = false
        val clampedIndex = startIndex.coerceIn(0, songs.size - 1)
        val selectedSong = songs[clampedIndex]

        if (syncPlaybackInterceptor?.onPlayRequested(selectedSong, clampedIndex) == true) {
            Log.d("MusicController", "[SYNC PLAY INTERCEPT] Intercepted playback request for: ${selectedSong.title}")
            val resolvedArt = selectedSong.albumArt ?: selectedSong.videoId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
            val songWithArt = if (selectedSong.albumArt.isNullOrBlank() && !resolvedArt.isNullOrBlank()) {
                selectedSong.copy(albumArt = resolvedArt)
            } else {
                selectedSong
            }
            val updatedSongs = songs.toMutableList()
            updatedSongs[clampedIndex] = songWithArt
            _songQueue.clear()
            priorityQueuedKeys.clear()
            _songQueue.addAll(updatedSongs)
            _playbackQueue.value = _songQueue.toList()
            playbackStateManager.updateCurrentSong(songWithArt)
            return
        }

        Log.d("MusicController", "[QUEUE_CREATED] size=${songs.size} startIndex=$clampedIndex firstId=${songs.firstOrNull()?.id}")
        _songQueue.clear()
        priorityQueuedKeys.clear()
        _songQueue.addAll(songs)
        _playbackQueue.value = _songQueue.toList()
        playbackStateManager.updateCurrentOnlineSong(null)

        val requests = songs.map { song ->
            val isLocal = isLocalFilePath(song.path)
            PlayRequest(
                songId = song.videoId?.takeIf { it.isNotBlank() } ?: song.id,
                title = song.title,
                artist = song.artist,
                playbackSource = if (isLocal) PlaybackSourceType.LOCAL else PlaybackSourceType.ONLINE,
                localUri = song.path,
                albumArt = song.albumArt
            )
        }

        playbackRouter.play(scope, this, requests, clampedIndex)
    }

    /**
     * Unified play dispatcher: plays any PlayableSong regardless of source.
     */
    fun playSong(song: PlayableSong) {
        when (song) {
            is PlayableSong.Local -> {
                setPlaybackSourceContext(PlaybackSourceContext.RECOMMENDED, "Recommended")
                playSongs(listOf(song.entity), 0)
            }
            is PlayableSong.Downloaded -> {
                setPlaybackSourceContext(PlaybackSourceContext.DOWNLOADS, "Downloaded songs")
                playDownloadedSong(song.entity)
            }
            is PlayableSong.Online -> {
                setPlaybackSourceContext(PlaybackSourceContext.RECOMMENDED, "Recommended")
                val onlineSong = OnlineSong(
                    videoId = song.id,
                    title = song.title,
                    artist = song.artist,
                    thumbnailUrl = song.thumbnailUrl ?: "",
                    durationMs = song.durationMs
                )
                playOnlineSong(onlineSong)
            }
        }
    }

    /**
     * Queue an entire playlist and start playback from [startIndex].
     * Supports Local, Downloaded, and Online songs. Converts all to SongEntity for ExoPlayer queue.
     */
    fun playPlaylist(songs: List<PlayableSong>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        setPlaybackSourceContext(PlaybackSourceContext.PLAYLIST, "Playlist songs")
        val entities = songs.map { playable ->
            when (playable) {
                is PlayableSong.Local -> playable.entity
                is PlayableSong.Downloaded -> SongEntity(
                    id = playable.entity.id,
                    title = playable.entity.title,
                    artist = playable.entity.artist,
                    album = playable.entity.album.ifBlank { "Downloads" },
                    duration = playable.entity.durationMs,
                    path = playable.entity.localPath,
                    albumArt = playable.entity.thumbnailUrl,
                    dateAdded = playable.entity.downloadedAt,
                    videoId = playable.entity.id
                )
                is PlayableSong.Online -> SongEntity(
                    id = playable.id,
                    title = playable.title,
                    artist = playable.artist,
                    album = "YouTube Music",
                    duration = playable.durationMs,
                    path = "online://${playable.id}",
                    albumArt = playable.thumbnailUrl,
                    dateAdded = System.currentTimeMillis(),
                    videoId = playable.id
                )
            }
        }
        if (entities.isEmpty()) return
        cancelActiveRecovery("playDownloadedSongs")
        isCurrentTrackAutoplayRecommendation = false
        val clampedIndex = startIndex.coerceIn(0, entities.size - 1)
        playSongs(entities, clampedIndex)
    }

    // ── Online Streaming ──────────────────────────────────────────────────────

    fun playOnlineSongs(songs: List<OnlineSong>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        pendingNextQueueTrack = null
        resolvedAudioFeatureManagers?.abortActiveCrossfade(scope)
        setPlaybackSourceContext(PlaybackSourceContext.RECOMMENDED, "Recommended")
        cancelActiveRecovery("playOnlineSongs")
        isCurrentTrackAutoplayRecommendation = false
        val clampedIndex = startIndex.coerceIn(0, songs.size - 1)
        val selectedSong = songs[clampedIndex]

        val syntheticSongs = songs.map { s ->
            val artUrl = s.thumbnailUrl.ifBlank { "https://img.youtube.com/vi/${s.videoId}/hqdefault.jpg" }
            SongEntity(
                id = s.videoId,
                title = s.title,
                artist = s.artist,
                album = "Online",
                duration = s.durationMs,
                path = s.streamUrl ?: "online://${s.videoId}",
                albumArt = artUrl,
                dateAdded = System.currentTimeMillis(),
                videoId = s.videoId
            )
        }
        val selectedSynthetic = syntheticSongs[clampedIndex]

        if (syncPlaybackInterceptor?.onPlayRequested(selectedSynthetic, clampedIndex) == true) {
            Log.d("MusicController", "[SYNC PLAY INTERCEPT] Intercepted online playback request for: ${selectedSynthetic.title}")
            _songQueue.clear()
            priorityQueuedKeys.clear()
            _songQueue.addAll(syntheticSongs)
            _playbackQueue.value = _songQueue.toList()
            playbackStateManager.updateCurrentSong(selectedSynthetic)
            playbackStateManager.updateCurrentOnlineSong(selectedSong)
            return
        }

        _songQueue.clear()
        priorityQueuedKeys.clear()
        _songQueue.addAll(syntheticSongs)
        _playbackQueue.value = _songQueue.toList()

        playOnlineQueueIndex(clampedIndex)
    }

    /**
     * Replaces everything AFTER the currently playing online song with [upcoming] without touching
     * playback or the playing track (MusicController's _songQueue alone decides what plays next).
     * Does nothing if the user already moved on to another song in the meantime.
     */
    fun replaceUpcomingOnlineQueue(currentVideoId: String, upcoming: List<OnlineSong>) {
        if (upcoming.isEmpty()) return
        val idx = _songQueue.indexOfFirst { it.videoId == currentVideoId || it.id == currentVideoId }
        if (idx == -1 || idx != currentQueueIndex) return

        val kept = _songQueue.subList(0, idx + 1).toList()
        val keptIds = kept.map { it.videoId ?: it.id }.toSet()
        val tail = upcoming
            .filter { it.videoId !in keptIds }
            .distinctBy { it.videoId }
            .map { s ->
                val artUrl = s.thumbnailUrl.ifBlank { "https://img.youtube.com/vi/${s.videoId}/hqdefault.jpg" }
                SongEntity(
                    id = s.videoId,
                    title = s.title,
                    artist = s.artist,
                    album = "Online",
                    duration = s.durationMs,
                    path = s.streamUrl ?: "online://${s.videoId}",
                    albumArt = artUrl,
                    dateAdded = System.currentTimeMillis(),
                    videoId = s.videoId
                )
            }
        if (tail.isEmpty()) return

        _songQueue.clear()
        priorityQueuedKeys.clear()
        _songQueue.addAll(kept)
        _songQueue.addAll(tail)
        _playbackQueue.value = _songQueue.toList()
    }

    fun playOnlineQueueIndex(index: Int) {
        if (index !in _songQueue.indices) return
        cancelActiveRecovery("playOnlineQueueIndex")
        currentQueueIndex = index
        val targetEntity = _songQueue[index]
        val vId = targetEntity.videoId ?: targetEntity.id
        val artUrl = resolveOfflineArtworkUri(targetEntity)
            ?: "https://img.youtube.com/vi/$vId/hqdefault.jpg"
        val isTargetLocal = isLocalFilePath(targetEntity.path)
        val onlineSong = if (!isTargetLocal) {
            OnlineSong(
                videoId = vId,
                title = targetEntity.title,
                artist = targetEntity.artist,
                thumbnailUrl = artUrl,
                durationMs = targetEntity.duration,
                durationText = "",
                streamUrl = if (targetEntity.path.startsWith("http")) targetEntity.path else null
            )
        } else null

        playbackStateManager.updateCurrentSong(targetEntity.copy(albumArt = artUrl))
        playbackStateManager.updateCurrentOnlineSong(onlineSong)
        playbackStateManager.updatePosition(0L)
        playbackStateManager.updateDuration(targetEntity.duration)

        val requests = _songQueue.map { entity ->
            val entityVid = entity.videoId ?: entity.id
            val entityArt = resolveOfflineArtworkUri(entity)
                ?: "https://img.youtube.com/vi/$entityVid/hqdefault.jpg"
            val isLocalFile = isLocalFilePath(entity.path)
            PlayRequest(
                songId = entityVid,
                title = entity.title,
                artist = entity.artist,
                playbackSource = if (isLocalFile) PlaybackSourceType.LOCAL else PlaybackSourceType.ONLINE,
                localUri = entity.path,
                streamUrl = if (entity.path.startsWith("http")) entity.path else null,
                albumArt = entityArt
            )
        }
        playbackRouter.play(scope, this, requests, index)
    }

    fun playOnlineSong(song: OnlineSong) {
        playOnlineSongs(listOf(song), 0)
    }

    fun playDownloadedSongs(songs: List<DownloadedSongEntity>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        setPlaybackSourceContext(PlaybackSourceContext.DOWNLOADS, "Downloaded songs")
        val entities = songs.map { d ->
            SongEntity(
                id = d.id,
                title = d.title,
                artist = d.artist,
                album = d.album.ifBlank { "Downloads" },
                duration = d.durationMs,
                path = d.localPath,
                albumArt = d.thumbnailUrl,
                dateAdded = d.downloadedAt,
                videoId = d.id
            )
        }
        val clampedIndex = startIndex.coerceIn(0, entities.size - 1)
        playSongs(entities, clampedIndex)
    }

    fun playDownloadedSong(song: DownloadedSongEntity) {
        setPlaybackSourceContext(PlaybackSourceContext.DOWNLOADS, "Downloaded songs")
        scope.launch {
            val downloads = withContext(Dispatchers.IO) {
                downloadedSongDao.getAllDownloadsSync()
            }
            if (downloads.isEmpty()) {
                val localSong = SongEntity(
                    id = song.id,
                    title = song.title,
                    artist = song.artist,
                    album = song.album.ifBlank { "Downloads" },
                    duration = song.durationMs,
                    path = song.localPath,
                    albumArt = song.thumbnailUrl,
                    dateAdded = song.downloadedAt,
                    videoId = song.id
                )
                playSongs(listOf(localSong), 0)
                return@launch
            }

            val startIndex = downloads.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
            playDownloadedSongs(downloads, startIndex)
        }
    }

    // ── Controls ──────────────────────────────────────────────────────────────

    fun playPause() {
        zeroVolumeObserver.onManualAction()
        if (playbackStateManager.isPlaying.value) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        zeroVolumeObserver.onManualAction()
        if (syncPlaybackInterceptor?.onResumeRequested() == true) {
            return
        }
        try {
            context.startService(android.content.Intent(context, MusicService::class.java))
        } catch (_: Exception) {}
        val ctrl = mediaController
        if (ctrl?.currentMediaItem == null && _songQueue.isNotEmpty()) {
            playQueueIndex(currentQueueIndex.coerceIn(0, _songQueue.size - 1))
            return
        }
        runOnApplicationThread { it.play() }
    }

    fun pause() {
        zeroVolumeObserver.onManualAction()
        if (syncPlaybackInterceptor?.onPauseRequested() == true) {
            return
        }
        runOnApplicationThread { it.pause() }
    }

    private fun resolveNextQueuedMediaItem(): MediaItem? {
        val currentMediaId = mediaController?.currentMediaItem?.mediaId
            ?: playbackStateManager.currentSong.value?.id
            ?: playbackStateManager.currentOnlineSong.value?.videoId
            ?: ""
        val currentIndex = _songQueue.indexOfFirst {
            currentMediaId.isNotBlank() && (it.id == currentMediaId || it.videoId == currentMediaId)
        }.takeIf { it != -1 } ?: currentQueueIndex

        val priorityIdx = synchronized(_songQueue) { resolvePriorityNextIndexLocked(currentIndex) }
        val nextIndex = if (priorityIdx != null) {
            pendingNextQueueTrack = null
            priorityIdx
        } else if (playbackStateManager.isShuffleOn.value && _songQueue.size > 1) {
            val cached = pendingNextQueueTrack
            if (cached != null && cached.first == currentMediaId && cached.second in _songQueue.indices && cached.second != currentIndex) {
                cached.second
            } else {
                (_songQueue.indices.filter { it != currentIndex }.randomOrNull() ?: 0).also { picked ->
                    pendingNextQueueTrack = currentMediaId to picked
                }
            }
        } else if (currentIndex != -1 && currentIndex + 1 < _songQueue.size) {
            currentIndex + 1
        } else if (playbackStateManager.repeatMode.value == Player.REPEAT_MODE_ALL && _songQueue.isNotEmpty()) {
            0
        } else {
            return null
        }

        val nextSong = _songQueue.getOrNull(nextIndex) ?: return null
        val songId = nextSong.videoId?.takeIf { it.isNotBlank() } ?: nextSong.id
        return mediaItemFactory.createMediaItem(
            songId = songId,
            path = nextSong.path,
            title = nextSong.title,
            artist = nextSong.artist,
            albumArt = nextSong.albumArt,
        )
    }

    fun skipToNext(fromAutoCrossfade: Boolean = false) {
        if (!fromAutoCrossfade) zeroVolumeObserver.onManualAction()
        cancelActiveRecovery("skipToNext")
        if (!fromAutoCrossfade && !DesktopAudioBackend.isAutoCrossfadePending) {
            resolvedAudioFeatureManagers?.abortActiveCrossfade(scope)
        }
        if (syncPlaybackInterceptor?.onTrackSkipRequested(isNext = true) == true) {
            return
        }
        runOnApplicationThread { controller ->
            val currentMediaId = controller.currentMediaItem?.mediaId ?: ""
            if (currentMediaId.isNotEmpty()) {
                playbackEventBus.emit(PlaybackEvent.SongSkipped(currentMediaId))
            }
            val currentIndex = synchronized(_songQueue) {
                _songQueue.indexOfFirst {
                    !currentMediaId.isBlank() && (it.id == currentMediaId || it.videoId == currentMediaId)
                }.takeIf { it != -1 } ?: currentQueueIndex
            }

            val priorityNext = synchronized(_songQueue) {
                resolvePriorityNextIndexLocked(currentIndex)?.let { idx ->
                    consumePriorityAtLocked(idx)
                    idx to _songQueue[idx]
                }
            }
            if (priorityNext != null) {
                pendingNextQueueTrack = null
                val (priorityIdx, prioritySong) = priorityNext
                if (currentIndex in _songQueue.indices) playbackHistory.push(currentIndex)
                if (!isOnlineEntity(prioritySong) &&
                    controller.mediaItemCount == _songQueue.size &&
                    priorityIdx in 0 until controller.mediaItemCount
                ) {
                    controller.seekTo(priorityIdx, C.TIME_UNSET)
                    controller.play()
                } else {
                    playOnlineQueueIndex(priorityIdx)
                }
                return@runOnApplicationThread
            }

            if (controller.mediaItemCount > 1 && controller.hasNextMediaItem()) {
                pendingNextQueueTrack = null
                controller.seekToNext()
                return@runOnApplicationThread
            }

            if (playbackStateManager.isShuffleOn.value && _songQueue.size > 1) {
                val cached = pendingNextQueueTrack
                pendingNextQueueTrack = null
                val nextIndex = if (cached != null && cached.first == currentMediaId &&
                    cached.second in _songQueue.indices && cached.second != currentIndex
                ) {
                    cached.second
                } else {
                    _songQueue.indices.filter { it != currentIndex }.randomOrNull() ?: 0
                }
                if (currentIndex in _songQueue.indices) playbackHistory.push(currentIndex)
                playOnlineQueueIndex(nextIndex)
            } else if (currentIndex != -1 && currentIndex + 1 < _songQueue.size) {
                pendingNextQueueTrack = null
                playbackHistory.push(currentIndex)
                playOnlineQueueIndex(currentIndex + 1)
            } else if (playbackStateManager.repeatMode.value == Player.REPEAT_MODE_ALL && _songQueue.isNotEmpty()) {
                pendingNextQueueTrack = null
                if (currentIndex in _songQueue.indices) playbackHistory.push(currentIndex)
                playOnlineQueueIndex(0)
            } else if (playbackStateManager.repeatMode.value == Player.REPEAT_MODE_ONE && currentIndex in _songQueue.indices) {
                pendingNextQueueTrack = null
                controller.seekTo(0L)
                controller.play()
            } else {
                pendingNextQueueTrack = null
                playbackEventBus.emit(PlaybackEvent.SongCompleted(currentMediaId))
            }
        }
    }

    fun skipToPrevious() {
        zeroVolumeObserver.onManualAction()
        pendingNextQueueTrack = null
        resolvedAudioFeatureManagers?.abortActiveCrossfade(scope)
        cancelActiveRecovery("skipToPrevious")
        if (syncPlaybackInterceptor?.onTrackSkipRequested(isNext = false) == true) {
            return
        }
        runOnApplicationThread { controller ->
            Log.d("MusicController", "[SKIP_PREV] pos=${controller.currentPosition} hasPrev=${controller.hasPreviousMediaItem()} historySize=${playbackHistory.size}")
            if (controller.currentPosition > 3000L) {
                controller.seekTo(0L)
                return@runOnApplicationThread
            }
            if (!playbackHistory.isEmpty()) {
                val prevIndex = playbackHistory.pop()
                if (prevIndex in _songQueue.indices) {
                    isNavigatingHistory = true
                    playOnlineQueueIndex(prevIndex)
                    return@runOnApplicationThread
                }
            }
            if (controller.mediaItemCount > 1 && controller.hasPreviousMediaItem()) {
                controller.seekToPrevious()
                return@runOnApplicationThread
            }
            val currentMediaId = controller.currentMediaItem?.mediaId ?: ""
            val currentIndex = _songQueue.indexOfFirst {
                (!currentMediaId.isNullOrBlank() && (it.id == currentMediaId || it.videoId == currentMediaId))
            }.takeIf { it != -1 } ?: currentQueueIndex
            if (currentIndex > 0) {
                playOnlineQueueIndex(currentIndex - 1)
                return@runOnApplicationThread
            }
            controller.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        if (syncPlaybackInterceptor?.onSeekRequested(positionMs) == true) {
            return
        }
        runOnApplicationThread { it.seekTo(positionMs) }
        playbackStateManager.updatePosition(positionMs)
    }

    fun getCurrentPosition(): Long {
        return if (Looper.myLooper() == Looper.getMainLooper()) {
            mediaController?.currentPosition ?: playbackStateManager.currentPosition.value
        } else {
            playbackStateManager.currentPosition.value
        }
    }

    /** Clears the one-shot playback error after the UI has shown it. */
    fun clearPlaybackError() { playbackErrorHandler.clearPlaybackError() }

    // ── Sleep Timer ───────────────────────────────────────────────────────────

    fun startSleepTimer(
        minutes: Int,
        fadeOutSeconds: Int? = null,
        stopAfterCurrentSong: Boolean? = null
    ) {
        scope.launch {
            val fadeSec = fadeOutSeconds ?: (settingsDataStore.sleepTimerFadeSeconds.firstOrNull() ?: 45)
            val stopAfter = stopAfterCurrentSong ?: (settingsDataStore.sleepTimerStopAfterSong.firstOrNull() ?: false)
            sleepTimerManager.startSleepTimer(
                scope = scope,
                minutes = minutes,
                fadeOutSeconds = fadeSec,
                stopAfterCurrentSong = stopAfter,
                onFadeGainChanged = { gain ->
                    resolvedAudioFxService?.sleepTimerGainMultiplier = gain
                },
                onTimerEnd = {
                    pause()
                }
            )
        }
    }

    fun startEndOfTrackSleepTimer(fadeOutSeconds: Int = 0) {
        sleepTimerManager.startEndOfTrackTimer(
            fadeOutSeconds = fadeOutSeconds,
            onFadeGainChanged = { gain ->
                resolvedAudioFxService?.sleepTimerGainMultiplier = gain
            },
            onTimerEnd = {
                pause()
            }
        )
    }

    fun cancelSleepTimer() {
        sleepTimerManager.cancelSleepTimer()
        resolvedAudioFxService?.sleepTimerGainMultiplier = 1.0f
    }

    // ── Shuffle & Repeat ──────────────────────────────────────────────────────

    fun setShuffleEnabled(enabled: Boolean) {
        runOnApplicationThread { it.shuffleModeEnabled = enabled }
        playbackStateManager.updateShuffle(enabled)
        saveShuffleMode(enabled)
    }

    fun setRepeatMode(mode: Int) {
        runOnApplicationThread { controller ->
            val effectiveExoRepeat = if (controller.mediaItemCount <= 1 && mode == Player.REPEAT_MODE_ALL) {
                Player.REPEAT_MODE_OFF
            } else {
                mode
            }
            controller.repeatMode = effectiveExoRepeat
        }
        playbackStateManager.updateRepeatMode(mode)
        saveRepeatMode(mode)
    }

    fun cycleRepeatMode() {
        val current = playbackStateManager.repeatMode.value
        val next = when (current) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        setRepeatMode(next)
    }

    // ── PlaybackRouterDelegate Implementation ──────────────────────────────────

    override fun playMediaItems(mediaItems: List<MediaItem>, startIndex: Int) {
        runOnApplicationThread { controller ->
            if (startIndex >= 0 && startIndex < mediaItems.size) {
                val userRepeat = playbackStateManager.repeatMode.value
                val effectiveExoRepeat = if (mediaItems.size <= 1 && userRepeat == Player.REPEAT_MODE_ALL) {
                    Player.REPEAT_MODE_OFF
                } else {
                    userRepeat
                }
                controller.repeatMode = effectiveExoRepeat
                controller.setMediaItems(mediaItems, startIndex, C.TIME_UNSET)
                controller.prepare()
                controller.play()

                val targetItem = mediaItems.getOrNull(startIndex)
                val mId = targetItem?.mediaId
                val uriStr = targetItem?.localConfiguration?.uri?.toString()
                val song = if (targetItem != null) {
                    _songQueue.firstOrNull {
                        (!mId.isNullOrBlank() && (it.id == mId || it.videoId == mId)) ||
                        (!uriStr.isNullOrBlank() && it.path == uriStr)
                    } ?: if (mediaItems.size == _songQueue.size && startIndex in _songQueue.indices) {
                        val candidate = _songQueue[startIndex]
                        if (mId.isNullOrBlank() || candidate.id == mId || candidate.videoId == mId) {
                            candidate
                        } else null
                    } else null
                } else null

                val effectiveSong = song ?: if (targetItem != null) {
                    val meta = targetItem.mediaMetadata
                    val art = meta.artworkUri?.toString() ?: mId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
                    SongEntity(
                        id = mId ?: java.util.UUID.randomUUID().toString(),
                        title = meta.title?.toString() ?: "Unknown Track",
                        artist = meta.artist?.toString() ?: "Unknown Artist",
                        album = meta.albumTitle?.toString() ?: "Online",
                        duration = controller.duration.coerceAtLeast(0L),
                        path = uriStr ?: "",
                        albumArt = art,
                        dateAdded = System.currentTimeMillis(),
                        videoId = mId
                    )
                } else null

                if (effectiveSong != null) {
                    val resolvedArt = resolveOfflineArtworkUri(effectiveSong)
                    val songWithArt = if (resolvedArt != null && effectiveSong.albumArt != resolvedArt) {
                        effectiveSong.copy(albumArt = resolvedArt)
                    } else {
                        effectiveSong
                    }
                    playbackStateManager.updateCurrentSong(songWithArt)
                    playbackStateManager.updatePosition(0L)
                    playbackStateManager.updatePlayingState(true)
                }
            }
        }
    }

    override fun prepareMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
        onPrepared: () -> Unit
    ) {
        runOnApplicationThread { controller ->
            if (startIndex >= 0 && startIndex < mediaItems.size) {
                controller.setMediaItems(mediaItems, startIndex, startPositionMs)
                controller.playWhenReady = false
                controller.prepare()

                val targetItem = mediaItems.getOrNull(startIndex)
                val mId = targetItem?.mediaId
                val uriStr = targetItem?.localConfiguration?.uri?.toString()
                val song = (if (targetItem != null) {
                    _songQueue.firstOrNull {
                        (!mId.isNullOrBlank() && (it.id == mId || it.videoId == mId)) ||
                        (!uriStr.isNullOrBlank() && it.path == uriStr)
                    }
                } else null) ?: if (mediaItems.size == _songQueue.size && startIndex in _songQueue.indices) {
                    _songQueue[startIndex]
                } else null

                if (song != null) {
                    val resolvedArt = resolveOfflineArtworkUri(song)
                    val songWithArt = if (resolvedArt != null && song.albumArt != resolvedArt) {
                        song.copy(albumArt = resolvedArt)
                    } else {
                        song
                    }
                    playbackStateManager.updateCurrentSong(songWithArt)
                    playbackStateManager.updatePosition(startPositionMs)
                    playbackStateManager.updatePlayingState(false)
                }

                if (controller.playbackState == Player.STATE_READY) {
                    onPrepared()
                } else {
                    val listener = object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                                controller.removeListener(this)
                                onPrepared()
                            }
                        }
                        override fun onPlayerError(error: PlaybackException) {
                            controller.removeListener(this)
                            Log.e("MusicController", "prepareMediaItems player error", error)
                        }
                    }
                    controller.addListener(listener)
                }
            }
        }
    }

    fun prepareForSync(song: SongEntity, startPositionMs: Long = 0L, onPrepared: () -> Unit = {}) {
        val resolvedArt = song.albumArt ?: song.videoId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
        val songWithArt = if (song.albumArt.isNullOrBlank() && !resolvedArt.isNullOrBlank()) {
            song.copy(albumArt = resolvedArt)
        } else {
            song
        }

        if (!_songQueue.any { it.id == songWithArt.id || (it.videoId != null && it.videoId == songWithArt.videoId) }) {
            _songQueue.clear()
            priorityQueuedKeys.clear()
            _songQueue.add(songWithArt)
            _playbackQueue.value = _songQueue.toList()
        }
        playbackStateManager.updateCurrentSong(songWithArt)

        val request = PlayRequest(
            songId = songWithArt.id,
            title = songWithArt.title,
            artist = songWithArt.artist,
            playbackSource = if (songWithArt.path.startsWith("/") || songWithArt.path.startsWith("content://") || java.io.File(songWithArt.path).exists()) PlaybackSourceType.LOCAL else PlaybackSourceType.ONLINE,
            localUri = songWithArt.path,
            streamUrl = if (songWithArt.path.startsWith("http")) songWithArt.path else null,
            albumArt = songWithArt.albumArt
        )
        playbackRouter.prepare(scope, this, request, startPositionMs, onPrepared)
    }

    fun startPreparedSyncPlayback(positionMs: Long = 0L) {
        runOnApplicationThread { controller ->
            if (positionMs > 0L && Math.abs(controller.currentPosition - positionMs) > 1000L) {
                controller.seekTo(positionMs)
            }
            controller.playWhenReady = true
            controller.play()
            playbackStateManager.updatePlayingState(true)
        }
    }

    override fun replaceMediaItem(index: Int, mediaItem: MediaItem) {
        runOnApplicationThread { controller ->
            if (index in 0 until controller.mediaItemCount) {
                controller.replaceMediaItem(index, mediaItem)
            } else if (index == controller.mediaItemCount) {
                controller.addMediaItem(mediaItem)
            }
        }
    }

    override fun stopPlayback() {
        pendingNextQueueTrack = null
        resolvedAudioFeatureManagers?.abortActiveCrossfade(scope)
        DesktopAudioBackend.setCurrentTrackIsOnline(false)
        runOnApplicationThread { controller ->
            controller.stop()
            playbackStateManager.updatePlayingState(false)
            playbackStateManager.updatePosition(0L)
            playbackStateManager.updateDuration(0L)
            playbackStateManager.updateCurrentSong(null)
            playbackStateManager.updateCurrentOnlineSong(null)
        }
    }

    override fun getMediaItemAt(index: Int): MediaItem? {
        val controller = mediaController ?: return null
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return null
        }
        if (index >= 0 && index < controller.mediaItemCount) {
            return controller.getMediaItemAt(index)
        }
        return null
    }

    override fun onStreamResolutionFailed(request: PlayRequest, error: String) {
        val isAutoplay = isCurrentTrackAutoplayRecommendation ||
            request.playbackSource == PlaybackSourceType.RECOMMENDATION ||
            _songQueue.firstOrNull { it.id == request.songId || it.videoId == request.songId }?.album == "Recommended"

        if (isAutoplay) {
            Log.w("MusicController", "[AUTOPLAY_RESOLUTION_FAILED] songId=${request.songId}, advancing to next recommendation. Error: $error")
            scope.launch(Dispatchers.Main) {
                playbackEventBus.emit(PlaybackEvent.SongError(request.songId, error))
                playbackEventBus.emit(PlaybackEvent.AutoplayRequested)
            }
        } else {
            playbackErrorHandler.setCustomError(error)
            stopPlayback()
        }
    }

    override fun setCustomError(message: String) {
        playbackErrorHandler.setCustomError(message)
    }

    override fun getMediaItemCount(): Int {
        val controller = mediaController ?: return _songQueue.size
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return _songQueue.size
        }
        return controller.mediaItemCount
    }

    override fun getNextPlayRequest(): PlayRequest? {
        val currentMediaId = if (Looper.myLooper() == Looper.getMainLooper()) {
            mediaController?.currentMediaItem?.mediaId
        } else {
            playbackStateManager.currentSong.value?.id ?: playbackStateManager.currentOnlineSong.value?.videoId
        }
        val currentIndex = _songQueue.indexOfFirst {
            !currentMediaId.isNullOrBlank() && (it.id == currentMediaId || it.videoId == currentMediaId)
        }.takeIf { it != -1 } ?: currentQueueIndex

        val priorityIdx = synchronized(_songQueue) { resolvePriorityNextIndexLocked(currentIndex) }
        val nextIndex = when {
            priorityIdx != null -> priorityIdx
            playbackStateManager.isShuffleOn.value && _songQueue.size > 1 ->
                _songQueue.indices.filter { it != currentIndex }.randomOrNull() ?: (currentIndex + 1)
            else -> currentIndex + 1
        }

        if (nextIndex in _songQueue.indices) {
            val nextEntity = _songQueue[nextIndex]
            val vId = nextEntity.videoId ?: nextEntity.id
            return PlayRequest(
                songId = vId,
                title = nextEntity.title,
                artist = nextEntity.artist,
                playbackSource = if (isOnlineEntity(nextEntity)) PlaybackSourceType.ONLINE else PlaybackSourceType.LOCAL,
                localUri = nextEntity.path,
                streamUrl = if (nextEntity.path.startsWith("http")) nextEntity.path else null,
                albumArt = nextEntity.albumArt
            )
        }
        return null
    }

    // ── ARIA SDK Helpers ──────────────────────────────────────────────────────

    fun getMediaController(): MediaController? = mediaController

    fun getSongQueue(): List<SongEntity> = synchronized(_songQueue) { _songQueue.toList() }

    fun setPlaybackSpeed(speed: Float) {
        runOnApplicationThread { it.setPlaybackSpeed(speed) }
    }

    fun getPlaybackSpeed(): Float {
        return if (Looper.myLooper() == Looper.getMainLooper()) {
            mediaController?.playbackParameters?.speed ?: 1.0f
        } else {
            1.0f
        }
    }

    fun setPlayerVolume(volume: Float) {
        val clamped = volume.coerceIn(0.0f, 1.0f)
        // User volume is owned exclusively by DesktopAudioBackend.userTargetVolume;
        // MediaController.volume is reserved for crossfade enveloping in Session.kt.
        DesktopAudioBackend.setVolume(clamped)
        zeroVolumeObserver.onPlayerVolumeAdjusted(clamped)
    }

    fun getPlayerVolume(): Float = DesktopAudioBackend.currentVolume()

    private fun buildLocalMediaItem(song: SongEntity): MediaItem {
        return mediaItemFactory.createMediaItem(
            songId = song.id,
            path = song.path,
            title = song.title,
            artist = song.artist,
            albumArt = song.albumArt
        )
    }

    private fun isOnlineEntity(song: SongEntity): Boolean {
        if (isLocalFilePath(song.path)) return false
        return song.path.startsWith("online://") ||
            song.path.startsWith("http") ||
            (song.videoId != null && song.videoId.length == 11)
    }

    private fun onlineSongToEntity(song: OnlineSong): SongEntity {
        return SongEntity(
            id = song.videoId,
            title = song.title,
            artist = song.artist,
            album = "Online",
            duration = song.durationMs,
            path = song.streamUrl?.takeIf { it.isNotBlank() } ?: "online://${song.videoId}",
            albumArt = song.thumbnailUrl,
            dateAdded = System.currentTimeMillis(),
            videoId = song.videoId
        )
    }

    /**
     * Inserts [song] immediately after the currently playing track so that Crossfade / Fade-Out
     * or Next smoothly transitions into it. If nothing is currently playing, starts playing it immediately.
     */
    fun playSongNext(song: SongEntity) {
        val isOnline = isOnlineEntity(song)
        val shouldStartNow = synchronized(_songQueue) { _songQueue.isEmpty() }
        if (shouldStartNow) {
            if (isOnline) {
                playOnlineSongs(
                    listOf(
                        OnlineSong(
                            videoId = song.videoId ?: song.id,
                            title = song.title,
                            artist = song.artist,
                            thumbnailUrl = song.albumArt ?: "",
                            durationMs = song.duration,
                            durationText = "",
                            streamUrl = song.path
                        )
                    ),
                    0
                )
            } else {
                playSongs(listOf(song), 0)
            }
            return
        }

        pendingNextQueueTrack = null
        val (queueSizeBeforeOp, insertIdx, removedDupIdx) = synchronized(_songQueue) {
            val beforeSize = _songQueue.size
            val activeIdx = resolveActiveQueueIndexLocked()
            val activeId = _songQueue.getOrNull(activeIdx)?.let { it.videoId ?: it.id }
            // Remove any non-playing duplicate so queue stays clean
            val dupIdx = _songQueue.indexOfFirst { idxSong ->
                val matches = (idxSong.id == song.id) || (song.videoId != null && idxSong.videoId == song.videoId)
                matches && (idxSong.videoId ?: idxSong.id) != activeId
            }
            var adjustedActive = activeIdx
            var removedIdx = -1
            if (dupIdx != -1 && dupIdx != activeIdx) {
                _songQueue.removeAt(dupIdx)
                removedIdx = dupIdx
                if (dupIdx < adjustedActive) adjustedActive -= 1
            }
            val targetIdx = (adjustedActive + 1).coerceIn(0, _songQueue.size)
            _songQueue.add(targetIdx, song)
            priorityQueuedKeys.add(queueKey(song))
            currentQueueIndex = adjustedActive.coerceIn(0, (_songQueue.size - 1).coerceAtLeast(0))
            _playbackQueue.value = _songQueue.toList()
            Triple(beforeSize, targetIdx, removedIdx)
        }

        runOnApplicationThread { controller ->
            val controllerMirrorsQueue = controller.mediaItemCount > 1 && controller.mediaItemCount == queueSizeBeforeOp
            if (!isOnline && song.path.isNotBlank()) {
                if (controllerMirrorsQueue) {
                    if (removedDupIdx != -1 && removedDupIdx in 0 until controller.mediaItemCount && removedDupIdx != controller.currentMediaItemIndex) {
                        controller.removeMediaItem(removedDupIdx)
                    }
                    val safeIdx = insertIdx.coerceIn(0, controller.mediaItemCount)
                    controller.addMediaItem(safeIdx, buildLocalMediaItem(song))
                }
            } else if (isOnline && controller.mediaItemCount > 1) {
                val curIdx = controller.currentMediaItemIndex
                if (curIdx >= 0 && curIdx + 1 < controller.mediaItemCount) {
                    controller.removeMediaItems(curIdx + 1, controller.mediaItemCount)
                }
            }
        }
    }

    fun playOnlineSongNext(song: OnlineSong) {
        playSongNext(onlineSongToEntity(song))
    }

    fun addOnlineSongToQueue(song: OnlineSong) {
        addSongToQueue(onlineSongToEntity(song))
    }

    /**
     * Adds [song] to the priority "Next in Queue" section immediately after the currently playing
     * track (in FIFO order behind any previously queued songs, before the remaining playlist),
     * matching Spotify and YouTube Music behavior in both normal and Shuffle modes.
     */
    fun addSongToQueue(song: SongEntity) {
        val isOnline = isOnlineEntity(song)
        val shouldStartNow = synchronized(_songQueue) { _songQueue.isEmpty() }
        if (shouldStartNow) {
            playSongNext(song)
            return
        }
        pendingNextQueueTrack = null
        val (queueSizeBeforeOp, insertIdx, removedDupIdx) = synchronized(_songQueue) {
            val beforeSize = _songQueue.size
            val activeIdx = resolveActiveQueueIndexLocked()
            val activeKey = _songQueue.getOrNull(activeIdx)?.let { queueKey(it) }
            val newKey = queueKey(song)
            // Remove any non-playing duplicate so re-queuing moves it cleanly into the priority block
            val dupIdx = _songQueue.indexOfFirst { idxSong ->
                val matches = (idxSong.id == song.id) || (song.videoId != null && idxSong.videoId == song.videoId)
                matches && queueKey(idxSong) != activeKey
            }
            var adjustedActive = activeIdx
            var removedIdx = -1
            if (dupIdx != -1 && dupIdx != activeIdx) {
                _songQueue.removeAt(dupIdx)
                removedIdx = dupIdx
                if (dupIdx < adjustedActive) adjustedActive -= 1
            }
            val targetIdx = computeAddToQueueInsertIndex(
                activeIdx = adjustedActive,
                queueKeys = _songQueue.map { queueKey(it) },
                priorityKeys = priorityQueuedKeys
            )
            _songQueue.add(targetIdx, song)
            priorityQueuedKeys.add(newKey)
            currentQueueIndex = adjustedActive.coerceIn(0, (_songQueue.size - 1).coerceAtLeast(0))
            _playbackQueue.value = _songQueue.toList()
            Triple(beforeSize, targetIdx, removedIdx)
        }
        runOnApplicationThread { controller ->
            val controllerMirrorsQueue = controller.mediaItemCount > 1 && controller.mediaItemCount == queueSizeBeforeOp
            if (!isOnline && song.path.isNotBlank()) {
                if (controllerMirrorsQueue) {
                    if (removedDupIdx != -1 && removedDupIdx in 0 until controller.mediaItemCount && removedDupIdx != controller.currentMediaItemIndex) {
                        controller.removeMediaItem(removedDupIdx)
                    }
                    val safeIdx = insertIdx.coerceIn(0, controller.mediaItemCount)
                    controller.addMediaItem(safeIdx, buildLocalMediaItem(song))
                }
            } else if (isOnline && controller.mediaItemCount > 1) {
                val curIdx = controller.currentMediaItemIndex
                if (curIdx >= 0 && curIdx + 1 < controller.mediaItemCount) {
                    controller.removeMediaItems(curIdx + 1, controller.mediaItemCount)
                }
            }
        }
    }

    private fun resolveActiveQueueIndexLocked(): Int {
        val currentMediaId = playbackStateManager.currentSong.value?.id
            ?: playbackStateManager.currentOnlineSong.value?.videoId
        if (!currentMediaId.isNullOrBlank()) {
            val found = _songQueue.indexOfFirst { it.id == currentMediaId || it.videoId == currentMediaId }
            if (found != -1) return found
        }
        return currentQueueIndex.coerceIn(0, (_songQueue.size - 1).coerceAtLeast(0))
    }

    fun removeFromQueue(index: Int) {
        pendingNextQueueTrack = null
        val queueSizeBeforeOp = synchronized(_songQueue) {
            if (index !in _songQueue.indices) return
            val activeIdx = resolveActiveQueueIndexLocked()
            if (index == activeIdx) return
            val beforeSize = _songQueue.size
            val removed = _songQueue.removeAt(index)
            priorityQueuedKeys.remove(queueKey(removed))
            if (index < currentQueueIndex) {
                currentQueueIndex = (currentQueueIndex - 1).coerceAtLeast(0)
            }
            _playbackQueue.value = _songQueue.toList()
            beforeSize
        }
        runOnApplicationThread { controller ->
            val controllerMirrorsQueue = controller.mediaItemCount > 1 && controller.mediaItemCount == queueSizeBeforeOp
            if (controllerMirrorsQueue && index in 0 until controller.mediaItemCount && index != controller.currentMediaItemIndex) {
                controller.removeMediaItem(index)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        pendingNextQueueTrack = null
        val queueSizeBeforeOp = synchronized(_songQueue) {
            if (fromIndex !in _songQueue.indices || toIndex !in _songQueue.indices || fromIndex == toIndex) return
            val beforeSize = _songQueue.size
            val activeId = _songQueue.getOrNull(resolveActiveQueueIndexLocked())?.let { it.videoId ?: it.id }
            val moved = _songQueue.removeAt(fromIndex)
            _songQueue.add(toIndex, moved)
            val newActiveIdx = if (!activeId.isNullOrBlank()) {
                _songQueue.indexOfFirst { it.id == activeId || it.videoId == activeId }
            } else -1
            currentQueueIndex = if (newActiveIdx != -1) {
                newActiveIdx
            } else {
                computeMovedCurrentIndex(currentQueueIndex, fromIndex, toIndex)
            }
            _playbackQueue.value = _songQueue.toList()
            beforeSize
        }
        runOnApplicationThread { controller ->
            val controllerMirrorsQueue = controller.mediaItemCount > 1 && controller.mediaItemCount == queueSizeBeforeOp
            if (controllerMirrorsQueue && fromIndex in 0 until controller.mediaItemCount && toIndex in 0 until controller.mediaItemCount) {
                controller.moveMediaItem(fromIndex, toIndex)
            }
        }
    }

    fun playNextInQueue(index: Int) {
        val targetIndex = synchronized(_songQueue) {
            if (index !in _songQueue.indices) return
            val activeIdx = resolveActiveQueueIndexLocked()
            val target = computePlayNextTargetIndex(index, activeIdx, _songQueue.size) ?: return
            priorityQueuedKeys.add(queueKey(_songQueue[index]))
            target
        }
        if (index != targetIndex) {
            moveQueueItem(index, targetIndex)
        }
    }

    private fun queueKey(song: SongEntity): String =
        song.videoId?.takeIf { it.isNotBlank() } ?: song.id

    private fun resolvePriorityNextIndexLocked(currentIndex: Int): Int? {
        val nextIdx = currentIndex + 1
        if (nextIdx !in _songQueue.indices) return null
        val key = queueKey(_songQueue[nextIdx])
        return if (key in priorityQueuedKeys) nextIdx else null
    }

    private fun consumePriorityAtLocked(index: Int) {
        _songQueue.getOrNull(index)?.let { priorityQueuedKeys.remove(queueKey(it)) }
    }

    fun playQueueIndex(index: Int) {
        if (index in _songQueue.indices) {
            val target = _songQueue[index]
            val isOnline = !isLocalFilePath(target.path) && (
                           target.path.startsWith("http") ||
                           target.path.startsWith("online://") ||
                           (target.videoId != null && target.videoId.length == 11))
            val controller = mediaController
            val isMain = Looper.myLooper() == Looper.getMainLooper()
            val controllerItemCount = if (isMain) controller?.mediaItemCount ?: 0 else _songQueue.size
            if (isOnline || controller == null || controllerItemCount <= 1) {
                playOnlineQueueIndex(index)
                return
            }
        }
        runOnApplicationThread { controller ->
            if (index in 0 until controller.mediaItemCount) {
                controller.seekTo(index, C.TIME_UNSET)
                controller.play()
            }
        }
    }

    companion object {
        const val PREFS_NAME = "playback_preferences"
        const val KEY_REPEAT_MODE = "playback_repeat_mode"
        const val KEY_SHUFFLE_MODE = "playback_shuffle_mode"
        const val MAX_ONLINE_RETRIES = 3
        val RETRY_DELAYS_MS = longArrayOf(500L, 1500L, 3000L)

        internal fun computeMovedCurrentIndex(currentIndex: Int, fromIndex: Int, toIndex: Int): Int = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }

        internal fun computePlayNextTargetIndex(index: Int, activeIdx: Int, queueSize: Int): Int? {
            if (index !in 0 until queueSize || index == activeIdx) return null
            val desired = if (index < activeIdx) activeIdx else (activeIdx + 1)
            return desired.coerceIn(0, queueSize - 1)
        }

        /**
         * Computes the Spotify/YT Music "Add to Queue" insertion index:
         * places the new track at the end of the contiguous priority-queued block immediately
         * following [activeIdx], before the remaining playlist tracks.
         */
        internal fun computeAddToQueueInsertIndex(
            activeIdx: Int,
            queueKeys: List<String>,
            priorityKeys: Set<String>
        ): Int {
            if (queueKeys.isEmpty()) return 0
            var insertIdx = (activeIdx + 1).coerceIn(0, queueKeys.size)
            while (insertIdx < queueKeys.size && queueKeys[insertIdx] in priorityKeys) {
                insertIdx++
            }
            return insertIdx
        }
    }
}
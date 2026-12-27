package androidx.media3.session

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.google.common.util.concurrent.ImmediateFuture
import com.google.common.util.concurrent.ListenableFuture

class SessionToken(val context: Context, val componentName: ComponentName)

class MediaController : Player {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<Player.Listener>()
    private val queueLock = Any()
    private val queue = mutableListOf<MediaItem>()
    @Volatile private var currentIndex = 0
    @Volatile private var internalPlayWhenReady = false

    override var repeatMode: Int = Player.REPEAT_MODE_OFF
        set(value) {
            field = value
            listeners.forEach { it.onRepeatModeChanged(value) }
        }

    override var shuffleModeEnabled: Boolean = false
        set(value) {
            field = value
            listeners.forEach { it.onShuffleModeEnabledChanged(value) }
        }

    override var playWhenReady: Boolean
        get() = internalPlayWhenReady
        set(value) {
            internalPlayWhenReady = value
            if (value) play() else pause()
        }

    override val isPlaying: Boolean
        get() = com.example.myplayer.playback.DesktopAudioBackend.isPlaying()

    override val isConnected: Boolean = true
    override var playbackState: Int = Player.STATE_IDLE
        private set

    override val currentPosition: Long
        get() = com.example.myplayer.playback.DesktopAudioBackend.getPosition()

    override val duration: Long
        get() = com.example.myplayer.playback.DesktopAudioBackend.getDuration()

    override val mediaItemCount: Int
        get() = synchronized(queueLock) { queue.size }

    override val currentMediaItem: MediaItem?
        get() = synchronized(queueLock) { queue.getOrNull(currentIndex) }

    override val currentMediaItemIndex: Int
        get() = currentIndex

    override var volume: Float = 1.0f
        set(value) {
            field = value
            com.example.myplayer.playback.DesktopAudioBackend.setCrossfadeEnvelope(value)
        }

    override var playbackParameters: PlaybackParameters = PlaybackParameters()
        set(value) {
            // shortcut: VLC supports rate only — pitch is stored but not audible on desktop.
            field = value
            com.example.myplayer.playback.DesktopAudioBackend.setSpeed(value.speed)
        }

    init {
        com.example.myplayer.playback.DesktopAudioBackend.setOnCompletion {
            handleTrackCompletion()
        }
        com.example.myplayer.playback.DesktopAudioBackend.setOnPlayingChanged { playing ->
            listeners.forEach { it.onIsPlayingChanged(playing) }
        }
        com.example.myplayer.playback.DesktopAudioBackend.setOnError { msg ->
            listeners.forEach {
                it.onPlayerError(PlaybackException(msg, null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
            }
        }
    }

    private fun handleTrackCompletion() {
        if (repeatMode == Player.REPEAT_MODE_ONE) {
            seekTo(0L)
            play()
            return
        }
        val hasNext = hasNextMediaItem()
        val nonEmpty = synchronized(queueLock) { queue.isNotEmpty() }
        if (hasNext) {
            seekToNext()
        } else if (repeatMode == Player.REPEAT_MODE_ALL && nonEmpty) {
            synchronized(queueLock) { currentIndex = 0 }
            com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
            notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            play()
        } else {
            playbackState = Player.STATE_ENDED
            listeners.forEach { it.onPlaybackStateChanged(Player.STATE_ENDED) }
        }
    }

    private fun notifyMediaItemTransition(reason: Int) {
        listeners.forEach { it.onMediaItemTransition(currentMediaItem, reason) }
    }

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
    }

    override fun play() {
        val item = currentMediaItem ?: return
        internalPlayWhenReady = true
        val uri = item.localConfiguration?.uri?.toString() ?: item.mediaId
        com.example.myplayer.playback.DesktopAudioBackend.play(uri)
        playbackState = Player.STATE_READY
        val nowPlaying = com.example.myplayer.playback.DesktopAudioBackend.isPlaying()
        listeners.forEach {
            it.onPlaybackStateChanged(Player.STATE_READY)
            if (nowPlaying) {
                it.onIsPlayingChanged(true)
            }
        }
    }

    override fun pause() {
        internalPlayWhenReady = false
        com.example.myplayer.playback.DesktopAudioBackend.pause()
        listeners.forEach { it.onIsPlayingChanged(false) }
    }

    override fun prepare() {
        playbackState = Player.STATE_READY
        listeners.forEach { it.onPlaybackStateChanged(Player.STATE_READY) }
    }

    override fun stop() {
        com.example.myplayer.playback.DesktopAudioBackend.stop()
        playbackState = Player.STATE_IDLE
        listeners.forEach {
            it.onPlaybackStateChanged(Player.STATE_IDLE)
            it.onIsPlayingChanged(false)
        }
    }

    override fun release() {
        stop()
        com.example.myplayer.playback.DesktopAudioBackend.release()
    }

    override fun seekTo(positionMs: Long) {
        com.example.myplayer.playback.DesktopAudioBackend.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        val switched = synchronized(queueLock) {
            if (mediaItemIndex in queue.indices) {
                val changed = currentIndex != mediaItemIndex
                currentIndex = mediaItemIndex
                changed to true
            } else {
                false to false
            }
        }
        if (!switched.second) return
        val startPos = if (positionMs > 0L) positionMs else 0L
        if (switched.first) {
            com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
            if (startPos > 0L) {
                com.example.myplayer.playback.DesktopAudioBackend.pendingStartPositionMs = startPos
            }
            notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            if (internalPlayWhenReady) play()
        } else {
            com.example.myplayer.playback.DesktopAudioBackend.seekTo(startPos)
            if (internalPlayWhenReady && !isPlaying) play()
        }
    }

    override fun seekToNext() {
        val nextIdx = synchronized(queueLock) {
            when {
                shuffleModeEnabled && queue.size > 1 -> {
                    queue.indices.filter { it != currentIndex }.randomOrNull()
                }
                currentIndex + 1 < queue.size -> currentIndex + 1
                else -> null
            }
        }
        if (nextIdx != null) {
            synchronized(queueLock) { currentIndex = nextIdx }
            com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
            notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            play()
        }
    }

    override fun seekToNextMediaItem() = seekToNext()

    override fun seekToPrevious() {
        val prevIdx = synchronized(queueLock) {
            if (currentIndex > 0) currentIndex - 1 else null
        }
        if (prevIdx != null) {
            synchronized(queueLock) { currentIndex = prevIdx }
            com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
            notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            play()
        } else {
            seekTo(0L)
        }
    }

    override fun seekToPreviousMediaItem() = seekToPrevious()

    override fun setMediaItem(item: MediaItem) {
        synchronized(queueLock) {
            queue.clear()
            queue.add(item)
            currentIndex = 0
        }
        com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
        notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
    }

    override fun setMediaItem(item: MediaItem, startPositionMs: Long) {
        setMediaItem(item)
        if (startPositionMs > 0L) {
            com.example.myplayer.playback.DesktopAudioBackend.pendingStartPositionMs = startPositionMs
        }
    }

    override fun setMediaItem(item: MediaItem, resetPosition: Boolean) {
        setMediaItem(item)
        if (resetPosition) {
            com.example.myplayer.playback.DesktopAudioBackend.pendingStartPositionMs = 0L
        }
    }

    override fun setMediaItems(items: List<MediaItem>) {
        synchronized(queueLock) {
            queue.clear()
            queue.addAll(items)
            currentIndex = 0
        }
        com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
        notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
    }

    override fun setMediaItems(items: List<MediaItem>, resetPosition: Boolean) {
        setMediaItems(items)
        if (resetPosition) {
            com.example.myplayer.playback.DesktopAudioBackend.pendingStartPositionMs = 0L
        }
    }

    override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        synchronized(queueLock) {
            queue.clear()
            queue.addAll(items)
            currentIndex = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        }
        com.example.myplayer.playback.DesktopAudioBackend.prepareForTrackSwitch()
        if (startPositionMs > 0L) {
            com.example.myplayer.playback.DesktopAudioBackend.pendingStartPositionMs = startPositionMs
        }
        notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
    }

    override fun replaceMediaItem(index: Int, item: MediaItem) {
        val shouldNotify = synchronized(queueLock) {
            if (index in queue.indices) {
                queue[index] = item
                index == currentIndex
            } else false
        }
        if (shouldNotify) {
            notifyMediaItemTransition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        }
    }

    override fun getMediaItemAt(index: Int): MediaItem? = synchronized(queueLock) { queue.getOrNull(index) }

    override fun addMediaItem(item: MediaItem) {
        synchronized(queueLock) { queue.add(item) }
    }

    override fun addMediaItem(index: Int, item: MediaItem) {
        synchronized(queueLock) {
            if (index in 0..queue.size) {
                val hadItems = queue.isNotEmpty()
                queue.add(index, item)
                if (hadItems && index <= currentIndex) {
                    currentIndex = (currentIndex + 1).coerceAtMost(queue.size - 1)
                }
            }
        }
    }

    override fun removeMediaItem(index: Int) {
        synchronized(queueLock) {
            if (index in queue.indices) {
                queue.removeAt(index)
                if (index < currentIndex) {
                    currentIndex = (currentIndex - 1).coerceAtLeast(0)
                } else if (currentIndex >= queue.size) {
                    currentIndex = (queue.size - 1).coerceAtLeast(0)
                }
            }
        }
    }

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        synchronized(queueLock) {
            val safeFrom = fromIndex.coerceIn(0, queue.size)
            val safeTo = toIndex.coerceIn(safeFrom, queue.size)
            val count = safeTo - safeFrom
            if (count <= 0) return
            queue.subList(safeFrom, safeTo).clear()
            currentIndex = when {
                queue.isEmpty() -> 0
                currentIndex >= safeTo -> (currentIndex - count).coerceAtLeast(0)
                currentIndex >= safeFrom -> safeFrom.coerceAtMost(queue.size - 1)
                else -> currentIndex
            }
        }
    }

    override fun moveMediaItem(currentIndex: Int, newIndex: Int) {
        synchronized(queueLock) {
            if (currentIndex !in queue.indices || newIndex !in queue.indices || currentIndex == newIndex) return
            val item = queue.removeAt(currentIndex)
            queue.add(newIndex, item)
            this.currentIndex = when {
                this.currentIndex == currentIndex -> newIndex
                currentIndex < this.currentIndex && newIndex >= this.currentIndex -> this.currentIndex - 1
                currentIndex > this.currentIndex && newIndex <= this.currentIndex -> this.currentIndex + 1
                else -> this.currentIndex
            }
        }
    }

    override fun clearMediaItems() {
        synchronized(queueLock) {
            queue.clear()
            currentIndex = 0
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        playbackParameters = PlaybackParameters(speed, playbackParameters.pitch)
    }

    override fun hasNextMediaItem(): Boolean = synchronized(queueLock) {
        if (shuffleModeEnabled && queue.size > 1) true else currentIndex + 1 < queue.size
    }

    override fun hasPreviousMediaItem(): Boolean = synchronized(queueLock) { currentIndex > 0 }

    override fun getAvailableCommands(): Player.Commands = Player.Commands()
    override fun isCommandAvailable(command: Int): Boolean = true

    interface Listener {
        fun onDisconnected(controller: MediaController) {}
    }

    companion object {
        private var sharedController: MediaController? = null
        fun getShared(): MediaController {
            return sharedController ?: MediaController().also { sharedController = it }
        }
    }

    class Builder(private val context: Context, private val token: SessionToken) {
        fun setApplicationLooper(looper: android.os.Looper): Builder = this
        fun setListener(listener: Listener): Builder = this
        fun buildAsync(): ListenableFuture<MediaController> {
            return ImmediateFuture(getShared())
        }
    }
}

open class MediaSessionService : android.app.Service() {
    open fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = null
    open fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {}
}

class MediaSession {
    val player: Player = object : Player {}

    class Builder(val context: Context, val player: Player) {
        fun setCallback(callback: Callback): Builder = this
        fun build(): MediaSession = MediaSession()
    }

    class SessionCommands {
        fun buildUpon(): SessionCommands = this
        fun add(command: Any?): SessionCommands = this
        fun build(): SessionCommands = this
    }

    class ConnectionResult(
        val availableSessionCommands: SessionCommands = SessionCommands(),
        val availablePlayerCommands: Player.Commands = Player.Commands()
    ) {
        companion object {
            fun accept(availableSessionCommands: SessionCommands, availablePlayerCommands: Player.Commands): ConnectionResult =
                ConnectionResult(availableSessionCommands, availablePlayerCommands)
        }
    }

    interface Callback {
        fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult =
            ConnectionResult(SessionCommands(), Player.Commands())

        fun onPlaybackResumption(
            session: MediaSession,
            controller: ControllerInfo
        ): ListenableFuture<MediaItemsWithStartPosition> =
            ImmediateFuture(MediaItemsWithStartPosition(emptyList(), 0, 0L))
    }

    class ControllerInfo

    class MediaItemsWithStartPosition(
        val mediaItems: List<MediaItem>,
        val startIndex: Int,
        val startPositionMs: Long
    )

    fun release() {}
}
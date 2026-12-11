package com.example.myplayer.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pure unit-testable state machine preventing spurious auto-pause/auto-resume loops.
 */
class ZeroVolumeGate {
    enum class Action { NONE, PAUSE, RESUME }

    private var lastIsZero: Boolean? = null
    var pausedByZeroVolume: Boolean = false
        private set

    fun onVolumeSample(
        volume: Int,
        isMuted: Boolean,
        isPlaying: Boolean,
        isCasting: Boolean
    ): Action {
        val nowZero = volume <= 0 || isMuted
        val prevZero = lastIsZero
        lastIsZero = nowZero

        if (prevZero == null) return Action.NONE
        if (isCasting) {
            if (!nowZero) pausedByZeroVolume = false
            return Action.NONE
        }
        if (!prevZero && nowZero) {
            return if (isPlaying) {
                pausedByZeroVolume = true
                Action.PAUSE
            } else {
                Action.NONE
            }
        }
        if (prevZero && !nowZero && pausedByZeroVolume) {
            pausedByZeroVolume = false
            return if (!isPlaying) Action.RESUME else Action.NONE
        }
        return Action.NONE
    }

    fun onManualAction() {
        pausedByZeroVolume = false
    }

    fun reset() {
        lastIsZero = null
        pausedByZeroVolume = false
    }
}

/**
 * Monitors player volume (and Windows mixer level/mute state) so muting / dropping volume to 0
 * auto-pauses playback and raising volume restores playback (with >= 10% audible floor).
 */
class ZeroVolumePlaybackObserver(
    private val isPlayingProvider: () -> Boolean,
    private val isCastingProvider: () -> Boolean,
    private val playerVolumeProvider: () -> Float,
    private val onAutoPause: () -> Unit,
    private val onAutoResume: () -> Unit,
    private val onEnsureMinPlayerVolume: (Float) -> Unit
) {
    private val gate = ZeroVolumeGate()
    private var watchJob: Job? = null

    @Volatile
    var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) gate.reset()
        }

    fun start(scope: CoroutineScope) {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            while (isActive) {
                if (enabled) {
                    val volPercent = (playerVolumeProvider().coerceIn(0f, 1f) * 100f).toInt()
                    val muted = volPercent <= 0
                    when (gate.onVolumeSample(volPercent, muted, isPlayingProvider(), isCastingProvider())) {
                        ZeroVolumeGate.Action.PAUSE -> onAutoPause()
                        ZeroVolumeGate.Action.RESUME -> {
                            val current = playerVolumeProvider()
                            if (current < 0.10f) onEnsureMinPlayerVolume(0.10f)
                            onAutoResume()
                        }
                        ZeroVolumeGate.Action.NONE -> {}
                    }
                }
                delay(300L)
            }
        }
    }

    fun onPlayerVolumeAdjusted(volume: Float) {
        if (!enabled) return
        val volPercent = (volume.coerceIn(0f, 1f) * 100f).toInt()
        when (gate.onVolumeSample(volPercent, volPercent <= 0, isPlayingProvider(), isCastingProvider())) {
            ZeroVolumeGate.Action.PAUSE -> onAutoPause()
            ZeroVolumeGate.Action.RESUME -> {
                if (volume < 0.10f) onEnsureMinPlayerVolume(0.10f)
                onAutoResume()
            }
            ZeroVolumeGate.Action.NONE -> {}
        }
    }

    fun onManualAction() {
        gate.onManualAction()
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
        gate.reset()
    }
}

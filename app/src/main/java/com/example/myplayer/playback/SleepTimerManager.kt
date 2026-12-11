package com.example.myplayer.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos

/**
 * Pure schedule-window evaluator for Daily / Weekdays / Weekends sleep timers.
 */
object SleepTimerScheduleEvaluator {
    fun isDayMatching(dayOfWeek: DayOfWeek, mode: String): Boolean = when (mode.lowercase()) {
        "weekdays" -> dayOfWeek in DayOfWeek.MONDAY..DayOfWeek.FRIDAY
        "weekends" -> dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY
        else -> true
    }

    fun isWithinScheduleWindow(
        nowTime: LocalTime,
        dayOfWeek: DayOfWeek,
        mode: String,
        startHHmm: String
    ): Boolean {
        val parts = startHHmm.trim().split(":")
        val startHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: return false
        val startMinute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val startMinOfDay = startHour * 60 + startMinute
        val nowMinOfDay = nowTime.hour * 60 + nowTime.minute
        val windowMin = 360

        val elapsed = (nowMinOfDay - startMinOfDay + 1440) % 1440
        if (elapsed >= windowMin) return false

        val effectiveDay = if (nowMinOfDay < startMinOfDay) dayOfWeek.minus(1) else dayOfWeek
        return isDayMatching(effectiveDay, mode)
    }

    fun computeFadeGain(remainingMs: Long, fadeWindowMs: Long): Float {
        if (fadeWindowMs <= 0L || remainingMs >= fadeWindowMs) return 1f
        if (remainingMs <= 0L) return 0f
        val elapsedFraction = 1f - (remainingMs.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f)
        val c = cos(elapsedFraction * (PI / 2.0)).toFloat()
        return (c * c).coerceIn(0f, 1f)
    }
}

@Singleton
class SleepTimerManager @Inject constructor() {
    companion object {
        private const val FADE_TICK_MS = 200L
    }

    private val _sleepTimerRemainingSeconds = MutableStateFlow(-1L)
    val sleepTimerRemainingSeconds: StateFlow<Long> = _sleepTimerRemainingSeconds.asStateFlow()

    private val _pauseWhenSongEnd = MutableStateFlow(false)
    val pauseWhenSongEnd: StateFlow<Boolean> = _pauseWhenSongEnd.asStateFlow()

    @Volatile
    var isFading: Boolean = false
        private set

    private var sleepTimerJob: Job? = null
    private var stopAfterSongOnTimeout: Boolean = false
    private var fadeOutSecondsOnTimeout: Int = 45
    private var activeFadeCallback: ((Float) -> Unit)? = null
    private var activeTimerEndCallback: (() -> Unit)? = null
    private var lastAutoArmedDate: LocalDate? = null

    fun startSleepTimer(scope: CoroutineScope, minutes: Int, onTimerEnd: () -> Unit) {
        startSleepTimer(
            scope = scope,
            minutes = minutes,
            fadeOutSeconds = 45,
            stopAfterCurrentSong = false,
            onFadeGainChanged = {},
            onTimerEnd = onTimerEnd
        )
    }

    fun startSleepTimer(
        scope: CoroutineScope,
        minutes: Int,
        fadeOutSeconds: Int,
        stopAfterCurrentSong: Boolean,
        onFadeGainChanged: (Float) -> Unit,
        onTimerEnd: () -> Unit
    ) {
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        sleepTimerJob?.cancel()
        stopAfterSongOnTimeout = stopAfterCurrentSong
        fadeOutSecondsOnTimeout = fadeOutSeconds.coerceIn(0, 60)
        activeFadeCallback = onFadeGainChanged
        activeTimerEndCallback = onTimerEnd
        _pauseWhenSongEnd.value = false
        isFading = false
        onFadeGainChanged(1.0f)

        val totalMs = minutes * 60_000L
        val fadeWindowMs = fadeOutSecondsOnTimeout * 1000L
        _sleepTimerRemainingSeconds.value = minutes * 60L

        sleepTimerJob = scope.launch {
            val endAtMs = System.currentTimeMillis() + totalMs
            while (isActive) {
                val remainingMs = (endAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
                _sleepTimerRemainingSeconds.value = (remainingMs + 999L) / 1000L

                if (remainingMs <= 0L) break

                if (!stopAfterSongOnTimeout && fadeWindowMs > 0L && remainingMs <= fadeWindowMs) {
                    isFading = true
                    onFadeGainChanged(SleepTimerScheduleEvaluator.computeFadeGain(remainingMs, fadeWindowMs))
                } else {
                    isFading = false
                    onFadeGainChanged(1.0f)
                }

                delay(FADE_TICK_MS)
            }

            if (!isActive) return@launch

            if (stopAfterSongOnTimeout) {
                _sleepTimerRemainingSeconds.value = -1L
                _pauseWhenSongEnd.value = true
                onFadeGainChanged(1.0f)
            } else {
                completeTimerShutdown()
            }
        }
    }

    fun startEndOfTrackTimer(
        fadeOutSeconds: Int = 0,
        onFadeGainChanged: (Float) -> Unit,
        onTimerEnd: () -> Unit
    ) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        stopAfterSongOnTimeout = false
        fadeOutSecondsOnTimeout = fadeOutSeconds.coerceIn(0, 60)
        activeFadeCallback = onFadeGainChanged
        activeTimerEndCallback = onTimerEnd
        _sleepTimerRemainingSeconds.value = -1L
        _pauseWhenSongEnd.value = true
        isFading = false
        onFadeGainChanged(1.0f)
    }

    fun notifySongTransitionOrEnded(scope: CoroutineScope): Boolean {
        if (!_pauseWhenSongEnd.value) return false
        _pauseWhenSongEnd.value = false

        val fadeMs = fadeOutSecondsOnTimeout.coerceAtMost(8) * 1000L
        if (fadeMs <= 0L) {
            completeTimerShutdown()
            return true
        }

        val endCb = activeTimerEndCallback
        val fadeCb = activeFadeCallback
        sleepTimerJob?.cancel()
        sleepTimerJob = scope.launch {
            isFading = true
            val startMs = System.currentTimeMillis()
            while (isActive) {
                val elapsed = System.currentTimeMillis() - startMs
                val remaining = (fadeMs - elapsed).coerceAtLeast(0L)
                fadeCb?.invoke(SleepTimerScheduleEvaluator.computeFadeGain(remaining, fadeMs))
                if (remaining <= 0L) break
                delay(FADE_TICK_MS)
            }
            if (isActive) {
                runCatching { endCb?.invoke() }
                isFading = false
                fadeCb?.invoke(1.0f)
            }
        }
        return true
    }

    fun tryArmScheduledTimer(
        scope: CoroutineScope,
        scheduleEnabled: Boolean,
        mode: String,
        startHHmm: String,
        durationMinutes: Int,
        fadeOutSeconds: Int,
        stopAfterCurrentSong: Boolean,
        onFadeGainChanged: (Float) -> Unit,
        onTimerEnd: () -> Unit
    ) {
        if (!scheduleEnabled) return
        if (_sleepTimerRemainingSeconds.value > 0L || _pauseWhenSongEnd.value) return
        val today = LocalDate.now()
        if (lastAutoArmedDate == today) return

        val now = LocalTime.now()
        if (SleepTimerScheduleEvaluator.isWithinScheduleWindow(now, today.dayOfWeek, mode, startHHmm)) {
            lastAutoArmedDate = today
            startSleepTimer(
                scope = scope,
                minutes = durationMinutes.coerceIn(5, 180),
                fadeOutSeconds = fadeOutSeconds,
                stopAfterCurrentSong = stopAfterCurrentSong,
                onFadeGainChanged = onFadeGainChanged,
                onTimerEnd = onTimerEnd
            )
        }
    }

    private fun completeTimerShutdown() {
        isFading = false
        _pauseWhenSongEnd.value = false
        _sleepTimerRemainingSeconds.value = -1L
        runCatching { activeTimerEndCallback?.invoke() }
        activeFadeCallback?.invoke(1.0f)
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        isFading = false
        stopAfterSongOnTimeout = false
        _pauseWhenSongEnd.value = false
        _sleepTimerRemainingSeconds.value = -1L
        activeFadeCallback?.invoke(1.0f)
    }
}

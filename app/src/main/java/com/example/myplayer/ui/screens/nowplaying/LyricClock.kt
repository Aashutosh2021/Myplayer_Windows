package com.example.myplayer.ui.screens.nowplaying

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Steered lyric playhead clock ported from BitChord-PC (`app/src/lyrics/clock.ts`).
 *
 * The clock runs on its own animation frames and is *steered* by player readings rather
 * than snapped to them, eliminating lyric jitter, stutter, and back-and-forth jumps:
 *  1. Readings are dated by when they were sampled, not when they were observed.
 *  2. Nothing except an explicit [jumpTo] (or large discontinuity) moves words backward.
 *  3. Readings steer smoothly at most 25% faster or 50% slower until caught up.
 */
class LyricClock(startMs: Double = 0.0) {

    /** Current displayed lyric position in song milliseconds. */
    var displayedMs: Double = startMs
        private set

    /** Currently learned playback rate (1.0 = normal speed). */
    var rate: Double = 1.0
        private set

    /** True once the sliding history window spans at least [MIN_RATE_SPAN_MS]. */
    var rateSettled: Boolean = false
        private set

    private var lastNowMs: Double = Double.NaN
    private var lastReportMs: Long = Long.MIN_VALUE
    private var lastSampledAtMs: Double = Double.NaN
    private var heldAtMs: Double = Double.NEGATIVE_INFINITY
    private var lastDiscontinuity: Int? = null
    private var jumpPending: Boolean = false

    private var anchorAtMs: Double = Double.NaN
    private var anchorMs: Double = startMs

    private val historyAt = ArrayDeque<Double>(HISTORY)
    private val historyMs = ArrayDeque<Double>(HISTORY)

    private var suspectAtMs: Double = Double.NaN
    private var suspectMs: Double = 0.0
    private var rejections: Int = 0

    private var glideStartMs: Double = Double.NaN
    private var glideOffsetMs: Double = 0.0
    private var glideIsExplicitJump: Boolean = false

    /** Fully resets clock state, learned playback rate, and history. */
    fun reset(startMs: Double = 0.0) {
        displayedMs = startMs
        rate = 1.0
        rateSettled = false
        lastNowMs = Double.NaN
        lastReportMs = Long.MIN_VALUE
        lastSampledAtMs = Double.NaN
        heldAtMs = Double.NEGATIVE_INFINITY
        lastDiscontinuity = null
        jumpPending = false
        anchorAtMs = Double.NaN
        anchorMs = startMs
        historyAt.clear()
        historyMs.clear()
        clearSuspect()
        glideStartMs = Double.NaN
        glideOffsetMs = 0.0
        glideIsExplicitJump = false
    }

    /** Forget the active frame run while preserving learned playback rate history. */
    fun restart() {
        lastNowMs = Double.NaN
        jumpPending = false
        glideStartMs = Double.NaN
        glideIsExplicitJump = false
        clearSuspect()
    }

    /** Playback is paused or idle: settle directly on [posMs] as of [nowMs]. */
    fun hold(posMs: Long, nowMs: Long = defaultNowMs()) {
        restart()
        val p = posMs.toDouble()
        displayedMs = p
        anchorAtMs = nowMs.toDouble()
        anchorMs = p
        heldAtMs = nowMs.toDouble()
        lastReportMs = posMs
        lastSampledAtMs = nowMs.toDouble()
    }

    /**
     * Explicit seek to [posMs] at monotonic time [nowMs].
     * Smoothly glides via cubic smoothstep over [GLIDE_MS] when `|offset| <= GLIDE_MAX_MS`,
     * and snaps outright for larger jumps.
     */
    fun jumpTo(posMs: Long, nowMs: Long = defaultNowMs()) {
        val now = nowMs.toDouble()
        val target = posMs.toDouble()
        clearSuspect()
        anchor(now, target, continues = false)
        lastNowMs = now
        lastReportMs = posMs
        lastSampledAtMs = now
        val offset = displayedMs - target
        if (abs(offset) > GLIDE_MAX_MS) {
            displayedMs = target
            glideStartMs = Double.NaN
            glideOffsetMs = 0.0
            glideIsExplicitJump = false
        } else {
            startGlide(now, offset, explicitJump = true)
        }
    }

    /**
     * Feeds a player position reading [reportedMs] sampled at [sampledAtMs], observed at [nowMs].
     * Applies outlier rejection with 2-reading suspect agreement and updates the learned rate.
     */
    fun ingest(
        reportedMs: Long,
        sampledAtMs: Long = defaultNowMs(),
        nowMs: Long = defaultNowMs()
    ) {
        val now = nowMs.toDouble()
        val sampled = sampledAtMs.toDouble()
        val isNew = reportedMs != lastReportMs || (!sampled.isNaN() && sampled != lastSampledAtMs)
        if (!isNew && !anchorAtMs.isNaN()) return

        lastReportMs = reportedMs
        lastSampledAtMs = sampled

        val takenAt = if (sampled.isNaN() || sampled <= heldAtMs) now else min(sampled, now)
        if (anchorAtMs.isNaN() || lastNowMs.isNaN()) {
            anchor(takenAt, reportedMs.toDouble(), continues = false)
            if (lastNowMs.isNaN()) {
                lastNowMs = now
                displayedMs = targetAt(now)
            }
            return
        }

        if (takenAt < anchorAtMs) return
        take(takenAt, reportedMs.toDouble())
    }

    /**
     * Advances the steered playhead to [nowMs] and returns the displayed position in ms.
     * Never moves backward except during an explicit [jumpTo] glide/snap.
     */
    fun advance(nowMs: Long = defaultNowMs()): Double {
        val now = nowMs.toDouble()
        if (anchorAtMs.isNaN()) return displayedMs
        if (lastNowMs.isNaN()) {
            lastNowMs = now
            return displayedMs
        }

        val dt = max(0.0, now - lastNowMs)
        lastNowMs = now
        if (dt <= 0.0) return displayedMs

        advanceInternal(now, dt)
        return displayedMs
    }

    /**
     * Combined frame update matching BitChord-PC's `LyricClock.frame(...)` signature.
     * [discontinuity] increments whenever playback jumps explicitly.
     */
    fun frame(
        nowMs: Long,
        reportedMs: Long,
        sampledAtMs: Double = nowMs.toDouble(),
        discontinuity: Int = 0
    ): Long {
        val now = nowMs.toDouble()
        val firstOfRun = lastNowMs.isNaN()
        if (discontinuity != lastDiscontinuity) {
            if (lastDiscontinuity != null && !firstOfRun) jumpPending = true
            lastDiscontinuity = discontinuity
        }

        val isNew = reportedMs != lastReportMs || (!sampledAtMs.isNaN() && sampledAtMs != lastSampledAtMs)
        lastReportMs = reportedMs
        lastSampledAtMs = sampledAtMs

        if (firstOfRun) {
            lastNowMs = now
            val takenAt = if (sampledAtMs.isNaN() || sampledAtMs <= heldAtMs) now else min(sampledAtMs, now)
            anchor(takenAt, reportedMs.toDouble(), continues = false)
            displayedMs = targetAt(now)
            return displayedMs.toLong()
        }

        val dt = max(0.0, now - lastNowMs)
        lastNowMs = now
        advanceInternal(now, dt)

        if (isNew) {
            val takenAt = if (sampledAtMs.isNaN()) now else min(sampledAtMs, now)
            if (jumpPending) {
                jumpPending = false
                jumpTo(reportedMs, nowMs)
            } else if (takenAt >= anchorAtMs) {
                take(takenAt, reportedMs.toDouble())
            }
        }
        return displayedMs.toLong()
    }

    private fun take(takenAt: Double, reportedMs: Double) {
        val elapsed = takenAt - anchorAtMs
        if (abs(reportedMs - (anchorMs + elapsed * rate)) <= tolerance(elapsed)) {
            clearSuspect()
            anchor(takenAt, reportedMs, continues = true)
            return
        }

        val sinceSuspect = takenAt - suspectAtMs
        val agrees = !suspectAtMs.isNaN() &&
            sinceSuspect >= 0.0 &&
            abs(reportedMs - (suspectMs + sinceSuspect * rate)) <= tolerance(sinceSuspect)
        rejections++
        if (agrees) {
            val firstAt = suspectAtMs
            val first = suspectMs
            clearSuspect()
            anchor(firstAt, first, continues = false)
            anchor(takenAt, reportedMs, continues = true)
        } else if (rejections > MAX_REJECTIONS) {
            clearSuspect()
            anchor(takenAt, reportedMs, continues = false)
        } else {
            suspectAtMs = takenAt
            suspectMs = reportedMs
        }
    }

    private fun tolerance(elapsedMs: Double): Double =
        OUTLIER_MS + abs(elapsedMs) * (if (rateSettled) RATE_SLACK else UNSETTLED_RATE_SLACK)

    private fun anchor(atMs: Double, positionMs: Double, continues: Boolean) {
        anchorAtMs = atMs
        anchorMs = positionMs
        if (!continues) {
            historyAt.clear()
            historyMs.clear()
        }
        if (historyAt.size == HISTORY) {
            historyAt.removeFirst()
            historyMs.removeFirst()
        }
        historyAt.addLast(atMs)
        historyMs.addLast(anchorMs)
        learnRate()
    }

    private fun learnRate() {
        val newest = historyAt.size - 1
        if (newest < 1) return
        var oldest = 0
        while (oldest < newest && historyAt[newest] - historyAt[oldest] > RATE_WINDOW_MS) {
            oldest++
        }
        val span = historyAt[newest] - historyAt[oldest]
        if (span >= MIN_RATE_SPAN_MS) {
            rate = ((historyMs[newest] - historyMs[oldest]) / span).coerceIn(MIN_RATE, MAX_RATE)
            rateSettled = true
            return
        }
        val pairSpan = historyAt[newest] - historyAt[newest - 1]
        if (!rateSettled && pairSpan >= MIN_PAIR_SPAN_MS) {
            val measured = ((historyMs[newest] - historyMs[newest - 1]) / pairSpan).coerceIn(MIN_RATE, MAX_RATE)
            rate += (measured - rate) * PAIR_LEARNING
        }
    }

    private fun clearSuspect() {
        suspectAtMs = Double.NaN
        suspectMs = 0.0
        rejections = 0
    }

    private fun advanceInternal(nowMs: Double, dt: Double) {
        val target = targetAt(nowMs)
        val step = dt * rate
        val error = target - (displayedMs + step)

        if (!glideStartMs.isNaN()) {
            val progress = (nowMs - glideStartMs) / GLIDE_MS
            if (progress >= 1.0) {
                displayedMs = if (glideIsExplicitJump) target else max(displayedMs, target)
                glideStartMs = Double.NaN
                glideOffsetMs = 0.0
                glideIsExplicitJump = false
            } else {
                val next = target + glideOffsetMs * (1.0 - smoothstep(progress))
                displayedMs = if (glideIsExplicitJump) next else max(displayedMs, next)
            }
        } else if (error >= LOST_MS) {
            displayedMs = target
        } else if (error <= -LOST_MS) {
            // Only snap backward on massive clock drift; normal jitter never moves backward.
            displayedMs = target
        } else if (error >= GLIDE_FROM_MS) {
            startGlide(nowMs - dt, displayedMs - (target - step), explicitJump = false)
            val next = target + glideOffsetMs * (1.0 - smoothstep(dt / GLIDE_MS))
            displayedMs = max(displayedMs, next)
        } else {
            val closing = error * (dt / (dt + CORRECTION_MS))
            val delta = step + closing.coerceIn(-MAX_SLOW * step, MAX_SLEW * step)
            displayedMs += max(0.0, delta)
        }
    }

    private fun startGlide(startMs: Double, offsetMs: Double, explicitJump: Boolean) {
        glideStartMs = startMs
        glideOffsetMs = offsetMs
        glideIsExplicitJump = explicitJump
    }

    private fun targetAt(atMs: Double): Double = anchorMs + (atMs - anchorAtMs) * rate

    companion object {
        const val OUTLIER_MS = 250.0
        const val RATE_SLACK = 0.2
        const val UNSETTLED_RATE_SLACK = 0.75
        const val MAX_REJECTIONS = 2
        const val MIN_RATE_SPAN_MS = 900.0
        const val RATE_WINDOW_MS = 4000.0
        const val HISTORY = 16
        const val MIN_PAIR_SPAN_MS = 300.0
        const val PAIR_LEARNING = 0.5
        const val MIN_RATE = 0.25
        const val MAX_RATE = 4.0
        const val CORRECTION_MS = 600.0
        const val MAX_SLEW = 0.25
        const val MAX_SLOW = 0.5
        const val GLIDE_FROM_MS = 300.0
        const val GLIDE_MS = 260.0
        const val GLIDE_MAX_MS = 2000.0
        const val LOST_MS = 3000.0

        fun defaultNowMs(): Long = System.nanoTime() / 1_000_000L

        internal fun smoothstep(fraction: Double): Double {
            val t = fraction.coerceIn(0.0, 1.0)
            return t * t * (3.0 - 2.0 * t)
        }
    }
}

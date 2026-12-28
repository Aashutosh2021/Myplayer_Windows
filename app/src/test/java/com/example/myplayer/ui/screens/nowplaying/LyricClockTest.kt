package com.example.myplayer.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LyricClockTest {

    private class SeededRandom(seed: Long) {
        private var state = seed and 0xFFFF_FFFFL
        fun nextDouble(): Double {
            state = (state * 1664525L + 1013904223L) and 0xFFFF_FFFFL
            return state.toDouble() / (1L shl 32).toDouble()
        }
    }

    private data class InFlightReading(val arrivesMs: Double, val readingMs: Long, val sampledAtMs: Double)

    private class SimulatedPlayback(
        val startMs: Long = 44_500L,
        val rate: Double = 1.0,
        val maxDelayMs: Double = 800.0,
        val stamped: Boolean = true,
        seed: Long = 7L
    ) {
        var reportMs: Long = startMs
        var sampledAtMs: Double = if (stamped) 0.0 else Double.NaN
        private var nextPollMs = 0.0
        private val inFlight = mutableListOf<InFlightReading>()
        private val random = SeededRandom(seed)

        fun trueAt(nowMs: Double): Double = startMs + nowMs * rate

        fun deliver(nowMs: Double) {
            while (nextPollMs <= nowMs) {
                inFlight += InFlightReading(
                    arrivesMs = nextPollMs + random.nextDouble() * maxDelayMs,
                    readingMs = trueAt(nextPollMs).toLong(),
                    sampledAtMs = nextPollMs
                )
                nextPollMs += 500.0
            }
            inFlight.sortBy { it.arrivesMs }
            while (inFlight.isNotEmpty() && inFlight.first().arrivesMs <= nowMs) {
                val next = inFlight.removeAt(0)
                reportMs = next.readingMs
                if (stamped) sampledAtMs = next.sampledAtMs
            }
        }
    }

    private fun runSimulation(
        playback: SimulatedPlayback,
        seconds: Int,
        maxStallMs: Double = 0.0,
        seed: Long = 11L
    ): Triple<List<Long>, List<Long>, List<Double>> {
        val random = SeededRandom(seed)
        val clock = LyricClock(playback.startMs.toDouble())
        val frames = mutableListOf<Long>()
        val shown = mutableListOf<Long>()
        val truth = mutableListOf<Double>()
        var now = 0.0
        val frameMs = 1000.0 / 60.0
        while (now <= seconds * 1000.0) {
            playback.deliver(now)
            val nowLong = now.toLong()
            frames += nowLong
            shown += clock.frame(nowLong, playback.reportMs, playback.sampledAtMs, 0)
            truth += playback.trueAt(now)
            now += frameMs
            if (maxStallMs > 0.0 && random.nextDouble() < 0.02) {
                now += random.nextDouble() * maxStallMs
            }
        }
        return Triple(frames, shown, truth)
    }

    @Test
    fun monotonicNonBackwardUnderJitteredPolls() {
        for (seed in listOf(7L, 19L, 42L, 101L, 2024L)) {
            val (frames, shown, truth) = runSimulation(
                playback = SimulatedPlayback(startMs = 44_500L, rate = 1.0, maxDelayMs = 800.0, stamped = true, seed = seed),
                seconds = 60,
                maxStallMs = 600.0,
                seed = seed + 4L
            )
            for (i in 1 until shown.size) {
                assertTrue(
                    "seed=$seed moved backward at ${frames[i]}ms: ${shown[i]} < ${shown[i - 1]}",
                    shown[i] >= shown[i - 1]
                )
            }
            for (i in frames.indices) {
                if (frames[i] >= 2500L) {
                    assertTrue(
                        "seed=$seed drifted too far at ${frames[i]}ms: shown=${shown[i]} truth=${truth[i]}",
                        abs(shown[i] - truth[i]) < 80.0
                    )
                }
            }
        }
    }

    @Test
    fun monotonicOnUnstampedJitteredReadings() {
        val (frames, shown, _) = runSimulation(
            playback = SimulatedPlayback(startMs = 12_000L, rate = 1.0, maxDelayMs = 800.0, stamped = false, seed = 9L),
            seconds = 45,
            maxStallMs = 400.0,
            seed = 13L
        )
        for (i in 1 until shown.size) {
            assertTrue(
                "unstamped moved backward at ${frames[i]}ms: ${shown[i]} < ${shown[i - 1]}",
                shown[i] >= shown[i - 1]
            )
        }
    }

    @Test
    fun outlierRejectionAndTwoReadingAgreement() {
        val clock = LyricClock(10_000.0)
        clock.hold(10_000L, nowMs = 0L)
        clock.ingest(10_000L, sampledAtMs = 0L, nowMs = 0L)
        clock.ingest(10_500L, sampledAtMs = 500L, nowMs = 500L)
        clock.advance(500L)

        // Single bogus spike reading (+1200ms off) must be rejected and NOT pull displayedMs away.
        clock.ingest(11_900L, sampledAtMs = 700L, nowMs = 700L)
        val afterSpike = clock.advance(700L)
        assertTrue("Single outlier should be rejected, got $afterSpike", abs(afterSpike - 10_700.0) < 120.0)

        // Second reading agreeing with the suspect (+1200ms offset sustained) is accepted.
        clock.ingest(12_400L, sampledAtMs = 1_200L, nowMs = 1_200L)
        val afterConfirm = clock.advance(1_200L)
        // Steers smoothly forward toward 12,400ms (starts gliding since err >= 300ms).
        assertTrue("Should advance toward confirmed reading, got $afterConfirm", afterConfirm > 10_700.0)
        val afterGlide = clock.advance(1_500L)
        assertTrue("Should settle near confirmed reading after glide, got $afterGlide", abs(afterGlide - 12_700.0) < 120.0)
    }

    @Test
    fun learnsFasterPlaybackRate() {
        val clock = LyricClock(0.0)
        clock.ingest(10_000L, sampledAtMs = 0L, nowMs = 0L)
        var t = 0L
        while (t < 3_000L) {
            t += 300L
            clock.ingest((10_000L + (t * 1.25)).toLong(), sampledAtMs = t, nowMs = t)
            clock.advance(t)
        }
        assertTrue("Rate should be settled after 3s window", clock.rateSettled)
        assertEquals(1.25, clock.rate, 0.03)
    }

    @Test
    fun jumpToUsesSmoothstepGlideWithinTwoSecondsAndSnapsBeyond() {
        val clock = LyricClock(5_000.0)
        clock.hold(5_000L, nowMs = 0L)
        clock.advance(100L)

        // Small seek (+1000ms) -> smoothstep glide over 260ms
        clock.jumpTo(6_000L, nowMs = 100L)
        val midGlide = clock.advance(230L) // t = 0.5 through 260ms glide
        // Midpoint of target (6130) + offset (-1000) * (1 - 0.5) = ~5630
        assertTrue("Expected mid-glide between 5300 and 5900, got $midGlide", midGlide in 5_300.0..5_900.0)
        val endGlide = clock.advance(400L)
        assertEquals(6_300.0, endGlide, 20.0)

        // Large seek (+20_000ms) -> snaps immediately
        clock.jumpTo(26_000L, nowMs = 500L)
        assertEquals(26_000.0, clock.displayedMs, 1.0)
    }

    @Test
    fun holdFreezesPositionWhenPaused() {
        val clock = LyricClock(15_000.0)
        clock.ingest(15_000L, sampledAtMs = 0L, nowMs = 0L)
        clock.advance(500L)
        clock.hold(15_500L, nowMs = 500L)
        val p1 = clock.displayedMs
        assertEquals(15_500.0, p1, 0.01)

        // Advancing time while held without new playback movement? Calling hold again keeps exact position.
        clock.hold(15_500L, nowMs = 1_500L)
        assertEquals(15_500.0, clock.displayedMs, 0.01)
    }
}

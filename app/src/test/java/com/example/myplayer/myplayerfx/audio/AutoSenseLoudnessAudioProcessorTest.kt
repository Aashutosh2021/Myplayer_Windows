package com.example.myplayer.myplayerfx.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AutoSenseLoudnessAudioProcessorTest {

    @Test
    fun quietSongIsSmoothlyBoostedAndLoudSongIsSmoothlyCutTowardTargetLufs() {
        val sr = 44_100
        val seconds = 3
        val frames = sr * seconds

        // Quiet song (~0.05 amplitude ≈ -24 LUFS)
        val quietTrack = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            (0.05 * sin(2.0 * PI * 1000.0 * f / sr)).toFloat()
        }
        // Loud song (~0.70 amplitude ≈ -3 LUFS)
        val loudTrack = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            (0.70 * sin(2.0 * PI * 1000.0 * f / sr)).toFloat()
        }

        val params = AutoSenseLoudnessParams(
            enabled = true,
            mode = AutoSenseTargetMode.BALANCED, // -14 LUFS
            maxBoostDb = 9.0f,
            maxCutDb = 12.0f
        )

        val quietCore = AutoSenseLoudnessCore(sr).apply { configure(sr, initiallyEnabled = true) }
        val quietOut = quietCore.processStereoFloat(quietTrack, params)

        val loudCore = AutoSenseLoudnessCore(sr).apply { configure(sr, initiallyEnabled = true) }
        val loudOut = loudCore.processStereoFloat(loudTrack, params)

        // Compare RMS on final second (after smooth initial lock)
        val evalStart = sr * 2 * 2
        val quietInRms = rms(quietTrack, evalStart)
        val quietOutRms = rms(quietOut, evalStart)
        val loudInRms = rms(loudTrack, evalStart)
        val loudOutRms = rms(loudOut, evalStart)

        assertTrue("Quiet song should be boosted ($quietOutRms > $quietInRms * 1.8)", quietOutRms > quietInRms * 1.8f)
        assertTrue("Quiet song applied gain should be positive (${quietCore.appliedGainDb} dB)", quietCore.appliedGainDb > 4.0f)

        assertTrue("Loud song should be attenuated ($loudOutRms < $loudInRms * 0.65)", loudOutRms < loudInRms * 0.65f)
        assertTrue("Loud song applied gain should be negative (${loudCore.appliedGainDb} dB)", loudCore.appliedGainDb < -4.0f)

        for (s in quietOut) {
            assertTrue(s.isFinite())
            assertTrue(abs(s) <= 1.0f)
        }
        for (s in loudOut) {
            assertTrue(s.isFinite())
            assertTrue(abs(s) <= 1.0f)
        }
    }

    @Test
    fun silenceAndVeryQuietIntrosAreGatedWithoutPumpingGain() {
        val sr = 44_100
        val frames = sr * 2
        // Near-silence (-72 dBFS noise floor)
        val silentTrack = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            (0.00025 * sin(2.0 * PI * 440.0 * f / sr)).toFloat()
        }
        val params = AutoSenseLoudnessParams(enabled = true, mode = AutoSenseTargetMode.BALANCED)
        val core = AutoSenseLoudnessCore(sr).apply { configure(sr, initiallyEnabled = true) }
        core.processStereoFloat(silentTrack, params)

        assertEquals(
            "Silence below -46 LUFS gate must NOT trigger false boost",
            0.0f,
            core.appliedGainDb,
            0.05f
        )
    }

    @Test
    fun userLockedReferenceTargetMatchesSongsToCustomLufs() {
        val sr = 44_100
        val frames = sr * 3
        val midTrack = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            (0.20 * sin(2.0 * PI * 1000.0 * f / sr)).toFloat()
        }

        val lockedLouder = AutoSenseLoudnessParams(
            enabled = true,
            mode = AutoSenseTargetMode.USER_LOCK,
            targetLufs = -10.0f
        )
        val lockedQuieter = AutoSenseLoudnessParams(
            enabled = true,
            mode = AutoSenseTargetMode.USER_LOCK,
            targetLufs = -18.0f
        )

        val coreLouder = AutoSenseLoudnessCore(sr).apply { configure(sr, initiallyEnabled = true) }
        val outLouder = coreLouder.processStereoFloat(midTrack, lockedLouder)

        val coreQuieter = AutoSenseLoudnessCore(sr).apply { configure(sr, initiallyEnabled = true) }
        val outQuieter = coreQuieter.processStereoFloat(midTrack, lockedQuieter)

        val evalStart = sr * 2 * 2
        val rmsLouder = rms(outLouder, evalStart)
        val rmsQuieter = rms(outQuieter, evalStart)
        assertTrue(
            "Locked -10 LUFS output ($rmsLouder) must be significantly louder than locked -18 LUFS ($rmsQuieter)",
            rmsLouder > rmsQuieter * 1.8f
        )
    }

    private fun rms(samples: FloatArray, startIdx: Int): Float {
        var sum = 0.0
        val count = (samples.size - startIdx).coerceAtLeast(1)
        for (i in startIdx until samples.size) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        return sqrt(sum / count).toFloat()
    }
}

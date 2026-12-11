package com.example.myplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class SmartPlaybackFeaturesTest {

    @Test
    fun zeroVolumeGate_pausesOnDropToZeroAndResumesOnRaise() {
        val gate = ZeroVolumeGate()

        // First baseline sample establishes state without side effects
        assertEquals(
            ZeroVolumeGate.Action.NONE,
            gate.onVolumeSample(volume = 50, isMuted = false, isPlaying = true, isCasting = false)
        )
        // Drop to 0% while playing -> triggers auto-pause
        assertEquals(
            ZeroVolumeGate.Action.PAUSE,
            gate.onVolumeSample(volume = 0, isMuted = true, isPlaying = true, isCasting = false)
        )
        assertTrue(gate.pausedByZeroVolume)

        // Raising volume while paused due to zero-volume -> triggers resume
        assertEquals(
            ZeroVolumeGate.Action.RESUME,
            gate.onVolumeSample(volume = 25, isMuted = false, isPlaying = false, isCasting = false)
        )
        assertFalse(gate.pausedByZeroVolume)
    }

    @Test
    fun zeroVolumeGate_manualActionCancelsPendingAutoResume() {
        val gate = ZeroVolumeGate()
        gate.onVolumeSample(volume = 40, isMuted = false, isPlaying = true, isCasting = false)
        assertEquals(
            ZeroVolumeGate.Action.PAUSE,
            gate.onVolumeSample(volume = 0, isMuted = false, isPlaying = true, isCasting = false)
        )

        gate.onManualAction()
        assertFalse(gate.pausedByZeroVolume)
        assertEquals(
            ZeroVolumeGate.Action.NONE,
            gate.onVolumeSample(volume = 30, isMuted = false, isPlaying = false, isCasting = false)
        )
    }

    @Test
    fun zeroVolumeGate_castingNeverAutoPauses() {
        val gate = ZeroVolumeGate()
        gate.onVolumeSample(volume = 60, isMuted = false, isPlaying = true, isCasting = true)
        assertEquals(
            ZeroVolumeGate.Action.NONE,
            gate.onVolumeSample(volume = 0, isMuted = true, isPlaying = true, isCasting = true)
        )
        assertFalse(gate.pausedByZeroVolume)
    }

    @Test
    fun sleepTimerScheduleEvaluator_computesCosineSquaredFadeAndWeekdayWindows() {
        assertEquals(1.0f, SleepTimerScheduleEvaluator.computeFadeGain(45_000L, 45_000L), 0.001f)
        assertEquals(0.5f, SleepTimerScheduleEvaluator.computeFadeGain(22_500L, 45_000L), 0.02f)
        assertEquals(0.0f, SleepTimerScheduleEvaluator.computeFadeGain(0L, 45_000L), 0.001f)

        assertTrue(
            SleepTimerScheduleEvaluator.isWithinScheduleWindow(
                nowTime = LocalTime.of(23, 15),
                dayOfWeek = DayOfWeek.WEDNESDAY,
                mode = "weekdays",
                startHHmm = "23:00"
            )
        )
        assertFalse(
            SleepTimerScheduleEvaluator.isWithinScheduleWindow(
                nowTime = LocalTime.of(23, 15),
                dayOfWeek = DayOfWeek.SATURDAY,
                mode = "weekdays",
                startHHmm = "23:00"
            )
        )
        // Overnight carryover (00:30 AM Saturday counts as Friday night schedule window!)
        assertTrue(
            SleepTimerScheduleEvaluator.isWithinScheduleWindow(
                nowTime = LocalTime.of(0, 30),
                dayOfWeek = DayOfWeek.SATURDAY,
                mode = "weekdays",
                startHHmm = "23:00"
            )
        )
    }

    @Test
    fun bluetoothCodecParser_infersCodecsAndFormatsBadge() {
        assertEquals("LDAC" to false, BluetoothCodecParser.inferFromEndpointName("Sony WH-1000XM5 LDAC"))
        assertEquals("aptX" to false, BluetoothCodecParser.inferFromEndpointName("Sennheiser Momentum aptX HD"))
        assertEquals("LC3" to true, BluetoothCodecParser.inferFromEndpointName("Galaxy Buds3 LE Audio LC3"))
        assertTrue(BluetoothCodecParser.isLikelyBluetoothEndpoint("Headphones (Sony WH-1000XM5 A2DP)"))

        val telemetry = BluetoothCodecTelemetry(
            isConnected = true,
            deviceName = "WH-1000XM5 LDAC",
            codecName = "LDAC",
            sampleRateHz = 96000,
            bitsPerSample = 24
        )
        assertEquals("LDAC • 96k/24", telemetry.badgeLabel)
    }
}

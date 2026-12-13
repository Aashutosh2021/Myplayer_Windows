package com.example.myplayer.telemetry

import com.example.myplayer.BuildConfig
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MyPlayerTelemetryTest {

    @Test
    fun buildConfig_telemetryDefaultsToLiveVercelDomain() {
        assertEquals("https://myplayertelemetry.vercel.app", BuildConfig.TELEMETRY_BASE_URL)
        assertTrue(MyPlayerTelemetry.isValidEndpointUrl(BuildConfig.TELEMETRY_BASE_URL))
        assertTrue(BuildConfig.TELEMETRY_API_KEY.isNotBlank())
    }

    @Test
    fun isValidEndpointUrl_rejectsPlaceholderAndInsecureUrls() {
        assertTrue(MyPlayerTelemetry.isValidEndpointUrl("https://myplayertelemetry.vercel.app"))
        assertFalse(MyPlayerTelemetry.isValidEndpointUrl("https://your-myplayer-telemetry.vercel.app"))
        assertFalse(MyPlayerTelemetry.isValidEndpointUrl("http://myplayertelemetry.vercel.app"))
        assertFalse(MyPlayerTelemetry.isValidEndpointUrl(""))
    }

    @Test
    fun isValidEmail_validatesFormatsCorrectly() {
        assertTrue(MyPlayerTelemetry.isValidEmail("user@example.com"))
        assertTrue(MyPlayerTelemetry.isValidEmail("  dev+tag@my-player.co.in "))
        assertFalse(MyPlayerTelemetry.isValidEmail(null))
        assertFalse(MyPlayerTelemetry.isValidEmail(""))
        assertFalse(MyPlayerTelemetry.isValidEmail("not-an-email"))
        assertFalse(MyPlayerTelemetry.isValidEmail("missing@tld"))
    }

    @Test
    fun recordException_ignoresCancellationAndUninitializedSafeNoOp() {
        MyPlayerTelemetry.recordException(CancellationException("cancelled"), tag = "Test")
        MyPlayerTelemetry.recordException(IllegalStateException("safe no-op"), tag = "Test")
    }
}

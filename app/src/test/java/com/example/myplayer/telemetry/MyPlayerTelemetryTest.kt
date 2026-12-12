package com.example.myplayer.telemetry

import com.example.myplayer.BuildConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MyPlayerTelemetryTest {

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
    fun buildConfig_loadsGeneratedTelemetryProperties() {
        assertTrue(BuildConfig.TELEMETRY_BASE_URL.isNotBlank())
    }
}

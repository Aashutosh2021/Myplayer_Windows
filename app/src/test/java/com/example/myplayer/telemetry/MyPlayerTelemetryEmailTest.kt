package com.example.myplayer.telemetry

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MyPlayerTelemetryEmailTest {

    @Before
    fun setUp() {
        MyPlayerTelemetry.resetForTesting()
    }

    @After
    fun tearDown() {
        MyPlayerTelemetry.resetForTesting()
    }

    @Test
    fun emailValidation_acceptsValidAndRejectsMalformed() {
        assertTrue(MyPlayerTelemetry.isValidEmail("user@example.com"))
        assertTrue(MyPlayerTelemetry.isValidEmail("  first.last+tag@my-domain.co.in  "))
        assertFalse(MyPlayerTelemetry.isValidEmail(null))
        assertFalse(MyPlayerTelemetry.isValidEmail(""))
        assertFalse(MyPlayerTelemetry.isValidEmail("   "))
        assertFalse(MyPlayerTelemetry.isValidEmail("not-an-email"))
        assertFalse(MyPlayerTelemetry.isValidEmail("user@domain"))
    }

    @Test
    fun registerUser_syncsNormalizedEmailStateAndIgnoresBlankOrMalformedUpdates() {
        // Blank and malformed emails must not populate missing state
        MyPlayerTelemetry.registerUser(name = "Ashutosh", email = "   ")
        assertNull(MyPlayerTelemetry.getSavedUserEmail())
        assertFalse(MyPlayerTelemetry.hasSavedUserEmail())

        MyPlayerTelemetry.registerUser(name = "Ashutosh", email = "not-an-email")
        assertNull(MyPlayerTelemetry.getSavedUserEmail())
        assertFalse(MyPlayerTelemetry.hasSavedUserEmail())

        // Valid email normalizes and updates both getter and StateFlow
        MyPlayerTelemetry.registerUser(name = "Ashutosh", email = " User.Name@Example.COM ")
        assertEquals("user.name@example.com", MyPlayerTelemetry.getSavedUserEmail())
        assertEquals("user.name@example.com", MyPlayerTelemetry.userEmail.value)
        assertTrue(MyPlayerTelemetry.hasSavedUserEmail())

        // Subsequent blank or malformed update (e.g. Display Name edit) preserves saved valid email
        MyPlayerTelemetry.registerUser(name = "Ashutosh Updated", email = null)
        assertEquals("user.name@example.com", MyPlayerTelemetry.getSavedUserEmail())
        assertEquals("user.name@example.com", MyPlayerTelemetry.userEmail.value)

        MyPlayerTelemetry.registerUser(name = "Ashutosh Updated", email = "bad@email")
        assertEquals("user.name@example.com", MyPlayerTelemetry.getSavedUserEmail())
    }

    @Test
    fun recordException_isSafeNoOpWhenUninitializedInJvmTests() {
        // Must silently ignore exceptions when init(context) was never called (JVM unit tests)
        MyPlayerTelemetry.recordException(
            throwable = RuntimeException("Simulated unit test error"),
            tag = "UnitTest"
        )
    }

    @Test
    fun windowsPayload_usesPositiveApiLevelAndNormalizedEmail() {
        assertEquals(11, MyPlayerTelemetry.resolveWindowsApiLevel("Windows 11"))
        assertEquals(10, MyPlayerTelemetry.resolveWindowsApiLevel("Windows 10"))
        assertEquals(8, MyPlayerTelemetry.resolveWindowsApiLevel("Windows 8.1"))
        assertTrue(MyPlayerTelemetry.resolveWindowsApiLevel("Windows Unknown") > 0)

        val payload = MyPlayerTelemetry.buildUserSyncPayload(
            name = " Aashutosh ",
            email = " User@Example.com "
        )
        assertTrue("api_level must be > 0 so backend does not skip Windows", payload.getInt("api_level") > 0)
        assertEquals("user@example.com", payload.getString("email"))
        assertEquals("Aashutosh", payload.getString("user_name"))
        assertEquals("Microsoft Windows", payload.getString("device_manufacturer"))
        assertEquals(com.example.myplayer.BuildConfig.VERSION_CODE, payload.getInt("version_code"))
    }
}

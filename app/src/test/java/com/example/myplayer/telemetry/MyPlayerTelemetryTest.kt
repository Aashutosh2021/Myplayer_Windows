package com.example.myplayer.telemetry

import com.example.myplayer.BuildConfig
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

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

    @Test
    fun flushPendingLines_preservesLogsAppendedDuringUploadSuccess() {
        val dir = createTempDirectory("telemetry_flush_ok").toFile()
        try {
            val pending = File(dir, "pending_telemetry_logs.jsonl")
            MyPlayerTelemetry.appendPendingLineInternal(pending, """{"id":1}""")
            MyPlayerTelemetry.appendPendingLineInternal(pending, """{"id":2}""")

            val uploaded = mutableListOf<String>()
            val ok = MyPlayerTelemetry.flushPendingLinesInternal(pending) { batch ->
                uploaded.addAll(batch)
                // Simulate a new error arriving while the HTTP upload is in flight
                MyPlayerTelemetry.appendPendingLineInternal(pending, """{"id":3}""")
                true
            }

            assertTrue(ok)
            assertEquals(listOf("""{"id":1}""", """{"id":2}"""), uploaded)
            assertTrue(pending.exists())
            assertEquals(listOf("""{"id":3}"""), pending.readLines().filter { it.isNotBlank() })
            assertFalse(File(dir, "pending_telemetry_logs.jsonl.inflight").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun flushPendingLines_mergesUnsentAndConcurrentLogsOnUploadFailure() {
        val dir = createTempDirectory("telemetry_flush_fail").toFile()
        try {
            val pending = File(dir, "pending_telemetry_logs.jsonl")
            MyPlayerTelemetry.appendPendingLineInternal(pending, """{"id":1}""")

            val ok = MyPlayerTelemetry.flushPendingLinesInternal(pending) { _ ->
                MyPlayerTelemetry.appendPendingLineInternal(pending, """{"id":2}""")
                false
            }

            assertFalse(ok)
            assertEquals(
                listOf("""{"id":1}""", """{"id":2}"""),
                pending.readLines().filter { it.isNotBlank() }
            )
            assertFalse(File(dir, "pending_telemetry_logs.jsonl.inflight").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}

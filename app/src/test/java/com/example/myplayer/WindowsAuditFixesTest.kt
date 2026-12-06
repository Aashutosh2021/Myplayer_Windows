package com.example.myplayer

import android.content.Context
import com.example.myplayer.data.update.WindowsInstallHelper
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.playback.DesktopChunkStreamProxy
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WindowsAuditFixesTest {

    @Test
    fun sharedPreferences_returnsCachedSingletonAndPreservesSiblingKeys() {
        val prefsName = "test_audit_singleton_${System.nanoTime()}"
        val p1 = Context.DEFAULT.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val p2 = Context.DEFAULT.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        assertSame("Expected same DesktopSharedPreferences singleton", p1, p2)

        p1.edit().putString("k1", "v1").apply()
        p2.edit().putInt("k2", 42).apply()

        assertEquals("v1", p1.getString("k1", null))
        assertEquals(42, p1.getInt("k2", 0))
    }

    @Test
    fun desktopVolumeAndSpeedBridgeAndProxyShutdown_behaveCleanly() {
        val prev = DesktopAudioBackend.currentVolume()
        try {
            DesktopAudioBackend.setVolume(0.55f)
            assertEquals(0.55f, DesktopAudioBackend.currentVolume(), 0.001f)
            assertEquals(1.0f, MyPlayerAudioFxDspBridge.configuredPlaybackSpeed, 0.001f)
            DesktopChunkStreamProxy.shutdown()
        } finally {
            DesktopAudioBackend.setVolume(prev)
        }
    }

    @Test
    fun windowsInstallHelper_verifyInstallerIntegrityChecksHeadersAndSha256() {
        val dir = Files.createTempDirectory("win_installer_check").toFile()
        try {
            val badHtml = File(dir, "fake.msi").apply {
                writeBytes(ByteArray(300_000) { if (it == 0) '<'.code.toByte() else ' '.code.toByte() })
            }
            assertTrue(WindowsInstallHelper.verifyInstallerIntegrity(badHtml).isFailure)

            val validMsi = File(dir, "valid.msi").apply {
                val bytes = ByteArray(300_000)
                bytes[0] = 0xD0.toByte()
                bytes[1] = 0xCF.toByte()
                bytes[2] = 0x11.toByte()
                bytes[3] = 0xE0.toByte()
                writeBytes(bytes)
            }
            val sha = WindowsInstallHelper.computeSha256(validMsi)
            assertTrue(WindowsInstallHelper.verifyInstallerIntegrity(validMsi, sha).isSuccess)
            assertTrue(WindowsInstallHelper.verifyInstallerIntegrity(validMsi, "0".repeat(64)).isFailure)

            val validExe = File(dir, "setup.exe").apply {
                val bytes = ByteArray(300_000)
                bytes[0] = 0x4D.toByte()
                bytes[1] = 0x5A.toByte()
                writeBytes(bytes)
            }
            assertTrue(WindowsInstallHelper.verifyInstallerIntegrity(validExe).isSuccess)
        } finally {
            dir.deleteRecursively()
        }
    }
}

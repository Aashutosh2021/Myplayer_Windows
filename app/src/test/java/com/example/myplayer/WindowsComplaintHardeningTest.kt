package com.example.myplayer

import android.net.Uri
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.ui.theme.AppUiTheme
import com.example.myplayer.ui.theme.ThemeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

class WindowsComplaintHardeningTest {

    private fun writeSyntheticPeDll(target: File, machine: Int) {
        val bytes = ByteArray(128)
        // MZ header
        bytes[0] = 'M'.code.toByte()
        bytes[1] = 'Z'.code.toByte()
        // e_lfanew = 0x40
        bytes[0x3C] = 0x40
        // PE\0\0 signature at 0x40
        bytes[0x40] = 'P'.code.toByte()
        bytes[0x41] = 'E'.code.toByte()
        bytes[0x42] = 0
        bytes[0x43] = 0
        // COFF Machine (little-endian uint16) at 0x44
        bytes[0x44] = (machine and 0xFF).toByte()
        bytes[0x45] = ((machine ushr 8) and 0xFF).toByte()
        RandomAccessFile(target, "rw").use { raf ->
            raf.setLength(0L)
            raf.write(bytes)
        }
    }

    @Test
    fun uriEncode_usesPercent20InsteadOfPlusAndPreservesLiteralPlus() {
        val subject = "[MyPlayer Complaint / Bug Report] v7.4"
        val encodedSubject = Uri.encode(subject)
        assertFalse("mailto subject must not contain literal '+' for spaces", encodedSubject.contains("+"))
        assertTrue(encodedSubject.contains("MyPlayer%20Complaint"))
        assertEquals(subject, Uri.decode(encodedSubject))

        val body = "Hi Developer,\n\nI got 1+1 issue!"
        val encodedBody = Uri.encode(body)
        assertFalse("mailto body must not contain literal '+'", encodedBody.contains("+"))
        assertTrue(encodedBody.contains("Hi%20Developer%2C"))
        assertTrue("Literal '+' must stay encoded as %2B", encodedBody.contains("1%2B1"))
        assertEquals(body, Uri.decode(encodedBody))
    }

    @Test
    fun isCompatiblePeDll_validatesBitnessAndRejectsInvalidHeaders() {
        val dir = Files.createTempDirectory("pe_bitness_test").toFile()
        try {
            val dll64 = File(dir, "x64.dll").also { writeSyntheticPeDll(it, 0x8664) }
            val dllArm64 = File(dir, "arm64.dll").also { writeSyntheticPeDll(it, 0xAA64) }
            val dll32 = File(dir, "x86.dll").also { writeSyntheticPeDll(it, 0x014C) }
            val garbage = File(dir, "bad.dll").also { it.writeBytes(ByteArray(128) { 0x11 }) }

            assertTrue(DesktopAudioBackend.isCompatiblePeDll(dll64, jvmIs64Bit = true))
            assertTrue(DesktopAudioBackend.isCompatiblePeDll(dllArm64, jvmIs64Bit = true))
            assertFalse(DesktopAudioBackend.isCompatiblePeDll(dll32, jvmIs64Bit = true))
            assertTrue(DesktopAudioBackend.isCompatiblePeDll(dll32, jvmIs64Bit = false))
            assertFalse(DesktopAudioBackend.isCompatiblePeDll(dll64, jvmIs64Bit = false))
            assertFalse(DesktopAudioBackend.isCompatiblePeDll(garbage, jvmIs64Bit = true))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun discoverWindowsVlcPath_prefersBundledResourcesAndSkipsWrongBitness() {
        val root = Files.createTempDirectory("vlc_discover_test").toFile()
        val prevProp = System.getProperty("compose.application.resources.dir")
        try {
            val wrongArchDir = File(root, "x86_vlc").apply { mkdirs() }
            writeSyntheticPeDll(File(wrongArchDir, "libvlc.dll"), 0x014C)
            writeSyntheticPeDll(File(wrongArchDir, "libvlccore.dll"), 0x014C)

            val resourcesDir = File(root, "resources").apply { mkdirs() }
            val bundledVlc = File(resourcesDir, "vlc").apply { mkdirs() }
            val jvm64 = System.getProperty("os.arch").orEmpty().contains("64")
            val validMachine = if (jvm64) 0x8664 else 0x014C
            writeSyntheticPeDll(File(bundledVlc, "libvlc.dll"), validMachine)
            writeSyntheticPeDll(File(bundledVlc, "libvlccore.dll"), validMachine)
            File(bundledVlc, "plugins").mkdirs()

            System.setProperty("compose.application.resources.dir", resourcesDir.absolutePath)
            val found = DesktopAudioBackend.discoverWindowsVlcPath(listOf(wrongArchDir))
            assertNotNull(found)
            assertEquals(bundledVlc.canonicalPath, found!!.canonicalPath)
        } finally {
            if (prevProp == null) {
                System.clearProperty("compose.application.resources.dir")
            } else {
                System.setProperty("compose.application.resources.dir", prevProp)
            }
            root.deleteRecursively()
        }
    }

    @Test
    fun buildVlcFactoryArgs_appendsPluginPathWithoutDuplicates() {
        val root = Files.createTempDirectory("vlc_args_test").toFile()
        try {
            val pluginsDir = File(root, "plugins").apply { mkdirs() }
            val args = DesktopAudioBackend.buildVlcFactoryArgs("--no-video", "--quiet", vlcDir = root)
            assertTrue(args.contains("--plugin-path=${pluginsDir.absolutePath}"))

            val customPluginArg = "--plugin-path=C:\\custom\\plugins"
            val deduped = DesktopAudioBackend.buildVlcFactoryArgs("--no-video", customPluginArg, vlcDir = root)
            assertEquals(1, deduped.count { it.startsWith("--plugin-path=") })
            assertTrue(deduped.contains(customPluginArg))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun themeState_toggleUiThemeSwitchesBidirectionally() {
        val prevTheme = ThemeState.uiTheme
        val prevDark = ThemeState.isDarkMode
        try {
            ThemeState.uiTheme = AppUiTheme.ORIGINAL
            ThemeState.isDarkMode = true

            ThemeState.toggleUiTheme()
            assertEquals(AppUiTheme.CRIMSON_POSTER, ThemeState.uiTheme)
            assertFalse(ThemeState.isDarkMode)
            assertFalse(ThemeState.effectiveDarkMode)

            ThemeState.toggleUiTheme()
            assertEquals(AppUiTheme.ORIGINAL, ThemeState.uiTheme)
            assertFalse(ThemeState.isDarkMode)
        } finally {
            ThemeState.uiTheme = prevTheme
            ThemeState.isDarkMode = prevDark
        }
    }
}

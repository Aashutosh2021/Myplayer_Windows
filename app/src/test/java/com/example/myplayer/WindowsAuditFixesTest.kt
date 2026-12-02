package com.example.myplayer

import android.content.Context
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.playback.DesktopChunkStreamProxy
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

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
}

package com.example.myplayer.playback

import com.example.myplayer.data.online.InnertubeApi
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopAudioAndStreamFixTest {

    @Test
    fun normalizeVideoIdOrDirectUrl_handlesIdsUrlsAndDirectStreams() {
        assertEquals(
            "dQw4w9WgXcQ" to null,
            InnertubeApi.normalizeVideoIdOrDirectUrl("dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ" to null,
            InnertubeApi.normalizeVideoIdOrDirectUrl("online://dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ" to null,
            InnertubeApi.normalizeVideoIdOrDirectUrl("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD")
        )
        val directStream = "https://rr3---sn-abcd.googlevideo.com/videoplayback?expire=123&c=VISIONOS"
        assertEquals(
            null to directStream,
            InnertubeApi.normalizeVideoIdOrDirectUrl(directStream)
        )
        assertEquals(
            null to null,
            InnertubeApi.normalizeVideoIdOrDirectUrl("   ")
        )
    }

    @Test
    fun parseVisitorDataFromSwJsData_parsesStructuredJsonAndRegexFallback() {
        val structured = ")]}'\n[[null,null,[[[0,1,2,3,4,5,6,7,8,9,10,11,12,\"CgtTestVisitorData_1234567890\"]]]]]"
        assertEquals(
            "CgtTestVisitorData_1234567890",
            InnertubeApi.parseVisitorDataFromSwJsData(structured)
        )

        val fallbackOnly = "not-json-at-all \"CgsFallbackVisitorData_9876543210\""
        assertEquals(
            "CgsFallbackVisitorData_9876543210",
            InnertubeApi.parseVisitorDataFromSwJsData(fallbackOnly)
        )

        assertNull(InnertubeApi.parseVisitorDataFromSwJsData(""))
        assertNull(InnertubeApi.parseVisitorDataFromSwJsData("no visitor data here"))
    }

    @Test
    fun resolveUserAgentForUrl_matchesClientQueryParamOnYouTubeHostsOnly() {
        val defaultUa = "com.google.android.youtube/19.09.37 (Linux; U; Android 14) gzip"
        val visionOsUa = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
        val iosUa = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"
        val androidVrUa = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        val webUa = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        assertEquals(
            visionOsUa,
            DesktopChunkStreamProxy.resolveUserAgentForUrl("https://rr1---sn-a.googlevideo.com/videoplayback?c=VISIONOS&itag=251")
        )
        assertEquals(
            iosUa,
            DesktopChunkStreamProxy.resolveUserAgentForUrl("https://rr1---sn-a.googlevideo.com/videoplayback?c=IOS&itag=140")
        )
        assertEquals(
            androidVrUa,
            DesktopChunkStreamProxy.resolveUserAgentForUrl("https://rr1---sn-a.googlevideo.com/videoplayback?c=ANDROID_VR&itag=251")
        )
        assertEquals(
            webUa,
            DesktopChunkStreamProxy.resolveUserAgentForUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&c=WEB")
        )
        assertEquals(
            defaultUa,
            DesktopChunkStreamProxy.resolveUserAgentForUrl("https://rr1---sn-a.googlevideo.com/videoplayback?c=ANDROID&itag=251")
        )
        assertEquals(
            defaultUa,
            DesktopChunkStreamProxy.resolveUserAgentForUrl("https://example.com/audio.mp3?c=VISIONOS")
        )
    }

    @Test
    fun desktopAudioBackend_getDurationReturnsZeroWhenIdle() {
        assertEquals(0L, DesktopAudioBackend.getDuration())
    }

    @Test
    fun audioFxBridge_crossfadeEnabledDefaultsToFalse() {
        assertFalse(MyPlayerAudioFxDspBridge.crossfadeEnabled)
    }
}

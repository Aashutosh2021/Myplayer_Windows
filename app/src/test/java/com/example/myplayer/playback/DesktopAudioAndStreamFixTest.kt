package com.example.myplayer.playback

import com.example.myplayer.data.online.InnertubeApi
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun registerSongStream_preservesYouTubeVideoIdOverSpotifyId() {
        DesktopChunkStreamProxy.clearTestStateForUnitTests()
        val url = "https://rr1---sn-a.googlevideo.com/videoplayback?itag=251&clen=4000000&c=VISIONOS"
        DesktopChunkStreamProxy.registerSongStream("dQw4w9WgXcQ", url)
        DesktopChunkStreamProxy.registerSongStream("spotify:3n3Ppam7vgaVa1iaRUc9Lp", url)
        assertEquals("dQw4w9WgXcQ", DesktopChunkStreamProxy.getMappedSongKeyForUrl(url))
        assertEquals(url, DesktopChunkStreamProxy.getActiveUpstreamUrl("dQw4w9WgXcQ"))
    }

    @Test
    fun resolveRenewalVideoId_supportsYtIdPrefixedKeyAndFallbackLookup() {
        DesktopChunkStreamProxy.clearTestStateForUnitTests()
        val url = "https://rr1---sn-a.googlevideo.com/videoplayback?id=o-ABCDEFGH123456&itag=251"
        assertEquals("dQw4w9WgXcQ", DesktopChunkStreamProxy.resolveRenewalVideoId("dQw4w9WgXcQ", url) { null })
        assertEquals("dQw4w9WgXcQ", DesktopChunkStreamProxy.resolveRenewalVideoId("yt_audio_dQw4w9WgXcQ", url) { null })
        assertEquals(
            "dQw4w9WgXcQ",
            DesktopChunkStreamProxy.resolveRenewalVideoId("3n3Ppam7vgaVa1iaRUc9Lp", url) { key ->
                if (key == "3n3Ppam7vgaVa1iaRUc9Lp") "dQw4w9WgXcQ" else null
            }
        )
    }

    @Test
    fun shouldUpdateActiveUpstreamUrl_blocksExpiredUrlFromOverwritingRenewedUrl() {
        DesktopChunkStreamProxy.clearTestStateForUnitTests()
        val expiredUrl = "https://rr1---sn-a.googlevideo.com/videoplayback?itag=251&sig=old"
        val freshUrl = "https://rr2---sn-b.googlevideo.com/videoplayback?itag=251&sig=new"
        DesktopChunkStreamProxy.registerSongStream("dQw4w9WgXcQ", expiredUrl)
        DesktopChunkStreamProxy.markUpstreamUrlFailed(expiredUrl)
        DesktopChunkStreamProxy.registerSongStream("dQw4w9WgXcQ", freshUrl)

        assertFalse(DesktopChunkStreamProxy.shouldUpdateActiveUpstreamUrl("dQw4w9WgXcQ", expiredUrl))
        assertTrue(DesktopChunkStreamProxy.shouldUpdateActiveUpstreamUrl("dQw4w9WgXcQ", freshUrl))
    }

    @Test
    fun extractStreamSignature_distinguishesItagAndClen() {
        val sig251 = DesktopChunkStreamProxy.extractStreamSignature(
            "https://rr1---sn-a.googlevideo.com/videoplayback?itag=251&clen=4123456&c=VISIONOS"
        )
        val sig140 = DesktopChunkStreamProxy.extractStreamSignature(
            "https://rr1---sn-a.googlevideo.com/videoplayback?itag=140&clen=3800000&c=IOS"
        )
        assertEquals("itag=251&clen=4123456", sig251)
        assertEquals("itag=140&clen=3800000", sig140)
        assertNotEquals(sig251, sig140)
    }

    @Test
    fun midStreamFailure_consumesOnceAndExtractsProxyKey() {
        DesktopChunkStreamProxy.clearTestStateForUnitTests()
        val proxyUrl = "http://127.0.0.1:54321/stream?id=yt_audio_dQw4w9WgXcQ&url=https%3A%2F%2Fexample.com"
        assertEquals("dQw4w9WgXcQ", DesktopChunkStreamProxy.extractProxySongKey(proxyUrl))
        assertNull(DesktopChunkStreamProxy.extractProxySongKey("http://127.0.0.1:54321/local?id=local_123"))

        DesktopChunkStreamProxy.recordMidStreamFailure("dQw4w9WgXcQ", "Chunk 4 failed")
        assertEquals("Chunk 4 failed", DesktopChunkStreamProxy.consumeRecentStreamFailure("dQw4w9WgXcQ"))
        assertNull(DesktopChunkStreamProxy.consumeRecentStreamFailure("dQw4w9WgXcQ"))
    }

    @Test
    fun shouldRunCrossfadeMonitor_requiresCrossfadeOrMixItAndNotBitPerfect() {
        assertFalse(
            AudioFeatureManagers.shouldRunCrossfadeMonitor(
                bitPerfectBlocked = false,
                crossfadeStoreEnabled = false,
                dspCrossfadeEnabled = false,
                activePlaylistMixItEnabled = false
            )
        )
        assertTrue(
            AudioFeatureManagers.shouldRunCrossfadeMonitor(
                bitPerfectBlocked = false,
                crossfadeStoreEnabled = true,
                dspCrossfadeEnabled = false,
                activePlaylistMixItEnabled = false
            )
        )
        assertTrue(
            AudioFeatureManagers.shouldRunCrossfadeMonitor(
                bitPerfectBlocked = false,
                crossfadeStoreEnabled = false,
                dspCrossfadeEnabled = true,
                activePlaylistMixItEnabled = false
            )
        )
        assertTrue(
            AudioFeatureManagers.shouldRunCrossfadeMonitor(
                bitPerfectBlocked = false,
                crossfadeStoreEnabled = false,
                dspCrossfadeEnabled = false,
                activePlaylistMixItEnabled = true
            )
        )
        assertFalse(
            AudioFeatureManagers.shouldRunCrossfadeMonitor(
                bitPerfectBlocked = true,
                crossfadeStoreEnabled = true,
                dspCrossfadeEnabled = true,
                activePlaylistMixItEnabled = true
            )
        )
    }

    @Test
    fun resolveTargetSampleRateHz_matchesSourceRatesWithoutFake96kUpsampling() {
        val allSupported: (Int) -> Boolean = { true }
        val only441: (Int) -> Boolean = { it == 44_100 }

        assertEquals(
            44_100,
            DesktopAudioBackend.resolveTargetSampleRateHz(44_100, isOnline = true, wantsBitPerfect = true, allSupported)
        )
        assertEquals(
            48_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(48_000, isOnline = true, wantsBitPerfect = true, allSupported)
        )
        assertEquals(
            88_200,
            DesktopAudioBackend.resolveTargetSampleRateHz(88_200, isOnline = false, wantsBitPerfect = true, allSupported)
        )
        assertEquals(
            96_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(96_000, isOnline = true, wantsBitPerfect = true, allSupported)
        )
        assertEquals(
            192_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(192_000, isOnline = false, wantsBitPerfect = true, allSupported)
        )
        // Unknown online rate defaults to 48 kHz (not fake 96 kHz upsampling), or 44.1 kHz if 48 kHz unsupported.
        assertEquals(
            48_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(null, isOnline = true, wantsBitPerfect = true, allSupported)
        )
        assertEquals(
            44_100,
            DesktopAudioBackend.resolveTargetSampleRateHz(null, isOnline = true, wantsBitPerfect = true, only441)
        )
        assertEquals(
            DesktopAudioBackend.DEFAULT_CALLBACK_RATE,
            DesktopAudioBackend.resolveTargetSampleRateHz(96_000, isOnline = false, wantsBitPerfect = false, allSupported)
        )
    }

    @Test
    fun resolveTargetBitDepth_negotiates16_24_32WhenBitPerfect() {
        assertEquals(16, DesktopAudioBackend.resolveTargetBitDepth(null, wantsBitPerfect = true))
        assertEquals(16, DesktopAudioBackend.resolveTargetBitDepth(16, wantsBitPerfect = true))
        assertEquals(24, DesktopAudioBackend.resolveTargetBitDepth(24, wantsBitPerfect = true))
        assertEquals(32, DesktopAudioBackend.resolveTargetBitDepth(32, wantsBitPerfect = true))
        assertEquals(16, DesktopAudioBackend.resolveTargetBitDepth(24, wantsBitPerfect = false))
        assertEquals(16, DesktopAudioBackend.resolveTargetBitDepth(32, wantsBitPerfect = false))
    }

    @Test
    fun isDrcFormat_filtersDrcWhileKeepingCleanOpusAndAac() {
        assertTrue(InnertubeApi.isDrcFormat("251-drc", null, isDrcFlag = false))
        assertTrue(InnertubeApi.isDrcFormat("140", "en.DRC", isDrcFlag = false))
        assertTrue(InnertubeApi.isDrcFormat("251", null, isDrcFlag = true))
        assertFalse(InnertubeApi.isDrcFormat("251", "en.4", isDrcFlag = false))
        assertFalse(InnertubeApi.isDrcFormat("774", null, isDrcFlag = false))
        assertFalse(InnertubeApi.isDrcFormat("140", "en.4", isDrcFlag = false))
    }
}

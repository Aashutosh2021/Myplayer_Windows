package com.example.myplayer.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopBrowserCookieCaptureTest {

    @Test
    fun parseCdpCookiesResponse_parsesResultCookiesArray() {
        val json = """
            {
              "id": 2,
              "result": {
                "cookies": [
                  {"name": "sp_dc", "value": "AQB_TEST_TOKEN_VALUE_12345", "domain": ".spotify.com"},
                  {"name": "sp_key", "value": "key_abc", "domain": ".open.spotify.com"},
                  {"name": "", "value": "ignored", "domain": ".spotify.com"}
                ]
              }
            }
        """.trimIndent()

        val parsed = DesktopBrowserCookieCapture.parseCdpCookiesResponse(json)
        assertEquals(2, parsed.size)
        assertEquals("sp_dc", parsed[0].name)
        assertEquals(".spotify.com", parsed[0].domain)
        assertEquals("sp_key", parsed[1].name)
    }

    @Test
    fun extractSpotifyCookies_ignoresOtherDomainsAndShortTokens() {
        val nonSpotify = listOf(
            CapturedCookie("sp_dc", "AQB_VALID_LENGTH_123456", ".google.com"),
            CapturedCookie("sp_dc", "short", ".spotify.com")
        )
        assertNull(DesktopBrowserCookieCapture.extractSpotifyCookies(nonSpotify))

        val valid = listOf(
            CapturedCookie("sp_dc", "AQB_FALLBACK_DOMAIN_123456", ".spotify.com"),
            CapturedCookie("sp_dc", "AQB_OPEN_SPOTIFY_DOMAIN_987", "open.spotify.com"),
            CapturedCookie("sp_key", "my_sp_key", ".spotify.com")
        )
        val result = DesktopBrowserCookieCapture.extractSpotifyCookies(valid)
        assertNotNull(result)
        assertEquals("AQB_OPEN_SPOTIFY_DOMAIN_987", result!!.spDc)
        assertEquals("my_sp_key", result.spKey)
    }

    @Test
    fun extractYouTubeCookies_requiresYouTubeDomainAndSessionAndPrioritizesMusicDomain() {
        val googleOnly = listOf(
            CapturedCookie("SAPISID", "123456789012/AbCdEf", ".google.com"),
            CapturedCookie("SID", "google_sid_value", ".google.com")
        )
        assertNull(DesktopBrowserCookieCapture.extractYouTubeCookies(googleOnly, hasMusicYoutubePage = false))

        val ytCookies = listOf(
            CapturedCookie("SAPISID", "root_google_sapisid_value", ".google.com"),
            CapturedCookie("SAPISID", "yt_root_sapisid_value", ".youtube.com"),
            CapturedCookie("SAPISID", "yt_music_sapisid_value", "music.youtube.com"),
            CapturedCookie("__Secure-3PAPISID", "secure_3p_value_12345", ".youtube.com"),
            CapturedCookie("SID", "yt_session_sid", ".youtube.com"),
            CapturedCookie("CONSENT", "YES+", ".youtube.com")
        )

        val result = DesktopBrowserCookieCapture.extractYouTubeCookies(ytCookies, hasMusicYoutubePage = true)
        assertNotNull(result)
        assertEquals("yt_music_sapisid_value", result!!.sapisid)
        assertTrue(result.cookieHeader.contains("SAPISID=yt_music_sapisid_value"))
        assertTrue(result.cookieHeader.contains("__Secure-3PAPISID=secure_3p_value_12345"))
        assertTrue(result.cookieHeader.contains("SID=yt_session_sid"))
    }
}

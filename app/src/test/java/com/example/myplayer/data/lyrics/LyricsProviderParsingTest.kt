package com.example.myplayer.data.lyrics

import com.example.myplayer.data.lyrics.LyricsMatching.optNonBlankString
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsProviderParsingTest {

    @Test
    fun `json null values are never converted to literal null strings`() {
        val json = JSONObject("""{"plainLyrics": "Hello world", "syncedLyrics": null}""")
        assertEquals("Hello world", json.optNonBlankString("plainLyrics"))
        assertNull(json.optNonBlankString("syncedLyrics"))
    }

    @Test
    fun `cleaning preserves real song titles and band names`() {
        assertEquals("Song 2", LyricsMatching.cleanTrackTitle("Song 2", "Blur"))
        assertEquals("Your Song", LyricsMatching.cleanTrackTitle("Your Song (Remastered 2016)", "Elton John"))
        assertEquals("Video Games", LyricsMatching.cleanTrackTitle("Video Games (Official Video)", "Lana Del Rey"))
        assertEquals("911 / Mr. Lonely", LyricsMatching.cleanTrackTitle("911 / Mr. Lonely", "Tyler, The Creator"))
        assertEquals("Simon & Garfunkel", LyricsMatching.cleanArtistName("Simon & Garfunkel - Topic"))
        assertEquals("Tyler, The Creator", LyricsMatching.cleanArtistName("Tyler, The Creator Official"))
    }

    @Test
    fun `upload title splitting extracts artist when artist is label`() {
        val (title, artist) = LyricsMatching.extractUploadTitleAndArtist(
            "Arijit Singh - Tum Hi Ho (Official Video)",
            "T-Series"
        )
        assertEquals("Tum Hi Ho", title)
        assertEquals("Arijit Singh", artist)
    }

    @Test
    fun `candidate matching enforces version parity and artist overlap`() {
        assertTrue(
            LyricsMatching.matchesCandidate(
                wantedTitle = "Cruel Summer",
                wantedArtist = "Taylor Swift",
                wantedDurationMs = 178_000L,
                candTitle = "Cruel Summer",
                candArtist = "Taylor Swift",
                candDurationMs = 179_000L
            )
        )
        assertFalse(
            LyricsMatching.matchesCandidate(
                wantedTitle = "Cruel Summer",
                wantedArtist = "Taylor Swift",
                wantedDurationMs = 178_000L,
                candTitle = "Cruel Summer (Live from Eras)",
                candArtist = "Taylor Swift",
                candDurationMs = 178_000L
            )
        )
    }

    @Test
    fun `kugou krc decryption produces word-synced enhanced lrc`() {
        val rawKrc = "[1000,2000]<0,500,0>Hello <500,600,0>world\n"
        val deflater = Deflater()
        deflater.setInput(rawKrc.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            compressed.write(buf, 0, count)
        }
        deflater.end()

        val key = byteArrayOf(
            0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2d, 0xce.toByte(), 0xd2.toByte(), 0x6e, 0x69
        )
        val compressedBytes = compressed.toByteArray()
        val payload = ByteArray(4 + compressedBytes.size)
        payload[0] = 'k'.code.toByte()
        payload[1] = 'r'.code.toByte()
        payload[2] = 'c'.code.toByte()
        payload[3] = '1'.code.toByte()
        for (i in compressedBytes.indices) {
            payload[4 + i] = (compressedBytes[i].toInt() xor key[i % key.size].toInt()).toByte()
        }

        val lrc = LyricsMatching.decryptKugouKrc(payload)
        assertEquals("[00:01.00] <00:01.00>Hello <00:01.50>world", lrc)
    }

    @Test
    fun `netease yrc and simpmusic rich json decode to word-synced lrc`() {
        val yrc = "[5000,1500](5000,400,0)Good (5400,600,0)night"
        assertEquals(
            "[00:05.00] <00:05.00>Good <00:05.40>night",
            LyricsMatching.convertNetEaseYrcToEnhancedLrc(yrc)
        )

        val simpJson = """[{"ts":12.5,"te":14.0,"x":"Rise up","l":[{"c":"Rise","o":0.0},{"c":"up","o":0.5}]}]"""
        assertEquals(
            "[00:12.50] <00:12.50>Rise <00:13.00>up",
            LyricsMatching.convertSimpRichJsonToEnhancedLrc(simpJson)
        )
    }

    @Test
    fun `placeholder and untimed timeline guards reject garbage`() {
        assertTrue(LyricsMatching.isPlaceholderLyrics("null"))
        assertTrue(LyricsMatching.isPlaceholderLyrics("纯音乐，请欣赏"))
        assertFalse(LyricsMatching.isPlaceholderLyrics("Real lyrics line"))

        val fakeTimed = listOf(
            RichLyricLine(0L, "Line 1"),
            RichLyricLine(0L, "Line 2"),
            RichLyricLine(0L, "Line 3"),
            RichLyricLine(0L, "Line 4")
        )
        assertFalse(LyricsMatching.isTimelinePlausible(fakeTimed, 180_000L))
    }
}

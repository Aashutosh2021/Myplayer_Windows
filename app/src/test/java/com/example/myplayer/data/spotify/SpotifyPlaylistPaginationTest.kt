package com.example.myplayer.data.spotify

import com.example.myplayer.data.spotify.SpotifyIntegrationManager.Companion.PlaylistPageResult
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyPlaylistPaginationTest {

    private fun seed(idx: Int): SpotifyTrackSeed = SpotifyTrackSeed(
        id = "track_${idx.toString().padStart(3, '0')}",
        title = "Song $idx",
        artist = "Artist $idx",
        durationMs = 180_000L + idx,
        weight = 1.0f
    )

    @Test
    fun collectPaginatedPlaylist_collectsAllPagesOver100TracksInOrder() = runBlocking {
        val allTracks = (0 until 250).map { seed(it) }
        val requestedOffsets = mutableListOf<Int>()

        val (title, result) = SpotifyIntegrationManager.collectPaginatedPlaylist(
            pageSize = 100,
            maxTracks = 500,
            pageDelayMs = 0L
        ) { offset, limit ->
            requestedOffsets.add(offset)
            val slice = allTracks.drop(offset).take(limit)
            PlaylistPageResult(
                title = if (offset == 0) "Mega Playlist" else null,
                tracks = slice,
                rawItemCount = slice.size,
                totalCount = allTracks.size,
                hasMoreHint = null
            )
        }

        assertEquals("Mega Playlist", title)
        assertEquals(listOf(0, 100, 200), requestedOffsets)
        assertEquals(250, result.size)
        assertEquals("track_000", result.first().id)
        assertEquals("track_249", result.last().id)
    }

    @Test
    fun collectPaginatedPlaylist_advancesByRawItemCountWhenEntriesSkipped() = runBlocking {
        val requestedOffsets = mutableListOf<Int>()

        val (_, result) = SpotifyIntegrationManager.collectPaginatedPlaylist(
            pageSize = 100,
            maxTracks = 500,
            pageDelayMs = 0L
        ) { offset, _ ->
            requestedOffsets.add(offset)
            when (offset) {
                0 -> PlaylistPageResult(
                    title = "Mixed Playlist",
                    tracks = (0 until 92).map { seed(it) },
                    rawItemCount = 100,
                    totalCount = 130,
                    hasMoreHint = null
                )
                100 -> PlaylistPageResult(
                    title = null,
                    tracks = (100 until 130).map { seed(it) },
                    rawItemCount = 30,
                    totalCount = 130,
                    hasMoreHint = null
                )
                else -> error("Unexpected offset $offset")
            }
        }

        assertEquals(listOf(0, 100), requestedOffsets)
        assertEquals(122, result.size)
        assertEquals("track_091", result[91].id)
        assertEquals("track_100", result[92].id)
    }

    @Test
    fun collectPaginatedPlaylist_stopsOnZeroRawItemsAndRespectsMaxTracks() = runBlocking {
        var calls = 0
        val (_, emptyResult) = SpotifyIntegrationManager.collectPaginatedPlaylist(
            pageSize = 100,
            maxTracks = 500,
            pageDelayMs = 0L
        ) { _, _ ->
            calls++
            PlaylistPageResult(
                title = null,
                tracks = emptyList(),
                rawItemCount = 0,
                totalCount = 300,
                hasMoreHint = true
            )
        }
        assertEquals(1, calls)
        assertTrue(emptyResult.isEmpty())

        val (_, cappedResult) = SpotifyIntegrationManager.collectPaginatedPlaylist(
            pageSize = 100,
            maxTracks = 150,
            pageDelayMs = 0L
        ) { offset, limit ->
            val slice = (offset until offset + limit).map { seed(it) }
            PlaylistPageResult(
                title = "Huge",
                tracks = slice,
                rawItemCount = slice.size,
                totalCount = 1000,
                hasMoreHint = true
            )
        }
        assertEquals(150, cappedResult.size)
    }

    @Test
    fun parseGraphQlPlaylistPage_extractsTitleTotalAndSkipsInvalidEntries() {
        val validItem = JSONObject().put(
            "itemV2",
            JSONObject().put(
                "data",
                JSONObject()
                    .put("uri", "spotify:track:abc123def456ghi789jk")
                    .put("name", "Test Track")
                    .put("duration", JSONObject().put("totalMilliseconds", 205_000L))
                    .put(
                        "artists",
                        JSONObject().put(
                            "items",
                            JSONArray().put(
                                JSONObject().put("profile", JSONObject().put("name", "Test Artist"))
                            )
                        )
                    )
            )
        )
        val invalidEpisode = JSONObject().put(
            "itemV2",
            JSONObject().put(
                "data",
                JSONObject()
                    .put("uri", "spotify:episode:ep12345678901234567890")
                    .put("name", "Podcast Episode")
            )
        )
        val root = JSONObject().put(
            "data",
            JSONObject().put(
                "playlistV2",
                JSONObject()
                    .put("name", "My Big Mix")
                    .put(
                        "content",
                        JSONObject()
                            .put("totalCount", 185)
                            .put("items", JSONArray().put(validItem).put(invalidEpisode))
                    )
            )
        )

        val page = SpotifyIntegrationManager.parseGraphQlPlaylistPage(root)
        assertEquals("My Big Mix", page.title)
        assertEquals(185, page.totalCount)
        assertEquals(2, page.rawItemCount)
        assertEquals(1, page.tracks.size)
        assertEquals("abc123def456ghi789jk", page.tracks[0].id)
        assertEquals("Test Track", page.tracks[0].title)
        assertEquals("Test Artist", page.tracks[0].artist)
        assertNull(page.hasMoreHint)
    }

    @Test
    fun parseRestPlaylistPage_handlesNextAndNullTracks() {
        val valid = JSONObject().put(
            "track",
            JSONObject()
                .put("id", "restTrack001")
                .put("name", "Rest Song")
                .put("duration_ms", 190_000L)
                .put("artists", JSONArray().put(JSONObject().put("name", "Rest Artist")))
        )
        val nullTrack = JSONObject().put("track", JSONObject.NULL)
        val pageWithNext = SpotifyIntegrationManager.parseRestPlaylistPage(
            JSONObject()
                .put("total", 220)
                .put("next", "https://api.spotify.com/v1/playlists/x/tracks?offset=100&limit=100")
                .put("items", JSONArray().put(valid).put(nullTrack))
        )
        assertEquals(220, pageWithNext.totalCount)
        assertEquals(2, pageWithNext.rawItemCount)
        assertEquals(1, pageWithNext.tracks.size)
        assertEquals(true, pageWithNext.hasMoreHint)

        val lastPage = SpotifyIntegrationManager.parseRestPlaylistPage(
            JSONObject()
                .put("total", 102)
                .put("next", JSONObject.NULL)
                .put("items", JSONArray().put(valid))
        )
        assertFalse(lastPage.hasMoreHint == true)
    }
}

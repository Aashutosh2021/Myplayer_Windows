package com.example.myplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import com.example.myplayer.data.local.dao.CachedLyricsDao
import com.example.myplayer.data.local.entity.CachedLyricsEntity
import com.example.myplayer.data.lyrics.LyricsMatching.optNonBlankString
import com.example.myplayer.data.online.InnertubeApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Base64
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class WordTimestamp(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

data class RichLyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<WordTimestamp> = emptyList(),
    val sectionTag: String? = null // e.g., "Intro", "Verse 1", "Chorus", "Bridge", "Outro"
)

data class LyricsResult(
    val plainLyrics: String?,
    val syncedLyrics: String?,   // LRC format: "[mm:ss.xx] line" (may include <mm:ss.xx> word tags)
    val trackName: String,
    val artistName: String,
    val sourceProvider: String = "LRCLIB",
    val richLines: List<RichLyricLine> = emptyList()
)

sealed class LyricsState {
    object Idle : LyricsState()
    object Loading : LyricsState()
    data class Found(val result: LyricsResult) : LyricsState()
    data class NotFound(val reason: String) : LyricsState()
}

/**
 * Multi-Source Quality-Ranked Lyrics Repository:
 * 1. Room SQLite Cache (CachedLyricsDao) & Local Companion .lrc / Embedded Tags (ID3 SYLT/USLT, FLAC/OGG, MP4)
 * 2. Tier 1 Concurrent Race: BiniLyrics + lrc.red (ISRC Apple TTML), BetterLyrics, LyricsPlus, Unison, SimpMusic, LRCLIB
 * 3. Tier 2 Synced Fallbacks: NetEase (YRC/LRC), KuGou (HTTPS + KRC), YouTube Music MPLYt + Manual Captions
 * 4. Tier 3 Last-Resort Plain Fallback: Genius
 */
@Singleton
class LyricsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val cachedLyricsDao: CachedLyricsDao,
    private val innertubeApi: InnertubeApi?
) {
    constructor(
        context: Context,
        okHttpClient: OkHttpClient,
        cachedLyricsDao: CachedLyricsDao
    ) : this(context, okHttpClient, cachedLyricsDao, null)

    companion object {
        private const val TAG = "LyricsRepository"
        private const val LRCLIB_BASE_URL = "https://lrclib.net/api"
        private const val BETTER_LYRICS_API = "https://lyrics-api.boidu.dev/getLyrics"
        private const val BETTER_LYRICS_TTML_API = "https://lyrics-api.boidu.dev/ttml/getLyrics"
        private const val BINI_LYRICS_API = "https://lyrics-api.binimum.org/"
        private const val LRC_RED_BASE = "https://lrc.red/"
        private const val UNISON_API = "https://unison.betterlyrics.org/lyrics"
        private const val SIMPMUSIC_API = "https://api-lyrics.simpmusic.org/v1"
        private const val NETEASE_API = "https://music.163.com/api"
        private const val KUGOU_SEARCH_API = "https://mobileservice.kugou.com/api/v3/search/song"
        private const val KUGOU_LYRICS_API = "https://lyrics.kugou.com"
        private const val GENIUS_SEARCH_API = "https://genius.com/api/search/multi"
        private val LYRICS_PLUS_SERVERS = listOf(
            "https://lyricsplus.binimum.org",
            "https://lyricsplus.prjktla.my.id",
            "https://lyricsplus.atomix.one"
        )
        private const val USER_AGENT = "MyPlayer/7.2 (https://myplayertelemetry.vercel.app)"
        private const val GENIUS_USER_AGENT = "MyPlayer/7.2"
        private val ISRC_REGEX = Regex("^[A-Z]{2}[A-Z0-9]{3}\\d{7}$")

        private val LRC_LINE_REGEX = Regex("""^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)$""")
        private val WORD_TAG_REGEX = Regex("""<(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?>\s*([^<]+)""")
        private val SECTION_HEADER_REGEX = Regex("""^\[(verse|chorus|pre-chorus|post-chorus|bridge|intro|outro|hook|interlude|refrain|solo|instrumental)[^\]]*\]$""", RegexOption.IGNORE_CASE)
        private val YT_VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    }

    private val lastGoodLyricsPlusServer = AtomicReference<String?>(null)
    private val betterLyrics401Cache: MutableSet<String> = Collections.synchronizedSet(
        object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 256
        }.let { Collections.newSetFromMap(it) }
    )

    suspend fun fetchLyrics(
        songId: String,
        trackName: String,
        artistName: String,
        durationSeconds: Int = 0,
        albumName: String? = null,
        localPath: String? = null
    ): LyricsResult? = withContext(Dispatchers.IO) {
        val cleanId = songId.removePrefix("online://").removePrefix("spotify:track:").trim()
        val (cleanTrack, cleanArtist) = LyricsMatching.extractUploadTitleAndArtist(trackName, artistName)
        val validAlbum = LyricsMatching.sanitizeAlbumName(albumName)
        val durationMs = durationSeconds.coerceAtLeast(0) * 1000L

        // 1. Check Room SQLite cache first (ignoring poisoned/placeholder entries from legacy builds)
        try {
            val cached = cachedLyricsDao.getLyricsForSong(songId)
                ?: cachedLyricsDao.getLyricsForSong(cleanId)
                ?: if (artistName.isNotBlank()) cachedLyricsDao.getLyricsForSongOrMetadata(cleanId, trackName, artistName) else null
                ?: if (cleanArtist.isNotBlank()) cachedLyricsDao.getLyricsForSongOrMetadata(cleanId, cleanTrack, cleanArtist) else null

            if (cached != null) {
                val cachedSynced = cached.syncedLyrics?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
                val cachedPlain = cached.plainLyrics?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
                if (cachedSynced != null || cachedPlain != null) {
                    val rich = cachedSynced?.let { parseRichSyncedLyrics(it) } ?: emptyList()
                    return@withContext LyricsResult(
                        plainLyrics = cachedPlain,
                        syncedLyrics = cachedSynced,
                        trackName = cached.trackName,
                        artistName = cached.artistName,
                        sourceProvider = "Offline Cache",
                        richLines = rich
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading Room lyrics cache for $songId", e)
        }

        // 2. Offline Fallback: Companion .lrc files & Embedded ID3/MP4/FLAC/OGG tags
        readLocalOfflineLyrics(songId, trackName, artistName, localPath)?.let { return@withContext it }

        // 3. Tier 1 Parallel Race (each provider owns its own timeout so slow ones never starve fast ones)
        val tier1Candidates = coroutineScope {
            val jobs = listOf(
                async { withTimeoutOrNull(6_000L) { fetchFromBiniAndLrcRed(cleanTrack, cleanArtist, validAlbum, durationMs) } },
                async { withTimeoutOrNull(4_500L) { fetchFromBetterLyrics(cleanTrack, cleanArtist, durationMs) } },
                async { withTimeoutOrNull(5_500L) { fetchFromLyricsPlus(cleanTrack, cleanArtist, durationMs, validAlbum) } },
                async {
                    if (YT_VIDEO_ID_REGEX.matches(cleanId)) {
                        withTimeoutOrNull(4_500L) { fetchFromUnison(cleanId, cleanTrack, cleanArtist, durationMs) }
                    } else null
                },
                async {
                    if (YT_VIDEO_ID_REGEX.matches(cleanId)) {
                        withTimeoutOrNull(5_000L) { fetchFromSimpMusic(cleanId, cleanTrack, cleanArtist, durationMs) }
                    } else null
                },
                async { withTimeoutOrNull(7_000L) { fetchLyricsFromLrcLib(trackName, artistName, cleanTrack, cleanArtist, durationSeconds, validAlbum) } }
            )
            jobs.awaitAll()
        }

        var bestOnline = pickBestResult(tier1Candidates, durationMs)

        // 4. Tier 2 Synced Fallbacks: run if Tier 1 failed or returned only plain lyrics
        if (bestOnline == null || resultTierRank(bestOnline) < 200) {
            val tier2Candidates = coroutineScope {
                val jobs = listOf(
                    async { withTimeoutOrNull(5_500L) { fetchFromNetEase(cleanTrack, cleanArtist, durationMs) } },
                    async { withTimeoutOrNull(5_500L) { fetchFromKuGou(cleanTrack, cleanArtist, durationMs) } },
                    async {
                        if (YT_VIDEO_ID_REGEX.matches(cleanId)) {
                            withTimeoutOrNull(5_500L) { fetchFromYouTubeMusic(cleanId, cleanTrack, cleanArtist, durationMs) }
                        } else null
                    }
                )
                jobs.awaitAll()
            }
            bestOnline = pickBestResult(listOf(bestOnline) + tier2Candidates, durationMs)
        }

        // 5. Tier 3 Last-Resort Plain Fallback: Genius (only when zero lyrics found anywhere)
        if (bestOnline == null) {
            val geniusHit = withTimeoutOrNull(5_000L) { fetchFromGenius(cleanTrack, cleanArtist, trackName, artistName) }
            bestOnline = pickBestResult(listOf(geniusHit), durationMs)
        }

        if (bestOnline != null) {
            cacheResultInRoom(songId, cleanId, trackName, artistName, bestOnline)
        }

        return@withContext bestOnline
    }

    private fun resultTierRank(result: LyricsResult): Int {
        return when {
            result.richLines.any { it.words.isNotEmpty() } -> 300
            result.richLines.isNotEmpty() || !result.syncedLyrics.isNullOrBlank() -> 200
            !result.plainLyrics.isNullOrBlank() -> 100
            else -> 0
        }
    }

    private fun providerPreferenceBonus(source: String): Int = when {
        source.contains("lrc.red", ignoreCase = true) || source.contains("Bini", ignoreCase = true) -> 10
        source.contains("BetterLyrics", ignoreCase = true) -> 9
        source.contains("LyricsPlus", ignoreCase = true) -> 8
        source.contains("Unison", ignoreCase = true) -> 7
        source.contains("SimpMusic", ignoreCase = true) -> 6
        source.contains("LRCLIB", ignoreCase = true) -> 5
        source.contains("YouTube", ignoreCase = true) -> 4
        source.contains("KuGou", ignoreCase = true) -> 3
        source.contains("NetEase", ignoreCase = true) -> 2
        else -> 1
    }

    private fun normalizeAndValidateCandidate(candidate: LyricsResult?, durationMs: Long): LyricsResult? {
        if (candidate == null) return null
        val cleanedSynced = candidate.syncedLyrics?.let { LyricsMatching.stripLeadingCreditLines(it) }
            ?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
        val parsedRich = if (cleanedSynced != null) parseRichSyncedLyrics(cleanedSynced) else emptyList()
        val syncPlausible = parsedRich.isNotEmpty() && LyricsMatching.isTimelinePlausible(parsedRich, durationMs)
        val validSynced = if (syncPlausible) cleanedSynced else null
        val validRich = if (syncPlausible) parsedRich else emptyList()
        val derivedPlain = if (validRich.isNotEmpty()) validRich.joinToString("\n") { it.text } else null
        val validPlain = (candidate.plainLyrics ?: derivedPlain)
            ?.let { LyricsMatching.stripLeadingCreditLines(it) }
            ?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
        if (validSynced == null && validPlain == null) return null
        return candidate.copy(
            plainLyrics = validPlain,
            syncedLyrics = validSynced,
            richLines = validRich
        )
    }

    private fun pickBestResult(candidates: List<LyricsResult?>, durationMs: Long): LyricsResult? {
        return candidates
            .mapNotNull { normalizeAndValidateCandidate(it, durationMs) }
            .maxByOrNull { resultTierRank(it) * 20 + providerPreferenceBonus(it.sourceProvider) }
    }

    private suspend fun executeCancellableString(request: Request): Pair<Int, String?> {
        val call = okHttpClient.newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWith(Result.success(-1 to null))
                }
                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use { r ->
                            val body = if (r.isSuccessful) r.body?.string() else null
                            r.code to body
                        }
                    }.getOrDefault(-1 to null)
                    if (cont.isActive) cont.resumeWith(Result.success(result))
                }
            })
        }
    }

    private suspend fun cacheResultInRoom(
        songId: String,
        cleanId: String,
        trackName: String,
        artistName: String,
        result: LyricsResult
    ) {
        try {
            val cleanSynced = result.syncedLyrics?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
            val cleanPlain = result.plainLyrics?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
            if (cleanSynced == null && cleanPlain == null) return

            val entity = CachedLyricsEntity(
                songId = songId,
                plainLyrics = cleanPlain,
                syncedLyrics = cleanSynced,
                trackName = trackName.ifBlank { result.trackName },
                artistName = artistName.ifBlank { result.artistName }
            )
            cachedLyricsDao.insertLyrics(entity)
            if (cleanId.isNotBlank() && cleanId != songId) {
                cachedLyricsDao.insertLyrics(entity.copy(songId = cleanId))
            }
            val lrcText = cleanSynced ?: cleanPlain
            if (!lrcText.isNullOrBlank()) {
                saveOfflineLrcFile(cleanId.ifBlank { songId }, lrcText)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed caching lyrics for $songId", e)
        }
    }

    fun saveOfflineLrcFile(songId: String, lrcText: String): File? {
        if (songId.isBlank() || LyricsMatching.isPlaceholderLyrics(lrcText)) return null
        val cleanId = songId.removePrefix("online://").removePrefix("spotify:track:").removePrefix("spotify:").trim()
        if (cleanId.isBlank()) return null
        return try {
            val lyricsDir = File(context.filesDir, "lyrics").apply { mkdirs() }
            val outFile = File(lyricsDir, "$cleanId.lrc")
            outFile.writeText(lrcText)
            outFile
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving offline .lrc for $cleanId", e)
            null
        }
    }

    private suspend fun fetchFromBiniAndLrcRed(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long
    ): LyricsResult? {
        if (title.isBlank()) return null
        try {
            val urlBuilder = BINI_LYRICS_API.toHttpUrlOrNull()?.newBuilder() ?: return null
            urlBuilder.addQueryParameter("track", title)
            if (artist.isNotBlank()) urlBuilder.addQueryParameter("artist", artist)
            if (!album.isNullOrBlank()) urlBuilder.addQueryParameter("album", album)
            if (durationMs > 0L) urlBuilder.addQueryParameter("duration", (durationMs / 1000).toString())

            val (code, body) = executeCancellableString(
                Request.Builder().url(urlBuilder.build()).header("User-Agent", USER_AGENT).build()
            )
            if (code == 200 && !body.isNullOrBlank()) {
                val results = JSONObject(body).optJSONArray("results")
                var resolvedIsrc: String? = null
                if (results != null) {
                    for (i in 0 until results.length()) {
                        val hit = results.optJSONObject(i) ?: continue
                        val cTitle = hit.optNonBlankString("track_name")
                        val cArtist = hit.optNonBlankString("artist_name")
                        val cDurMs = hit.optInt("duration", 0).takeIf { it > 0 }?.times(1000L)
                        if (cTitle != null && !LyricsMatching.matchesCandidate(
                                title, artist, durationMs, cTitle, cArtist, cDurMs, toleranceMs = 6_000L
                            )
                        ) continue

                        val isrc = hit.optNonBlankString("isrc")?.uppercase()?.replace("-", "")
                        if (resolvedIsrc == null && isrc != null && ISRC_REGEX.matches(isrc)) {
                            resolvedIsrc = isrc
                        }
                        val lyricsUrl = hit.optNonBlankString("lyricsUrl")
                        if (lyricsUrl != null) {
                            fetchTtmlFromUrl(lyricsUrl, title, artist, "BiniLyrics (Word-Sync)")?.let { return it }
                        }
                    }
                }
                if (resolvedIsrc != null) {
                    fetchTtmlFromUrl("${LRC_RED_BASE}s/$resolvedIsrc.ttml", title, artist, "lrc.red (ISRC)")
                        ?.let { return it }
                }
            }

            // Fallback: lrc.red text search
            val query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
            val searchUrl = "${LRC_RED_BASE}search.json".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("q", query)
                ?.build() ?: return null
            val (sCode, sBody) = executeCancellableString(
                Request.Builder().url(searchUrl).header("User-Agent", USER_AGENT).build()
            )
            if (sCode == 200 && !sBody.isNullOrBlank()) {
                val hits = JSONObject(sBody).optJSONArray("hits") ?: return null
                for (i in 0 until minOf(hits.length(), 8)) {
                    val h = hits.optJSONObject(i) ?: continue
                    val isrc = h.optNonBlankString("isrc")?.uppercase()?.replace("-", "") ?: continue
                    if (!ISRC_REGEX.matches(isrc)) continue
                    val cTitle = h.optNonBlankString("title")
                    val cArtist = h.optNonBlankString("artist")
                    val cDurMs = h.optDouble("duration", 0.0).takeIf { it > 0 }?.times(1000.0)?.toLong()
                    if (!LyricsMatching.matchesCandidate(title, artist, durationMs, cTitle, cArtist, cDurMs, toleranceMs = 5_000L)) {
                        continue
                    }
                    fetchTtmlFromUrl("${LRC_RED_BASE}s/$isrc.ttml", cTitle ?: title, cArtist ?: artist, "lrc.red (ISRC)")
                        ?.let { return it }
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private suspend fun fetchTtmlFromUrl(
        url: String,
        title: String,
        artist: String,
        providerName: String
    ): LyricsResult? {
        val (code, ttml) = executeCancellableString(
            Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/ttml+xml, application/xml, text/plain, */*")
                .build()
        )
        if (code != 200 || ttml.isNullOrBlank() || !ttml.contains("<tt", ignoreCase = true)) return null
        val lrcLines = parseTtmlToEnhancedLrc(ttml)
        if (lrcLines.isEmpty()) return null
        val syncedText = lrcLines.joinToString("\n")
        val rich = parseRichSyncedLyrics(syncedText)
        val plainText = rich.joinToString("\n") { it.text }
        return LyricsResult(
            plainLyrics = plainText,
            syncedLyrics = syncedText,
            trackName = title,
            artistName = artist,
            sourceProvider = providerName,
            richLines = rich
        )
    }

    private suspend fun fetchFromBetterLyrics(title: String, artist: String, durationMs: Long): LyricsResult? {
        if (title.isBlank()) return null
        val cacheKey = "${title.lowercase()}|${artist.lowercase()}"
        if (cacheKey in betterLyrics401Cache) return null

        val endpoints = listOf(BETTER_LYRICS_API, BETTER_LYRICS_TTML_API)
        val tryDurations = if (durationMs > 0L) listOf(durationMs, 0L) else listOf(0L)

        for (endpoint in endpoints) {
            for (dur in tryDurations) {
                val urlBuilder = endpoint.toHttpUrlOrNull()?.newBuilder() ?: continue
                urlBuilder.addQueryParameter("s", title)
                if (artist.isNotBlank()) urlBuilder.addQueryParameter("a", artist)
                if (dur > 0L) urlBuilder.addQueryParameter("d", (dur / 1000).toString())

                val req = Request.Builder()
                    .url(urlBuilder.build())
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
                val (code, body) = executeCancellableString(req)
                if (code == 401) {
                    betterLyrics401Cache.add(cacheKey)
                    return null
                }
                if (code == 200 && !body.isNullOrBlank()) {
                    val json = runCatching { JSONObject(body) }.getOrNull() ?: continue
                    val ttml = json.optNonBlankString("ttml")
                        ?: json.optNonBlankString("lyrics")
                        ?: continue
                    if (ttml.contains("<tt", ignoreCase = true)) {
                        val lrcLines = parseTtmlToEnhancedLrc(ttml)
                        if (lrcLines.isNotEmpty()) {
                            val syncedText = lrcLines.joinToString("\n")
                            val rich = parseRichSyncedLyrics(syncedText)
                            return LyricsResult(
                                plainLyrics = rich.joinToString("\n") { it.text },
                                syncedLyrics = syncedText,
                                trackName = title,
                                artistName = artist,
                                sourceProvider = "BetterLyrics (Word-Sync)",
                                richLines = rich
                            )
                        }
                    } else if (parseSyncedLyrics(ttml).isNotEmpty()) {
                        val rich = parseRichSyncedLyrics(ttml)
                        return LyricsResult(
                            plainLyrics = rich.joinToString("\n") { it.text },
                            syncedLyrics = ttml,
                            trackName = title,
                            artistName = artist,
                            sourceProvider = "BetterLyrics",
                            richLines = rich
                        )
                    }
                }
            }
        }
        return null
    }

    private suspend fun fetchFromLyricsPlus(title: String, artist: String, durationMs: Long, album: String?): LyricsResult? {
        if (title.isBlank()) return null
        val orderedServers = buildList {
            lastGoodLyricsPlusServer.get()?.let { add(it) }
            LYRICS_PLUS_SERVERS.forEach { if (it !in this) add(it) }
        }
        return coroutineScope {
            val deferreds = orderedServers.map { server ->
                async {
                    val urlBuilder = "$server/v2/lyrics/get".toHttpUrlOrNull()?.newBuilder() ?: return@async null
                    urlBuilder.addQueryParameter("title", title)
                    if (artist.isNotBlank()) urlBuilder.addQueryParameter("artist", artist)
                    if (durationMs > 0) urlBuilder.addQueryParameter("duration", (durationMs / 1000).toString())
                    if (!album.isNullOrBlank()) urlBuilder.addQueryParameter("album", album)

                    val (code, body) = executeCancellableString(
                        Request.Builder().url(urlBuilder.build()).header("User-Agent", USER_AGENT).build()
                    )
                    if (code != 200 || body.isNullOrBlank()) return@async null
                    val parsed = parseLyricsPlusResponse(body, title, artist)
                    if (parsed != null) {
                        lastGoodLyricsPlusServer.set(server)
                    }
                    parsed
                }
            }
            pickBestResult(deferreds.awaitAll(), durationMs)
        }
    }

    private fun parseLyricsPlusResponse(body: String, title: String, artist: String): LyricsResult? {
        return runCatching {
            val json = JSONObject(body)
            val lyricsArray = json.optJSONArray("lyrics")
            val sbSynced = StringBuilder()
            val sbPlain = StringBuilder()

            if (lyricsArray != null && lyricsArray.length() > 0) {
                for (i in 0 until lyricsArray.length()) {
                    val item = lyricsArray.optJSONObject(i) ?: continue
                    val startTimeMs = item.optLong("time", -1L)
                    val text = LyricsMatching.unescapeEntities(item.optNonBlankString("text").orEmpty()).trim()
                    val syllabus = item.optJSONArray("syllabus")

                    if (syllabus != null && syllabus.length() > 0 && startTimeMs >= 0L) {
                        val wordLine = StringBuilder(formatLrcTimestamp(startTimeMs)).append(" ")
                        val lineTextSb = StringBuilder()
                        for (wIdx in 0 until syllabus.length()) {
                            val wObj = syllabus.optJSONObject(wIdx) ?: continue
                            val wTime = wObj.optLong("time", -1L)
                            val wText = LyricsMatching.unescapeEntities(wObj.optNonBlankString("text").orEmpty()).trim()
                            if (wTime >= 0L && wText.isNotEmpty()) {
                                wordLine.append(formatWordTimestamp(wTime)).append(wText).append(" ")
                                if (lineTextSb.isNotEmpty()) lineTextSb.append(" ")
                                lineTextSb.append(wText)
                            }
                        }
                        val assembled = lineTextSb.toString().ifBlank { text }
                        if (assembled.isNotBlank()) {
                            sbPlain.append(assembled).append("\n")
                            sbSynced.append(wordLine.toString().trim()).append("\n")
                        }
                    } else if (text.isNotBlank()) {
                        sbPlain.append(text).append("\n")
                        if (startTimeMs >= 0L) {
                            sbSynced.append(formatLrcTimestamp(startTimeMs)).append(" ").append(text).append("\n")
                        }
                    }
                }
            }

            val syncedStr = sbSynced.toString().trim().takeIf { it.isNotBlank() }
                ?: json.optNonBlankString("syncedLyrics")
            val plainStr = sbPlain.toString().trim().takeIf { it.isNotBlank() }
                ?: json.optNonBlankString("plainLyrics")
            if (syncedStr == null && plainStr == null) return@runCatching null

            val rich = syncedStr?.let { parseRichSyncedLyrics(it) } ?: emptyList()
            val hasWords = rich.any { it.words.isNotEmpty() }
            LyricsResult(
                plainLyrics = plainStr,
                syncedLyrics = syncedStr,
                trackName = title,
                artistName = artist,
                sourceProvider = if (hasWords) "LyricsPlus (Word-Sync)" else "LyricsPlus",
                richLines = rich
            )
        }.getOrNull()
    }

    private suspend fun fetchFromUnison(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long
    ): LyricsResult? {
        return runCatching {
            val urlBuilder = UNISON_API.toHttpUrlOrNull()?.newBuilder() ?: return null
            urlBuilder.addQueryParameter("v", videoId)
            if (title.isNotBlank()) urlBuilder.addQueryParameter("song", title)
            if (artist.isNotBlank()) urlBuilder.addQueryParameter("artist", artist)
            if (durationMs > 0L) urlBuilder.addQueryParameter("duration", (durationMs / 1000).toString())

            val (code, body) = executeCancellableString(
                Request.Builder().url(urlBuilder.build()).header("User-Agent", USER_AGENT).build()
            )
            if (code != 200 || body.isNullOrBlank()) return null
            val data = JSONObject(body).optJSONObject("data") ?: return null
            if (data.optBoolean("hidden", false)) return null
            val confidence = data.optNonBlankString("confidence")
            val score = data.optDouble("effectiveScore", 0.0)
            val votes = data.optInt("voteCount", 0)
            if (confidence.equals("low", ignoreCase = true) && score <= 0.0 && votes <= 0) return null

            val format = data.optNonBlankString("format")?.lowercase()
            val lyricsBody = data.optNonBlankString("lyrics") ?: return null
            when (format) {
                "ttml" -> {
                    val lrc = parseTtmlToEnhancedLrc(lyricsBody).takeIf { it.isNotEmpty() }?.joinToString("\n")
                        ?: return null
                    val rich = parseRichSyncedLyrics(lrc)
                    LyricsResult(
                        plainLyrics = rich.joinToString("\n") { it.text },
                        syncedLyrics = lrc,
                        trackName = title,
                        artistName = artist,
                        sourceProvider = "Unison (Word-Sync)",
                        richLines = rich
                    )
                }
                "lrc" -> {
                    val rich = parseRichSyncedLyrics(lyricsBody)
                    if (rich.isEmpty()) return null
                    LyricsResult(
                        plainLyrics = rich.joinToString("\n") { it.text },
                        syncedLyrics = lyricsBody,
                        trackName = title,
                        artistName = artist,
                        sourceProvider = if (rich.any { it.words.isNotEmpty() }) "Unison (Word-Sync)" else "Unison",
                        richLines = rich
                    )
                }
                "plain" -> LyricsResult(
                    plainLyrics = lyricsBody,
                    syncedLyrics = null,
                    trackName = title,
                    artistName = artist,
                    sourceProvider = "Unison"
                )
                else -> null
            }
        }.getOrNull()
    }

    private suspend fun fetchFromSimpMusic(videoId: String, title: String, artist: String, durationMs: Long): LyricsResult? {
        try {
            val req = Request.Builder()
                .url("$SIMPMUSIC_API/$videoId")
                .header("User-Agent", "SimpMusicLyrics/1.0")
                .header("Accept", "application/json")
                .build()
            val (code, body) = executeCancellableString(req)
            if (code != 200 || body.isNullOrBlank()) return null
            val root = JSONObject(body)
            val dataArr = root.optJSONArray("data") ?: return null
            for (i in 0 until dataArr.length()) {
                val item = dataArr.optJSONObject(i) ?: continue
                val candDurSec = item.optInt("duration", item.optInt("durationSeconds", 0))
                if (durationMs > 0L && candDurSec > 0 && abs(durationMs / 1000L - candDurSec) > 15L) {
                    continue
                }
                val rawRich = item.optNonBlankString("richSyncLyrics")?.let { LyricsMatching.unescapeEntities(it) }
                val enhancedRich = rawRich?.let { r ->
                    if (r.trimStart().startsWith("[") && !r.trimStart().startsWith("[0")) {
                        LyricsMatching.convertSimpRichJsonToEnhancedLrc(r)
                    } else if (parseSyncedLyrics(r).isNotEmpty()) {
                        r
                    } else null
                }
                val synced = enhancedRich
                    ?: item.optNonBlankString("syncedLyrics")?.let { LyricsMatching.unescapeEntities(it) }
                val plain = (item.optNonBlankString("plainLyric") ?: item.optNonBlankString("plainLyrics"))
                    ?.let { LyricsMatching.unescapeEntities(it) }
                if (synced != null || plain != null) {
                    val rich = synced?.let { parseRichSyncedLyrics(it) } ?: emptyList()
                    return LyricsResult(
                        plainLyrics = plain ?: rich.joinToString("\n") { it.text }.takeIf { it.isNotBlank() },
                        syncedLyrics = synced,
                        trackName = title,
                        artistName = artist,
                        sourceProvider = if (rich.any { it.words.isNotEmpty() }) "SimpMusic (Word-Sync)" else "SimpMusic",
                        richLines = rich
                    )
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private suspend fun fetchFromNetEase(title: String, artist: String, durationMs: Long): LyricsResult? {
        if (title.isBlank()) return null
        try {
            val searchUrl = "$NETEASE_API/search/get".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("s", "$title $artist".trim())
                ?.addQueryParameter("type", "1")
                ?.addQueryParameter("limit", "8")
                ?.build() ?: return null
            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .header("Referer", "https://music.163.com/")
                .header("Cookie", "appver=2.9.7; os=pc")
                .build()
            val (sCode, sBody) = executeCancellableString(searchReq)
            if (sCode != 200 || sBody.isNullOrBlank()) return null
            val songs = JSONObject(sBody).optJSONObject("result")?.optJSONArray("songs") ?: return null
            if (songs.length() == 0) return null

            val candidateIds = mutableListOf<Long>()
            for (i in 0 until songs.length()) {
                val song = songs.optJSONObject(i) ?: continue
                val id = song.optLong("id", -1L).takeIf { it > 0L } ?: continue
                val cTitle = song.optNonBlankString("name")
                val cArtist = song.optJSONArray("artists")?.optJSONObject(0)?.optNonBlankString("name")
                    ?: song.optJSONArray("ar")?.optJSONObject(0)?.optNonBlankString("name")
                val cDurMs = song.optLong("duration", song.optLong("dt", 0L)).takeIf { it > 0L }
                if (LyricsMatching.matchesCandidate(title, artist, durationMs, cTitle, cArtist, cDurMs, toleranceMs = 10_000L)) {
                    candidateIds.add(id)
                }
            }

            for (neteaseId in candidateIds.take(3)) {
                val lrcUrl = "$NETEASE_API/song/lyric?id=$neteaseId&lv=1&yv=1"
                val lrcReq = Request.Builder()
                    .url(lrcUrl)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://music.163.com/")
                    .header("Cookie", "appver=2.9.7; os=pc")
                    .build()
                val (lCode, lBody) = executeCancellableString(lrcReq)
                if (lCode != 200 || lBody.isNullOrBlank()) continue
                val root = JSONObject(lBody)
                val yrcRaw = root.optJSONObject("yrc")?.optNonBlankString("lyric")
                val enhancedYrc = yrcRaw?.let { LyricsMatching.convertNetEaseYrcToEnhancedLrc(it) }
                val stdLrc = root.optJSONObject("lrc")?.optNonBlankString("lyric")
                    ?.let { LyricsMatching.stripLeadingCreditLines(LyricsMatching.unescapeEntities(it)) }
                val finalSynced = enhancedYrc ?: stdLrc
                if (finalSynced.isNullOrBlank() || LyricsMatching.isPlaceholderLyrics(finalSynced)) continue
                val rich = parseRichSyncedLyrics(finalSynced)
                if (rich.isEmpty()) continue
                return LyricsResult(
                    plainLyrics = rich.joinToString("\n") { it.text },
                    syncedLyrics = finalSynced,
                    trackName = title,
                    artistName = artist,
                    sourceProvider = if (enhancedYrc != null) "NetEase (Word-Sync)" else "NetEase",
                    richLines = rich
                )
            }
        } catch (_: Exception) {}
        return null
    }

    private suspend fun fetchFromKuGou(title: String, artist: String, durationMs: Long): LyricsResult? {
        if (title.isBlank()) return null
        try {
            val keyword = if (artist.isNotBlank()) "$artist - $title" else title
            // Step A: Look up verified candidate hash via mobile song search first, then direct lyric search
            val songHash = run {
                val sUrl = KUGOU_SEARCH_API.toHttpUrlOrNull()?.newBuilder()
                    ?.addQueryParameter("version", "9108")
                    ?.addQueryParameter("plat", "0")
                    ?.addQueryParameter("pagesize", "8")
                    ?.addQueryParameter("showtype", "0")
                    ?.addQueryParameter("keyword", keyword)
                    ?.build() ?: return@run null
                val (c, b) = executeCancellableString(Request.Builder().url(sUrl).header("User-Agent", USER_AGENT).build())
                if (c != 200 || b.isNullOrBlank()) return@run null
                val arr = JSONObject(b).optJSONObject("data")?.optJSONArray("info") ?: return@run null
                var picked: String? = null
                for (i in 0 until arr.length()) {
                    val info = arr.optJSONObject(i) ?: continue
                    val hash = info.optNonBlankString("hash") ?: continue
                    val cTitle = info.optNonBlankString("songname")
                    val cArtist = info.optNonBlankString("singername")
                    val cDurMs = info.optLong("duration", 0L).takeIf { it > 0L }?.times(1000L)
                    if (LyricsMatching.matchesCandidate(title, artist, durationMs, cTitle, cArtist, cDurMs, toleranceMs = 10_000L)) {
                        picked = hash
                        break
                    }
                }
                picked
            }

            val searchBuilder = "$KUGOU_LYRICS_API/search".toHttpUrlOrNull()?.newBuilder() ?: return null
            searchBuilder.addQueryParameter("ver", "1")
                .addQueryParameter("man", "yes")
                .addQueryParameter("client", "pc")
            if (songHash != null) {
                searchBuilder.addQueryParameter("hash", songHash)
            } else {
                searchBuilder.addQueryParameter("keyword", keyword)
                if (durationMs > 0L) searchBuilder.addQueryParameter("duration", durationMs.toString())
            }

            val (candCode, candBody) = executeCancellableString(
                Request.Builder().url(searchBuilder.build()).header("User-Agent", USER_AGENT).build()
            )
            if (candCode != 200 || candBody.isNullOrBlank()) return null
            val candidates = JSONObject(candBody).optJSONArray("candidates") ?: return null
            var pickedCand: JSONObject? = null
            for (i in 0 until candidates.length()) {
                val cand = candidates.optJSONObject(i) ?: continue
                val cTitle = cand.optNonBlankString("song")
                val cArtist = cand.optNonBlankString("singer")
                val cDurMs = cand.optLong("duration", 0L).takeIf { it > 0L }
                if (songHash != null || LyricsMatching.matchesCandidate(title, artist, durationMs, cTitle, cArtist, cDurMs, toleranceMs = 10_000L)) {
                    pickedCand = cand
                    break
                }
            }
            val candidate = pickedCand ?: return null
            val id = candidate.optNonBlankString("id") ?: return null
            val accessKey = candidate.optNonBlankString("accesskey") ?: return null

            // Prefer KRC (word-synced), fall back to LRC
            for (fmt in listOf("krc", "lrc")) {
                val dlUrl = "$KUGOU_LYRICS_API/download?ver=1&client=pc&id=$id&accesskey=$accessKey&fmt=$fmt&charset=utf8"
                val (dlCode, dlBody) = executeCancellableString(
                    Request.Builder().url(dlUrl).header("User-Agent", USER_AGENT).build()
                )
                if (dlCode != 200 || dlBody.isNullOrBlank()) continue
                val b64 = JSONObject(dlBody).optNonBlankString("content") ?: continue
                val rawBytes = Base64.getMimeDecoder().decode(b64)
                val decodedLrc = if (fmt == "krc") {
                    LyricsMatching.decryptKugouKrc(rawBytes)
                } else {
                    String(rawBytes, Charsets.UTF_8)
                }?.let { LyricsMatching.stripLeadingCreditLines(it) }
                if (decodedLrc.isNullOrBlank() || LyricsMatching.isPlaceholderLyrics(decodedLrc)) continue
                val rich = parseRichSyncedLyrics(decodedLrc)
                if (rich.isEmpty()) continue
                return LyricsResult(
                    plainLyrics = rich.joinToString("\n") { it.text },
                    syncedLyrics = decodedLrc,
                    trackName = title,
                    artistName = artist,
                    sourceProvider = if (fmt == "krc" && rich.any { it.words.isNotEmpty() }) "KuGou (Word-Sync)" else "KuGou",
                    richLines = rich
                )
            }
        } catch (_: Exception) {}
        return null
    }

    private suspend fun fetchFromYouTubeMusic(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long
    ): LyricsResult? {
        val api = innertubeApi ?: return null
        val (lyricsText, isSynced) = runCatching { api.fetchYouTubeMusicLyrics(videoId, durationMs) }.getOrNull()
            ?: return null
        if (LyricsMatching.isPlaceholderLyrics(lyricsText)) return null
        return if (isSynced) {
            val rich = parseRichSyncedLyrics(lyricsText)
            if (rich.isEmpty()) return null
            LyricsResult(
                plainLyrics = rich.joinToString("\n") { it.text },
                syncedLyrics = lyricsText,
                trackName = title,
                artistName = artist,
                sourceProvider = "YouTube Music",
                richLines = rich
            )
        } else {
            LyricsResult(
                plainLyrics = lyricsText,
                syncedLyrics = null,
                trackName = title,
                artistName = artist,
                sourceProvider = "YouTube Music"
            )
        }
    }

    private suspend fun fetchFromGenius(
        cleanTitle: String,
        cleanArtist: String,
        rawTitle: String,
        rawArtist: String
    ): LyricsResult? {
        val queryTitle = cleanTitle.ifBlank { rawTitle }
        val queryArtist = cleanArtist.ifBlank { rawArtist }
        val query = listOf(queryTitle, queryArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (query.isBlank()) return null

        return runCatching {
            val searchUrl = GENIUS_SEARCH_API.toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("q", query)
                ?.build() ?: return null
            // Intentionally plain non-browser UA to avoid Cloudflare TLS-fingerprint 403s
            val (code, body) = executeCancellableString(
                Request.Builder().url(searchUrl).header("User-Agent", GENIUS_USER_AGENT).build()
            )
            if (code != 200 || body.isNullOrBlank()) return null
            val sections = JSONObject(body).optJSONObject("response")?.optJSONArray("sections") ?: return null
            var songUrl: String? = null
            var matchedTitle: String = queryTitle
            var matchedArtist: String = queryArtist
            for (s in 0 until sections.length()) {
                val sec = sections.optJSONObject(s) ?: continue
                if (sec.optNonBlankString("type") != "song") continue
                val hits = sec.optJSONArray("hits") ?: continue
                for (i in 0 until hits.length()) {
                    val res = hits.optJSONObject(i)?.optJSONObject("result") ?: continue
                    val cTitle = res.optNonBlankString("title") ?: continue
                    val cArtist = res.optJSONObject("primary_artist")?.optNonBlankString("name")
                    val pathUrl = res.optNonBlankString("url") ?: continue
                    if (LyricsMatching.matchesCandidate(queryTitle, queryArtist, 0L, cTitle, cArtist, null)) {
                        songUrl = pathUrl
                        matchedTitle = cTitle
                        matchedArtist = cArtist ?: queryArtist
                        break
                    }
                }
                if (songUrl != null) break
            }
            val targetUrl = songUrl ?: return null
            val (pageCode, html) = executeCancellableString(
                Request.Builder().url(targetUrl).header("User-Agent", GENIUS_USER_AGENT).build()
            )
            if (pageCode != 200 || html.isNullOrBlank()) return null

            val containerRegex = Regex("""<div[^>]*data-lyrics-container="true"[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val parts = containerRegex.findAll(html).map { m ->
                m.groupValues[1]
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("""<div[^>]*data-exclude-from-selection="true"[^>]*>.*?</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
                    .replace(Regex("""<[^>]+>"""), "")
                    .let { LyricsMatching.unescapeEntities(it) }
                    .trim()
            }.filter { it.isNotBlank() }.toList()
            val plain = parts.joinToString("\n\n").trim()
            if (LyricsMatching.isPlaceholderLyrics(plain)) return null
            LyricsResult(
                plainLyrics = plain,
                syncedLyrics = null,
                trackName = matchedTitle,
                artistName = matchedArtist,
                sourceProvider = "Genius"
            )
        }.getOrNull()
    }

    private fun parseTtmlToEnhancedLrc(ttml: String): List<String> {
        val pRegex = Regex("""<p\b[^>]*\bbegin="([^"]+)"[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val spanRegex = Regex("""<span\b[^>]*\bbegin="([^"]+)"(?:[^>]*\bend="([^"]+)")?[^>]*>(.*?)</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val tagStripRegex = Regex("""<[^>]+>""")
        val out = mutableListOf<String>()

        for (match in pRegex.findAll(ttml)) {
            val beginMs = parseTtmlTimeMs(match.groupValues[1]) ?: continue
            val innerHtml = match.groupValues[2]
            val linePrefix = formatLrcTimestamp(beginMs)
            val spans = spanRegex.findAll(innerHtml).toList()
            if (spans.isNotEmpty()) {
                val wordBuilder = StringBuilder(linePrefix).append(" ")
                for (sp in spans) {
                    val wStart = parseTtmlTimeMs(sp.groupValues[1]) ?: beginMs
                    val wText = LyricsMatching.unescapeEntities(sp.groupValues[3].replace(tagStripRegex, "")).trim()
                    if (wText.isNotEmpty()) {
                        wordBuilder.append(formatWordTimestamp(wStart)).append(wText).append(" ")
                    }
                }
                val lineStr = wordBuilder.toString().trim()
                if (lineStr.length > linePrefix.length + 1) out.add(lineStr)
            } else {
                val cleanLine = LyricsMatching.unescapeEntities(innerHtml.replace(tagStripRegex, "")).trim()
                if (cleanLine.isNotEmpty()) {
                    out.add("$linePrefix $cleanLine")
                }
            }
        }
        return out
    }

    private fun parseTtmlTimeMs(raw: String): Long? {
        val s = raw.trim().removeSuffix("s")
        val parts = s.split(":")
        return try {
            when (parts.size) {
                3 -> ((parts[0].toLong() * 3600 + parts[1].toLong() * 60) * 1000 + (parts[2].toDouble() * 1000).toLong())
                2 -> (parts[0].toLong() * 60 * 1000 + (parts[1].toDouble() * 1000).toLong())
                1 -> (parts[0].toDouble() * 1000).toLong()
                else -> null
            }
        } catch (_: Exception) { null }
    }

    private fun formatLrcTimestamp(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0L)
        val min = totalSec / 60
        val sec = totalSec % 60
        val hundredths = (ms.coerceAtLeast(0L) % 1000) / 10
        return String.format(Locale.US, "[%02d:%02d.%02d]", min, sec, hundredths)
    }

    private fun formatWordTimestamp(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0L)
        val min = totalSec / 60
        val sec = totalSec % 60
        val hundredths = (ms.coerceAtLeast(0L) % 1000) / 10
        return String.format(Locale.US, "<%02d:%02d.%02d>", min, sec, hundredths)
    }

    private suspend fun readLocalOfflineLyrics(
        songId: String,
        trackName: String,
        artistName: String,
        localPath: String?
    ): LyricsResult? {
        try {
            val cleanId = songId.removePrefix("online://").removePrefix("spotify:track:").removePrefix("spotify:").trim()
            val candidateLrcFiles = mutableListOf<File>()
            val lyricsDir = File(context.filesDir, "lyrics")
            if (cleanId.isNotBlank()) {
                candidateLrcFiles.add(File(lyricsDir, "$cleanId.lrc"))
            }
            if (songId.isNotBlank() && songId != cleanId) {
                candidateLrcFiles.add(File(lyricsDir, "$songId.lrc"))
            }
            if (!localPath.isNullOrBlank() && !localPath.startsWith("http") && !localPath.startsWith("online://") && !localPath.startsWith("content://")) {
                val cleanFilePath = if (localPath.startsWith("file:", ignoreCase = true)) {
                    Uri.parse(localPath).path ?: localPath
                } else localPath
                val audioFile = File(cleanFilePath)
                if (audioFile.exists()) {
                    audioFile.parentFile?.let { parent ->
                        candidateLrcFiles.add(File(parent, "${audioFile.nameWithoutExtension}.lrc"))
                    }
                }
            }
            val musicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            val safeTitle = trackName.replace(Regex("[^\\p{L}\\p{N} _\\-]"), "").replace(Regex(" {2,}"), " ").trim().take(60)
            if (safeTitle.isNotBlank()) {
                if (cleanId.isNotBlank()) {
                    candidateLrcFiles.add(File(musicDir, "$safeTitle [$cleanId].lrc"))
                }
                candidateLrcFiles.add(File(musicDir, "$safeTitle.lrc"))
            }
            if (cleanId.isNotBlank() && musicDir.exists()) {
                musicDir.listFiles()?.firstOrNull { f ->
                    f.isFile && f.name.endsWith("[$cleanId].lrc", ignoreCase = true)
                }?.let { candidateLrcFiles.add(it) }
            }
            for (lrcFile in candidateLrcFiles) {
                if (lrcFile.exists() && lrcFile.length() > 0L) {
                    val lrcText = lrcFile.readText()
                    if (!LyricsMatching.isPlaceholderLyrics(lrcText)) {
                        return saveCustomLyrics(songId, trackName, artistName, lrcText)
                    }
                }
            }
            if (!localPath.isNullOrBlank() && !localPath.startsWith("http") && !localPath.startsWith("online://")) {
                val stream = if (localPath.startsWith("content://")) {
                    context.contentResolver.openInputStream(Uri.parse(localPath))
                } else {
                    val cleanFilePath = if (localPath.startsWith("file:", ignoreCase = true)) {
                        Uri.parse(localPath).path ?: localPath
                    } else {
                        localPath
                    }
                    File(cleanFilePath).takeIf { it.isFile }?.inputStream()
                }
                val embedded = stream?.use { extractEmbeddedLyricsBytes(it) }
                if (!embedded.isNullOrBlank() && !LyricsMatching.isPlaceholderLyrics(embedded)) {
                    return saveCustomLyrics(songId, trackName, artistName, embedded)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading local offline lyrics", e)
        }
        return null
    }

    internal fun extractEmbeddedLyricsBytes(input: InputStream): String? {
        return try {
            val bis = if (input is BufferedInputStream) input else BufferedInputStream(input, 8192)
            bis.mark(16)
            val header = ByteArray(12)
            val headerRead = readUpTo(bis, header, 12)
            if (headerRead < 4) return null
            bis.reset()

            when {
                header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte() ->
                    extractId3v2Lyrics(bis)
                header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() && header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() ->
                    extractFlacLyrics(bis)
                header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() && header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte() ->
                    extractOggLyrics(bis)
                headerRead >= 8 && (
                    (header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()) ||
                    (header[4] == 'm'.code.toByte() && header[5] == 'o'.code.toByte() && header[6] == 'o'.code.toByte() && header[7] == 'v'.code.toByte()) ||
                    (header[4] == 'm'.code.toByte() && header[5] == 'd'.code.toByte() && header[6] == 'a'.code.toByte() && header[7] == 't'.code.toByte()) ||
                    (header[4] == 'w'.code.toByte() && header[5] == 'i'.code.toByte() && header[6] == 'd'.code.toByte() && header[7] == 'e'.code.toByte()) ||
                    (header[4] == 'f'.code.toByte() && header[5] == 'r'.code.toByte() && header[6] == 'e'.code.toByte() && header[7] == 'e'.code.toByte())
                ) ->
                    extractMp4Lyrics(bis, Long.MAX_VALUE, inLyricsAtom = false)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractId3v2Lyrics(input: InputStream): String? {
        val header = ByteArray(10)
        if (!readFully(input, header, 10)) return null
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        var remaining = syncSafeInt(header, 6).coerceIn(0, 32 * 1024 * 1024)
        val tagUnsync = (flags and 0x80) != 0

        if (major >= 3 && (flags and 0x40) != 0 && remaining >= 4) {
            val extLenBuf = ByteArray(4)
            if (!readFully(input, extLenBuf, 4)) return null
            remaining -= 4
            val extSkip = if (major >= 4) {
                (syncSafeInt(extLenBuf, 0) - 4).coerceAtLeast(0)
            } else {
                beInt32(extLenBuf, 0).coerceAtLeast(0)
            }
            val toSkip = extSkip.coerceAtMost(remaining)
            if (!skipFully(input, toSkip.toLong())) return null
            remaining -= toSkip
        }

        val frameHeaderLen = if (major == 2) 6 else 10
        val frameHeader = ByteArray(frameHeaderLen)
        while (remaining >= frameHeaderLen) {
            if (!readFully(input, frameHeader, frameHeaderLen)) break
            remaining -= frameHeaderLen
            if (frameHeader[0] == 0.toByte()) break

            val frameId = if (major == 2) {
                String(frameHeader, 0, 3, Charsets.US_ASCII)
            } else {
                String(frameHeader, 0, 4, Charsets.US_ASCII)
            }
            val frameSize = when (major) {
                2 -> ((frameHeader[3].toInt() and 0xFF) shl 16) or
                    ((frameHeader[4].toInt() and 0xFF) shl 8) or
                    (frameHeader[5].toInt() and 0xFF)
                3 -> beInt32(frameHeader, 4)
                else -> syncSafeInt(frameHeader, 4)
            }
            if (frameSize <= 0 || frameSize > remaining) break

            val frameFlags = if (major >= 3) frameHeader[9].toInt() and 0xFF else 0
            val compressedOrEncrypted = major >= 3 && (frameFlags and 0x0C) != 0
            val frameUnsync = tagUnsync || (major >= 4 && (frameFlags and 0x02) != 0)

            if ((frameId == "USLT" || frameId == "ULT" || frameId == "SYLT" || frameId == "SLT") && !compressedOrEncrypted && frameSize <= 512 * 1024) {
                var payload = ByteArray(frameSize)
                if (!readFully(input, payload, frameSize)) break
                remaining -= frameSize
                if (frameUnsync) {
                    payload = deUnsync(payload)
                }
                if (frameId == "SYLT" || frameId == "SLT") {
                    parseSyltPayload(payload)?.let { return it }
                } else {
                    parseUsltPayload(payload)?.let { return it }
                }
            } else {
                if (!skipFully(input, frameSize.toLong())) break
                remaining -= frameSize
            }
        }
        return null
    }

    private fun parseSyltPayload(payload: ByteArray): String? {
        if (payload.size < 8) return null
        val encoding = payload[0].toInt() and 0xFF
        val timeFormat = payload[4].toInt() and 0xFF // 2 = ms
        if (timeFormat != 2) return null
        val isWide = encoding == 1 || encoding == 2
        val step = if (isWide) 2 else 1
        var pos = 6
        // Skip description until null terminator
        while (pos + step <= payload.size) {
            val isNull = if (isWide) payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte() else payload[pos] == 0.toByte()
            pos += step
            if (isNull) break
        }
        val lines = mutableListOf<Pair<Long, String>>()
        val currentLine = StringBuilder()
        var currentLineMs = -1L
        while (pos < payload.size) {
            val textStart = pos
            var textEnd = pos
            while (pos + step <= payload.size) {
                val isNull = if (isWide) payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte() else payload[pos] == 0.toByte()
                if (isNull) {
                    textEnd = pos
                    pos += step
                    break
                }
                pos += step
            }
            if (pos + 4 > payload.size) break
            val ms = ((payload[pos].toLong() and 0xFF) shl 24) or
                ((payload[pos + 1].toLong() and 0xFF) shl 16) or
                ((payload[pos + 2].toLong() and 0xFF) shl 8) or
                (payload[pos + 3].toLong() and 0xFF)
            pos += 4
            val token = decodeId3String(payload.copyOfRange(textStart, textEnd), encoding)
            if (token.startsWith("\n") || token.startsWith("\r")) {
                if (currentLine.isNotBlank() && currentLineMs >= 0L) {
                    lines.add(currentLineMs to currentLine.toString().trim())
                }
                currentLine.clear()
                currentLineMs = ms
                currentLine.append(token.trimStart('\r', '\n'))
            } else {
                if (currentLineMs < 0L) currentLineMs = ms
                currentLine.append(token)
            }
        }
        if (currentLine.isNotBlank() && currentLineMs >= 0L) {
            lines.add(currentLineMs to currentLine.toString().trim())
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n") { (ms, txt) -> "${formatLrcTimestamp(ms)} $txt" }
    }

    private fun parseUsltPayload(payload: ByteArray): String? {
        if (payload.size < 5) return null
        val encoding = payload[0].toInt() and 0xFF
        var pos = 4 // skip encoding (1 byte) + language (3 bytes)
        if (encoding == 1 || encoding == 2) {
            while (pos + 1 < payload.size) {
                if (payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte()) {
                    pos += 2
                    break
                }
                pos += 2
            }
        } else {
            while (pos < payload.size) {
                if (payload[pos] == 0.toByte()) {
                    pos += 1
                    break
                }
                pos += 1
            }
        }
        if (pos >= payload.size) return null
        val textBytes = payload.copyOfRange(pos, payload.size)
        val decoded = decodeId3String(textBytes, encoding).trimEnd('\u0000').trim()
        return decoded.takeIf { it.isNotBlank() }
    }

    private fun decodeId3String(bytes: ByteArray, encoding: Int): String {
        if (bytes.isEmpty()) return ""
        return when (encoding) {
            0 -> String(bytes, Charsets.ISO_8859_1)
            1 -> {
                if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                } else if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                } else {
                    String(bytes, Charsets.UTF_16)
                }
            }
            2 -> String(bytes, Charsets.UTF_16BE)
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun deUnsync(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i]
            out.write(b.toInt())
            if (b == 0xFF.toByte() && i + 1 < data.size && data[i + 1] == 0x00.toByte()) {
                i += 2
            } else {
                i += 1
            }
        }
        return out.toByteArray()
    }

    private fun extractFlacLyrics(input: InputStream): String? {
        if (!skipFully(input, 4)) return null // skip "fLaC"
        val blockHdr = ByteArray(4)
        for (blockIdx in 0 until 64) {
            if (!readFully(input, blockHdr, 4)) break
            val isLast = (blockHdr[0].toInt() and 0x80) != 0
            val blockType = blockHdr[0].toInt() and 0x7F
            val blockLen = ((blockHdr[1].toInt() and 0xFF) shl 16) or
                ((blockHdr[2].toInt() and 0xFF) shl 8) or
                (blockHdr[3].toInt() and 0xFF)
            if (blockType == 4 && blockLen in 8..(1024 * 1024)) {
                val buf = ByteArray(blockLen)
                if (!readFully(input, buf, blockLen)) break
                parseVorbisComments(buf, 0)?.let { return it }
            } else {
                if (!skipFully(input, blockLen.toLong())) break
            }
            if (isLast) break
        }
        return null
    }

    private fun extractOggLyrics(input: InputStream): String? {
        val pageHdr = ByteArray(27)
        val segTable = ByteArray(255)
        val assembled = ByteArrayOutputStream(16384)
        var totalCollected = 0
        val maxCollect = 512 * 1024

        for (page in 0 until 16) {
            if (!readFully(input, pageHdr, 27)) break
            if (pageHdr[0] != 'O'.code.toByte() || pageHdr[1] != 'g'.code.toByte() ||
                pageHdr[2] != 'g'.code.toByte() || pageHdr[3] != 'S'.code.toByte()
            ) break
            val segCount = pageHdr[26].toInt() and 0xFF
            if (segCount > 0 && !readFully(input, segTable, segCount)) break
            var bodyLen = 0
            for (i in 0 until segCount) {
                bodyLen += segTable[i].toInt() and 0xFF
            }
            if (bodyLen <= 0 || totalCollected + bodyLen > maxCollect) break
            val body = ByteArray(bodyLen)
            if (!readFully(input, body, bodyLen)) break
            assembled.write(body)
            totalCollected += bodyLen

            val bytes = assembled.toByteArray()
            val vorbisMarker = byteArrayOf(3, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
            val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
            val vorbisIdx = indexOfBytes(bytes, vorbisMarker)
            if (vorbisIdx >= 0) {
                parseVorbisComments(bytes, vorbisIdx + vorbisMarker.size)?.let { return it }
            }
            val opusIdx = indexOfBytes(bytes, opusMarker)
            if (opusIdx >= 0) {
                parseVorbisComments(bytes, opusIdx + opusMarker.size)?.let { return it }
            }
        }
        return null
    }

    private fun parseVorbisComments(data: ByteArray, startOffset: Int): String? {
        var pos = startOffset
        if (pos + 4 > data.size) return null
        val vendorLen = leInt32(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > data.size) return null
        pos += vendorLen
        val count = leInt32(data, pos).coerceIn(0, 4096)
        pos += 4

        var fallbackUnsynced: String? = null
        for (i in 0 until count) {
            if (pos + 4 > data.size) break
            val len = leInt32(data, pos)
            pos += 4
            if (len < 0 || pos + len > data.size) break
            if (len <= 512 * 1024) {
                val entry = String(data, pos, len, Charsets.UTF_8)
                val eqIdx = entry.indexOf('=')
                if (eqIdx > 0) {
                    val key = entry.substring(0, eqIdx).trim()
                    val value = entry.substring(eqIdx + 1).trim()
                    if (value.isNotBlank()) {
                        if (key.equals("SYNCEDLYRICS", ignoreCase = true) ||
                            key.equals("LYRICS", ignoreCase = true)
                        ) {
                            return value
                        }
                        if (key.equals("UNSYNCEDLYRICS", ignoreCase = true) && fallbackUnsynced == null) {
                            fallbackUnsynced = value
                        }
                    }
                }
            }
            pos += len
        }
        return fallbackUnsynced
    }

    private fun extractMp4Lyrics(input: InputStream, maxBytes: Long, inLyricsAtom: Boolean): String? {
        var remaining = maxBytes
        val atomHdr = ByteArray(8)
        val extSizeBuf = ByteArray(8)

        while (remaining >= 8L) {
            if (!readFully(input, atomHdr, 8)) return null
            val size32 = ((atomHdr[0].toLong() and 0xFF) shl 24) or
                ((atomHdr[1].toLong() and 0xFF) shl 16) or
                ((atomHdr[2].toLong() and 0xFF) shl 8) or
                (atomHdr[3].toLong() and 0xFF)

            var headerSize = 8L
            val atomSize: Long = when (size32) {
                0L -> remaining
                1L -> {
                    if (remaining < 16L || !readFully(input, extSizeBuf, 8)) return null
                    headerSize = 16L
                    ((extSizeBuf[0].toLong() and 0xFF) shl 56) or
                        ((extSizeBuf[1].toLong() and 0xFF) shl 48) or
                        ((extSizeBuf[2].toLong() and 0xFF) shl 40) or
                        ((extSizeBuf[3].toLong() and 0xFF) shl 32) or
                        ((extSizeBuf[4].toLong() and 0xFF) shl 24) or
                        ((extSizeBuf[5].toLong() and 0xFF) shl 16) or
                        ((extSizeBuf[6].toLong() and 0xFF) shl 8) or
                        (extSizeBuf[7].toLong() and 0xFF)
                }
                else -> size32
            }

            if (atomSize < headerSize || atomSize > remaining) return null
            val payloadSize = atomSize - headerSize
            remaining -= atomSize

            val b4 = atomHdr[4]
            val b5 = atomHdr[5]
            val b6 = atomHdr[6]
            val b7 = atomHdr[7]
            val isLyr = b4 == 0xA9.toByte() && b5 == 'l'.code.toByte() && b6 == 'y'.code.toByte() && b7 == 'r'.code.toByte()
            val typeAscii = String(atomHdr, 4, 4, Charsets.US_ASCII)

            when {
                typeAscii == "moov" || typeAscii == "udta" || typeAscii == "ilst" || isLyr -> {
                    extractMp4Lyrics(input, payloadSize, inLyricsAtom = isLyr || inLyricsAtom)?.let { return it }
                }
                typeAscii == "meta" && payloadSize >= 4L -> {
                    if (!skipFully(input, 4L)) return null
                    extractMp4Lyrics(input, payloadSize - 4L, inLyricsAtom = inLyricsAtom)?.let { return it }
                }
                inLyricsAtom && typeAscii == "data" && payloadSize in 9L..(512L * 1024L) -> {
                    val len = payloadSize.toInt()
                    val buf = ByteArray(len)
                    if (!readFully(input, buf, len)) return null
                    val dataType = beInt32(buf, 0)
                    val charset: Charset = if (dataType == 2) Charsets.UTF_16BE else Charsets.UTF_8
                    val text = String(buf, 8, len - 8, charset).trimEnd('\u0000').trim()
                    if (text.isNotBlank()) return text
                }
                else -> {
                    if (!skipFully(input, payloadSize)) return null
                }
            }
        }
        return null
    }

    private fun syncSafeInt(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0x7F) shl 21) or
            ((buf[offset + 1].toInt() and 0x7F) shl 14) or
            ((buf[offset + 2].toInt() and 0x7F) shl 7) or
            (buf[offset + 3].toInt() and 0x7F)

    private fun beInt32(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
            ((buf[offset + 1].toInt() and 0xFF) shl 16) or
            ((buf[offset + 2].toInt() and 0xFF) shl 8) or
            (buf[offset + 3].toInt() and 0xFF)

    private fun leInt32(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    private fun readUpTo(input: InputStream, buf: ByteArray, count: Int): Int {
        var total = 0
        while (total < count) {
            val n = input.read(buf, total, count - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun readFully(input: InputStream, buf: ByteArray, count: Int): Boolean =
        readUpTo(input, buf, count) == count

    private fun skipFully(input: InputStream, count: Long): Boolean {
        var remaining = count
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val toRead = remaining.coerceAtMost(scratch.size.toLong()).toInt()
                val n = input.read(scratch, 0, toRead)
                if (n <= 0) return false
                remaining -= n
            }
        }
        return true
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    suspend fun fetchAndCacheLyrics(
        songId: String,
        trackName: String,
        artistName: String,
        durationSeconds: Int = 0,
        albumName: String? = null
    ): Boolean = fetchLyrics(songId, trackName, artistName, durationSeconds, albumName) != null

    suspend fun saveCustomLyrics(
        songId: String,
        trackName: String,
        artistName: String,
        lyricsText: String
    ): LyricsResult = withContext(Dispatchers.IO) {
        val trimmed = lyricsText.trim()
        val parsedSynced = parseSyncedLyrics(trimmed)
        val hasSynced = parsedSynced.isNotEmpty()
        val syncedLyrics = if (hasSynced) trimmed else null
        val plainLyrics = if (hasSynced) {
            parsedSynced.joinToString("\n") { it.second }.trim()
        } else {
            trimmed
        }

        val entity = CachedLyricsEntity(
            songId = songId,
            plainLyrics = plainLyrics,
            syncedLyrics = syncedLyrics,
            trackName = trackName,
            artistName = artistName,
            cachedAt = System.currentTimeMillis()
        )
        try {
            cachedLyricsDao.insertLyrics(entity)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save custom lyrics for $songId", e)
        }
        LyricsResult(
            plainLyrics = plainLyrics,
            syncedLyrics = syncedLyrics,
            trackName = trackName,
            artistName = artistName,
            sourceProvider = "Custom / Local",
            richLines = syncedLyrics?.let { parseRichSyncedLyrics(it) } ?: emptyList()
        )
    }

    suspend fun deleteLyrics(
        songId: String,
        trackName: String? = null,
        artistName: String? = null
    ) = withContext(Dispatchers.IO) {
        try {
            cachedLyricsDao.deleteLyricsForSong(songId)
            val cleanId = songId.removePrefix("online://").removePrefix("spotify:track:").removePrefix("spotify:").trim()
            if (cleanId.isNotBlank()) {
                if (cleanId != songId) cachedLyricsDao.deleteLyricsForSong(cleanId)
                File(File(context.filesDir, "lyrics"), "$cleanId.lrc").takeIf { it.exists() }?.delete()
            }
            if (!trackName.isNullOrBlank() && !artistName.isNullOrBlank()) {
                cachedLyricsDao.deleteLyricsByMetadata(trackName, artistName)
                val (ct, ca) = LyricsMatching.extractUploadTitleAndArtist(trackName, artistName)
                if (ca.isNotBlank()) cachedLyricsDao.deleteLyricsByMetadata(ct, ca)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete lyrics for $songId", e)
        }
    }

    private suspend fun fetchLyricsFromLrcLib(
        rawTrackName: String,
        rawArtistName: String,
        cleanTrack: String,
        cleanArtist: String,
        durationSeconds: Int = 0,
        validAlbum: String? = null
    ): LyricsResult? {
        val coreTrack = cleanTrack.split(" - ", " – ", " — ", ":").first().trim().ifBlank { cleanTrack }
        val leadArtist = LyricsMatching.primaryArtist(cleanArtist)

        if (cleanTrack.isNotBlank() && cleanArtist.isNotBlank() && durationSeconds > 0) {
            executeGetRequest(cleanTrack, cleanArtist, validAlbum, durationSeconds)?.let { return it }
        }
        if (cleanTrack.isNotBlank() && cleanArtist.isNotBlank()) {
            executeGetRequest(cleanTrack, cleanArtist, validAlbum, 0)?.let { return it }
        }

        // Parallel search cascade across cleaned params, primary artist, general query, and raw metadata fallback
        val searchResults = coroutineScope {
            val queries = mutableListOf<suspend () -> LyricsResult?>()
            if (cleanTrack.isNotBlank() && cleanArtist.isNotBlank()) {
                queries += { executeSearchWithParams(cleanTrack, cleanArtist, durationSeconds) }
            }
            if (leadArtist.isNotBlank() && !leadArtist.equals(cleanArtist, ignoreCase = true)) {
                queries += { executeSearchWithParams(cleanTrack, leadArtist, durationSeconds) }
            }
            val freeQuery = listOf(leadArtist.ifBlank { cleanArtist }, coreTrack).filter { it.isNotBlank() }.joinToString(" ")
            if (freeQuery.isNotBlank()) {
                queries += { executeSearchQuery(freeQuery, coreTrack, cleanArtist, durationSeconds) }
            }
            if (!rawTrackName.equals(cleanTrack, ignoreCase = true) || !rawArtistName.equals(cleanArtist, ignoreCase = true)) {
                queries += { executeSearchQuery("${rawTitleOrClean(rawTrackName)} $rawArtistName".trim(), cleanTrack, cleanArtist.ifBlank { rawArtistName }, durationSeconds) }
            }
            queries.map { qFn -> async { qFn() } }.awaitAll()
        }
        return pickBestResult(searchResults, durationSeconds.coerceAtLeast(0) * 1000L)
    }

    private fun rawTitleOrClean(raw: String): String =
        raw.replace(Regex("""[\(\[].*?[\)\]]"""), " ").replace(Regex("""\s+"""), " ").trim().ifBlank { raw }

    private suspend fun executeGetRequest(trackName: String, artistName: String, albumName: String?, durationSeconds: Int): LyricsResult? {
        try {
            val urlBuilder = "$LRCLIB_BASE_URL/get".toHttpUrlOrNull()?.newBuilder() ?: return null
            urlBuilder.addQueryParameter("track_name", trackName)
            urlBuilder.addQueryParameter("artist_name", artistName)
            if (!albumName.isNullOrBlank()) urlBuilder.addQueryParameter("album_name", albumName)
            if (durationSeconds > 0) urlBuilder.addQueryParameter("duration", durationSeconds.toString())
            val url = urlBuilder.build()

            for (attempt in 0..1) {
                val (code, body) = executeCancellableString(
                    Request.Builder().url(url).addHeader("User-Agent", USER_AGENT).get().build()
                )
                if ((code == 429 || code >= 500) && attempt == 0) {
                    delay(500L)
                    continue
                }
                if (code == 200 && !body.isNullOrBlank()) {
                    val json = JSONObject(body)
                    if (json.optBoolean("instrumental", false)) return null
                    val plain = json.optNonBlankString("plainLyrics")
                    val synced = json.optNonBlankString("syncedLyrics")
                    if (plain != null || synced != null) {
                        val parsedRich = synced?.let { parseRichSyncedLyrics(it) } ?: emptyList()
                        return LyricsResult(
                            plainLyrics = plain,
                            syncedLyrics = synced,
                            trackName = json.optNonBlankString("trackName") ?: trackName,
                            artistName = json.optNonBlankString("artistName") ?: artistName,
                            sourceProvider = "LRCLIB",
                            richLines = parsedRich
                        )
                    }
                }
                return null
            }
        } catch (_: Exception) {}
        return null
    }

    private suspend fun executeSearchWithParams(trackName: String, artistName: String, targetDurationSec: Int): LyricsResult? {
        try {
            val url = "$LRCLIB_BASE_URL/search".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("track_name", trackName)
                ?.addQueryParameter("artist_name", artistName)
                ?.build() ?: return null
            val (code, body) = executeCancellableString(
                Request.Builder().url(url).addHeader("User-Agent", USER_AGENT).get().build()
            )
            if (code == 200 && !body.isNullOrBlank()) {
                return pickBestCandidate(JSONArray(body), trackName, artistName, targetDurationSec)
            }
        } catch (_: Exception) {}
        return null
    }

    private suspend fun executeSearchQuery(query: String, targetTrack: String, targetArtist: String, targetDurationSec: Int): LyricsResult? {
        try {
            val url = "$LRCLIB_BASE_URL/search".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("q", query)
                ?.build() ?: return null
            val (code, body) = executeCancellableString(
                Request.Builder().url(url).addHeader("User-Agent", USER_AGENT).get().build()
            )
            if (code == 200 && !body.isNullOrBlank()) {
                return pickBestCandidate(JSONArray(body), targetTrack, targetArtist, targetDurationSec)
            }
        } catch (_: Exception) {}
        return null
    }

    private fun pickBestCandidate(array: JSONArray, targetTrack: String, targetArtist: String, targetDurationSec: Int): LyricsResult? {
        if (array.length() == 0) return null
        var bestCandidate: LyricsResult? = null
        var highestScore = -1.0
        val cleanTargetTrack = LyricsMatching.coreOfTitle(targetTrack)
        val cleanTargetArtist = LyricsMatching.normalizeText(targetArtist)

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optBoolean("instrumental", false)) continue
            val plain = item.optNonBlankString("plainLyrics")?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
            val synced = item.optNonBlankString("syncedLyrics")?.takeIf { !LyricsMatching.isPlaceholderLyrics(it) }
            if (plain == null && synced == null) continue

            val candTrack = item.optNonBlankString("trackName") ?: item.optNonBlankString("name").orEmpty()
            val candArtist = item.optNonBlankString("artistName").orEmpty()
            val candDuration = item.optDouble("duration", 0.0).toInt()

            if (targetTrack.isNotBlank() && LyricsMatching.versionTags(targetTrack) != LyricsMatching.versionTags(candTrack)) {
                continue
            }

            val candTrackCore = LyricsMatching.coreOfTitle(candTrack)
            val candArtistNorm = LyricsMatching.normalizeText(candArtist)
            val titleSim = if (cleanTargetTrack.isNotBlank()) LyricsMatching.normalizedSimilarity(cleanTargetTrack, candTrackCore) else 0.5
            val artistSim = if (cleanTargetArtist.isNotBlank()) LyricsMatching.normalizedSimilarity(cleanTargetArtist, candArtistNorm) else 0.5

            if (cleanTargetTrack.isNotBlank() && titleSim < 0.48 && !candTrackCore.contains(cleanTargetTrack)) {
                continue
            }

            var score = (titleSim * 0.5) + (artistSim * 0.3)
            if (synced != null) score += 0.15
            if (targetDurationSec > 0 && candDuration > 0) {
                val diff = abs(targetDurationSec - candDuration)
                if (diff <= 4) score += 0.12
                else if (diff <= 10) score += 0.08
                else if (diff > 35) score -= 0.18
            }

            if (score > highestScore && score >= 0.45) {
                highestScore = score
                bestCandidate = LyricsResult(
                    plainLyrics = plain,
                    syncedLyrics = synced,
                    trackName = candTrack.ifBlank { targetTrack },
                    artistName = candArtist.ifBlank { targetArtist },
                    sourceProvider = "LRCLIB",
                    richLines = synced?.let { parseRichSyncedLyrics(it) } ?: emptyList()
                )
            }
        }
        return bestCandidate
    }

    fun cleanArtistName(raw: String): String = LyricsMatching.cleanArtistName(raw)

    fun cleanTrackTitle(raw: String, cleanArtist: String): String = LyricsMatching.cleanTrackTitle(raw, cleanArtist)

    fun parseSyncedLyrics(lrc: String): List<Pair<Long, String>> {
        return parseRichSyncedLyrics(lrc).map { it.timeMs to it.text }
    }

    fun parseRichSyncedLyrics(lrc: String): List<RichLyricLine> {
        var pendingSection: String? = null
        val results = mutableListOf<RichLyricLine>()

        for (rawLine in lrc.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isBlank()) continue

            if (SECTION_HEADER_REGEX.matches(trimmed)) {
                pendingSection = trimmed.removePrefix("[").removeSuffix("]").trim()
                continue
            }

            val match = LRC_LINE_REGEX.matchEntire(trimmed) ?: continue
            val mins = match.groupValues[1].toLongOrNull() ?: continue
            val secs = match.groupValues[2].toLongOrNull() ?: continue
            val fracStr = match.groupValues[3]
            val fracMs = when (fracStr.length) {
                1 -> fracStr.toLong() * 100
                2 -> fracStr.toLong() * 10
                3 -> fracStr.toLong()
                else -> 0L
            }
            val lineStartMs = (mins * 60 + secs) * 1000 + fracMs
            val rawBody = match.groupValues[4].trim()

            if (SECTION_HEADER_REGEX.matches(rawBody)) {
                pendingSection = rawBody.removePrefix("[").removeSuffix("]").trim()
                continue
            }

            val wordMatches = WORD_TAG_REGEX.findAll(rawBody).toList()
            val words = mutableListOf<WordTimestamp>()
            val cleanText: String

            if (wordMatches.isNotEmpty()) {
                val sb = StringBuilder()
                for (i in wordMatches.indices) {
                    val wm = wordMatches[i]
                    val wMin = wm.groupValues[1].toLongOrNull() ?: 0L
                    val wSec = wm.groupValues[2].toLongOrNull() ?: 0L
                    val wFracStr = wm.groupValues[3]
                    val wFrac = when (wFracStr.length) {
                        1 -> wFracStr.toLong() * 100
                        2 -> wFracStr.toLong() * 10
                        3 -> wFracStr.toLong()
                        else -> 0L
                    }
                    val wStart = (wMin * 60 + wSec) * 1000 + wFrac
                    val wNextStart = if (i + 1 < wordMatches.size) {
                        val nw = wordMatches[i + 1]
                        val nMin = nw.groupValues[1].toLongOrNull() ?: 0L
                        val nSec = nw.groupValues[2].toLongOrNull() ?: 0L
                        val nFracStr = nw.groupValues[3]
                        val nFrac = when (nFracStr.length) {
                            1 -> nFracStr.toLong() * 100
                            2 -> nFracStr.toLong() * 10
                            3 -> nFracStr.toLong()
                            else -> 0L
                        }
                        (nMin * 60 + nSec) * 1000 + nFrac
                    } else wStart + 450L
                    val wStr = wm.groupValues[4].trim()
                    if (wStr.isNotEmpty()) {
                        words.add(WordTimestamp(wStr, wStart, wNextStart.coerceAtLeast(wStart + 120L)))
                        if (sb.isNotEmpty()) sb.append(" ")
                        sb.append(wStr)
                    }
                }
                cleanText = sb.toString()
            } else {
                cleanText = rawBody
            }

            results.add(
                RichLyricLine(
                    timeMs = lineStartMs,
                    text = cleanText,
                    words = words,
                    sectionTag = pendingSection
                )
            )
            pendingSection = null
        }
        return results.sortedBy { it.timeMs }
    }
}

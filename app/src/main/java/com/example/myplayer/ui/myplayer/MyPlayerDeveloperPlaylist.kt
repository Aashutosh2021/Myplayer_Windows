package com.example.myplayer.ui.myplayer

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.myplayer.data.online.model.OnlineSong
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class DeveloperPlaylistTrack(
    val id: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val duration: String,
    val durationMs: Long,
    val thumbnailUrl: String,
    val vibe: String
)

data class DeveloperPlaylistData(
    val playlistName: String = "Aashutosh's Dev Mix",
    val curator: String = "Aashutosh Kumar",
    val bio: String = "",
    val version: Int = 1,
    val updatedAt: String = "",
    val songs: List<DeveloperPlaylistTrack> = emptyList()
)

object MyPlayerDeveloperPlaylistManager {
    const val VERCEL_ORIGIN_URL = "https://myplayertelemetry.vercel.app"
    const val DEVELOPER_PLAYLIST_API_URL = "$VERCEL_ORIGIN_URL/api/developer-playlist"

    private const val PREFS_NAME = "myplayer_dev_playlist_prefs"
    private const val KEY_CACHED_JSON = "cached_dev_playlist_json"
    private const val KEY_LAST_SYNC_MS = "last_dev_playlist_sync_ms"
    private const val AUTO_REFRESH_GAP_MS = 5L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetchMutex = Mutex()
    @Volatile private var cacheLoaded = false

    var playlist by mutableStateOf<DeveloperPlaylistData?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    internal fun resolvePlayableThumbnailUrl(rawThumb: String?, videoId: String): String {
        val clean = rawThumb?.trim().orEmpty()
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        val vid = videoId.trim()
        return if (vid.isNotBlank()) "https://i.ytimg.com/vi/$vid/hqdefault.jpg" else ""
    }

    private fun parseDurationMs(rawMs: Long, durationText: String): Long {
        if (rawMs > 0L) return rawMs
        val parts = durationText.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun parsePlaylistJson(raw: String): DeveloperPlaylistData? {
        return runCatching {
            val root = JSONObject(raw)
            val songsArr = root.optJSONArray("songs") ?: JSONArray()
            val tracks = buildList {
                for (i in 0 until songsArr.length()) {
                    val obj = songsArr.optJSONObject(i) ?: continue
                    val videoId = obj.optString("videoId", obj.optString("video_id", "")).trim()
                    val title = obj.optString("title", "").trim()
                    if (title.isBlank() && videoId.isBlank()) continue
                    val artist = obj.optString("artist", "Unknown Artist").trim().ifBlank { "Unknown Artist" }
                    val duration = obj.optString("duration", "").trim()
                    val rawMs = obj.optLong("durationMs", obj.optLong("duration_ms", 0L))
                    val durationMs = parseDurationMs(rawMs, duration)
                    val rawThumb = obj.optString("thumbnailUrl", obj.optString("thumbnail_url", ""))
                    val thumb = resolvePlayableThumbnailUrl(rawThumb, videoId)
                    add(
                        DeveloperPlaylistTrack(
                            id = obj.optString("id", "dev_${i + 1}").ifBlank { "dev_${i + 1}" },
                            videoId = videoId,
                            title = title.ifBlank { "Track ${i + 1}" },
                            artist = artist,
                            duration = duration,
                            durationMs = durationMs,
                            thumbnailUrl = thumb,
                            vibe = obj.optString("vibe", "").trim()
                        )
                    )
                }
            }
            DeveloperPlaylistData(
                playlistName = root.optString("playlistName", root.optString("playlist_name", "Aashutosh's Dev Mix"))
                    .ifBlank { "Aashutosh's Dev Mix" },
                curator = root.optString("curator", "Aashutosh Kumar").ifBlank { "Aashutosh Kumar" },
                bio = root.optString("bio", "").trim(),
                version = root.optInt("version", 1),
                updatedAt = root.optString("updatedAt", root.optString("updated_at", "")),
                songs = tracks
            )
        }.getOrNull()
    }

    fun loadCacheIfNeeded(context: Context) {
        if (cacheLoaded) return
        cacheLoaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_CACHED_JSON, null) ?: return
        parsePlaylistJson(cached)?.let { parsed ->
            if (playlist == null) {
                playlist = parsed
            }
        }
    }

    fun fetchIfNeeded(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        loadCacheIfNeeded(appCtx)
        scope.launch {
            fetchNowSuspend(appCtx, force)
        }
    }

    private suspend fun fetchNowSuspend(appCtx: Context, force: Boolean) {
        if (!fetchMutex.tryLock()) return
        try {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastSync = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
            if (!force && playlist != null && (now - lastSync) < AUTO_REFRESH_GAP_MS) {
                return
            }

            withContext(Dispatchers.Main) {
                isLoading = true
                errorMessage = null
            }

            val conn = (URL(DEVELOPER_PLAYLIST_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    withContext(Dispatchers.Main) {
                        errorMessage = "Sync error (HTTP $code)"
                    }
                    return
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val parsed = parsePlaylistJson(body) ?: return
                prefs.edit()
                    .putString(KEY_CACHED_JSON, body)
                    .putLong(KEY_LAST_SYNC_MS, now)
                    .apply()
                withContext(Dispatchers.Main) {
                    playlist = parsed
                    errorMessage = null
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            withContext(Dispatchers.Main) {
                if (playlist == null) {
                    errorMessage = "Offline — couldn't load Developer Playlist"
                }
            }
        } finally {
            withContext(Dispatchers.Main) {
                isLoading = false
            }
            fetchMutex.unlock()
        }
    }

    fun toOnlineSongs(data: DeveloperPlaylistData? = playlist): List<OnlineSong> {
        val tracks = data?.songs ?: return emptyList()
        return tracks.filter { it.videoId.isNotBlank() }.map { t ->
            OnlineSong(
                videoId = t.videoId,
                title = t.title,
                artist = t.artist,
                thumbnailUrl = t.thumbnailUrl,
                durationMs = t.durationMs,
                durationText = t.duration.ifBlank {
                    if (t.durationMs > 0L) {
                        "${t.durationMs / 60000}:${"%02d".format((t.durationMs % 60000) / 1000)}"
                    } else ""
                },
                streamUrl = "online://${t.videoId}"
            )
        }
    }
}

@Composable
fun DeveloperPlaylistHomeSection(
    playlist: DeveloperPlaylistData?,
    isLoading: Boolean,
    onPlayTrack: (List<OnlineSong>, Int) -> Unit,
    onOpenAll: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tracks = playlist?.songs.orEmpty()
    if (playlist == null && !isLoading) return

    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val cardShape = themeShape(22.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.16f),
                        surface
                    )
                )
            )
            .border(
                width = 1.dp,
                color = primary.copy(alpha = 0.28f),
                shape = cardShape
            )
            .padding(vertical = 16.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = primary.copy(alpha = 0.22f),
                        shape = themeShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Headphones,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "DEVELOPER'S PLAYLIST • LIVE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primary,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = playlist?.playlistName ?: "Developer's Playlist",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildString {
                    append("Curated by ${playlist?.curator ?: "Aashutosh Kumar"}")
                    if (tracks.isNotEmpty()) append(" • ${tracks.size} tracks")
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = primary
                    )
                } else {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh Developer Playlist",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (tracks.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(themeCircleOrSquare())
                            .background(primary)
                            .clickable {
                                val onlineSongs = MyPlayerDeveloperPlaylistManager.toOnlineSongs(playlist)
                                if (onlineSongs.isNotEmpty()) onPlayTrack(onlineSongs, 0)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play Developer Playlist",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        if (!playlist?.bio.isNullOrBlank()) {
            Text(
                text = playlist!!.bio,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        } else {
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (tracks.isNotEmpty()) {
            val onlineSongs = MyPlayerDeveloperPlaylistManager.toOnlineSongs(playlist)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(tracks.take(10), key = { idx, t -> "${t.id}_$idx" }) { _, track ->
                    Column(
                        modifier = Modifier
                            .width(126.dp)
                            .clip(themeShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
                            .clickable {
                                val playIdx = onlineSongs.indexOfFirst { it.videoId == track.videoId }
                                if (playIdx >= 0) onPlayTrack(onlineSongs, playIdx)
                            }
                            .padding(8.dp)
                    ) {
                        val fallbackPainter = rememberVectorPainter(Icons.Filled.MusicNote)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clip(themeShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(30.dp)
                            )
                            if (track.thumbnailUrl.isNotBlank()) {
                                AsyncImage(
                                    model = track.thumbnailUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    error = fallbackPainter,
                                    fallback = fallbackPainter,
                                    modifier = Modifier.fillMaxWidth().height(104.dp)
                                )
                            }
                            if (track.vibe.isNotBlank()) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    shape = themeShape(6.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                ) {
                                    Text(
                                        text = track.vibe,
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(7.dp))
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (tracks.size > 3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onOpenAll) {
                        Text(
                            text = "View All ${tracks.size} Tracks →",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperPlaylistModalSheet(
    playlist: DeveloperPlaylistData,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (List<OnlineSong>, Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val onlineSongs = MyPlayerDeveloperPlaylistManager.toOnlineSongs(playlist)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.playlistName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Curated by ${playlist.curator} • ${playlist.songs.size} tracks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                }
            }

            if (playlist.bio.isNotBlank()) {
                Text(
                    text = playlist.bio,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(10.dp))
            }

            Button(
                onClick = {
                    if (onlineSongs.isNotEmpty()) {
                        onPlayTrack(onlineSongs, 0)
                        onDismiss()
                    }
                },
                enabled = onlineSongs.isNotEmpty(),
                shape = themeShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play All Developer Picks", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(playlist.songs, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(themeShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .clickable {
                                val playIdx = onlineSongs.indexOfFirst { it.videoId == track.videoId }
                                if (playIdx >= 0) {
                                    onPlayTrack(onlineSongs, playIdx)
                                    onDismiss()
                                }
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = String.format("%02d", idx + 1),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(24.dp)
                        )
                        AsyncImage(
                            model = track.thumbnailUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(themeShape(8.dp))
                                .background(Color(0xFF161B26))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(track.artist)
                                    if (track.vibe.isNotBlank()) append(" • ${track.vibe}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (track.duration.isNotBlank()) {
                            Text(
                                text = track.duration,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

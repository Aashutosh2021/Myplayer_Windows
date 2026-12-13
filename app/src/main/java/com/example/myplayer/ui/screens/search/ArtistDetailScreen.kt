package com.example.myplayer.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.myplayer.data.artist.ArtistSearchRepository
import com.example.myplayer.data.online.InnertubeApi
import com.example.myplayer.data.online.model.OnlineSong
import com.example.myplayer.ui.theme.ClayPrimary
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.clayConcave
import com.example.myplayer.ui.theme.claySurface
import com.example.myplayer.ui.theme.liquidGlassDialogSurface
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private enum class ArtistSortMode(val label: String) {
    POPULAR("Popular"),
    TITLE_AZ("Title A–Z"),
    DURATION("Duration")
}

private enum class ArtistFilterTab(val label: String) {
    ALL("All Songs"),
    SOLO("Solo Tracks"),
    COLLABS("Features & Collabs")
}

/**
 * Extracts the primary artist name from a potentially multi-artist credit string
 * (e.g., "Arijit Singh, Pritam & Irshad Kamil" -> "Arijit Singh").
 */
fun extractPrimaryArtistName(rawArtist: String): String {
    return rawArtist
        .split(",", "&", "feat.", "ft.", "featuring", "|", "/", " x ", " X ")
        .firstOrNull()
        ?.replace(Regex("(?i)-\\s*topic"), "")
        ?.trim()
        .orEmpty()
}

private fun normalizeArtistToken(raw: String): String {
    return raw
        .replace(Regex("(?i)-\\s*topic"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun splitCreditedArtists(rawArtist: String): List<String> {
    return rawArtist
        .split(",", "&", "feat.", "ft.", "featuring", "|", "/", "•", " x ", " X ")
        .map { normalizeArtistToken(it) }
        .filter { it.length >= 2 }
}

/**
 * Returns true when [song] is genuinely credited to [targetArtist] (strict artist-only matching),
 * rejecting unrelated covers, mashups, or other artists returned by broad search queries.
 */
private fun isStrictArtistMatch(song: OnlineSong, targetArtist: String): Boolean {
    val targetNorm = normalizeArtistToken(targetArtist)
    if (targetNorm.length < 2) return false
    val titleLower = song.title.lowercase()
    // Reject obvious fan mashups/reactions/covers unless the artist itself is the exact credit
    val noisyKeywords = listOf("reaction", "karaoke", "tutorial", "piano cover", "guitar cover", "8d audio", "slowed + reverb")
    if (noisyKeywords.any { titleLower.contains(it) }) return false

    val credited = splitCreditedArtists(song.artist)
    if (credited.any { it == targetNorm }) return true

    val targetWords = targetNorm.split(" ").filter { it.length >= 2 }
    if (targetWords.isEmpty()) return false

    // Match if any credited artist token contains all words of the target artist name
    return credited.any { credit ->
        targetWords.all { word -> credit.split(" ").any { cw -> cw == word || (word.length >= 4 && cw.startsWith(word)) } }
    }
}

private fun isSoloTrackByArtist(song: OnlineSong, targetArtist: String): Boolean {
    val credited = splitCreditedArtists(song.artist)
    return credited.size <= 1 && isStrictArtistMatch(song, targetArtist)
}

/**
 * Dedicated Individual Artist Hub / Album Holder Screen:
 * Shows ONLY the selected artist's songs (strictly filtered), with Solo vs. Collaborations tabs,
 * Play All, Shuffle, Refresh, in-artist filter, and sort.
 */
@Composable
fun ArtistDetailScreen(
    artistName: String,
    artistImageUrl: String? = null,
    innertubeApi: InnertubeApi,
    artistSearchRepository: ArtistSearchRepository,
    downloadedIds: Set<String> = emptySet(),
    downloadProgress: Map<String, Int> = emptyMap(),
    isLoadingStream: String? = null,
    bottomPadding: Dp = 32.dp,
    onBack: () -> Unit,
    onPlaySong: (OnlineSong, List<OnlineSong>) -> Unit,
    onPlayAll: (List<OnlineSong>, Boolean) -> Unit,
    onPlayNextClick: (OnlineSong) -> Unit = {},
    onAddToQueueClick: (OnlineSong) -> Unit = {},
    onDownloadClick: (OnlineSong) -> Unit = {},
    onExportFileClick: (OnlineSong, String) -> Unit = { _, _ -> },
    onAddToPlaylistClick: (OnlineSong) -> Unit = {},
    onRemoveDownloadClick: (OnlineSong) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val cleanArtistName = remember(artistName) { artistName.trim() }
    var resolvedPhoto by remember(cleanArtistName, artistImageUrl) { mutableStateOf(artistImageUrl) }
    var artistSongs by remember(cleanArtistName) { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var isLoading by remember(cleanArtistName) { mutableStateOf(true) }
    var errorMessage by remember(cleanArtistName) { mutableStateOf<String?>(null) }
    var activeTab by remember(cleanArtistName) { mutableStateOf(ArtistFilterTab.ALL) }
    var sortMode by remember(cleanArtistName) { mutableStateOf(ArtistSortMode.POPULAR) }
    var showSortMenu by remember { mutableStateOf(false) }
    var filterQuery by remember(cleanArtistName) { mutableStateOf("") }
    var refreshTrigger by remember(cleanArtistName) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(cleanArtistName) {
        if (resolvedPhoto.isNullOrBlank()) {
            resolvedPhoto = runCatching { artistSearchRepository.photoFor(cleanArtistName) }.getOrNull()
        }
    }

    LaunchedEffect(cleanArtistName, refreshTrigger) {
        isLoading = true
        errorMessage = null
        try {
            val fetched = withContext(Dispatchers.IO) {
                val queries = if (refreshTrigger % 2 == 0) {
                    listOf(
                        "$cleanArtistName official songs",
                        "$cleanArtistName top hits",
                        "$cleanArtistName album songs"
                    )
                } else {
                    listOf(
                        "$cleanArtistName popular songs",
                        "$cleanArtistName latest songs",
                        "$cleanArtistName best tracks"
                    )
                }
                val rawAll = mutableListOf<OnlineSong>()
                withTimeoutOrNull(12_000L) {
                    coroutineScope {
                        queries.map { q ->
                            async {
                                runCatching {
                                    innertubeApi.search(q, filtered = true).songs
                                }.getOrDefault(emptyList())
                            }
                        }.awaitAll().forEach { rawAll.addAll(it) }
                    }
                }
                val unique = rawAll
                    .filter { it.videoId.isNotBlank() && it.title.isNotBlank() }
                    .distinctBy { it.videoId }
                    .distinctBy { "${it.title.lowercase().trim()}_${normalizeArtistToken(it.artist)}" }

                val strict = unique.filter { isStrictArtistMatch(it, cleanArtistName) }
                if (strict.size >= 5) {
                    strict
                } else {
                    // Graceful fallback if an indie artist has very few strict YouTube Music credits
                    val soft = unique.filter {
                        it.artist.contains(cleanArtistName, ignoreCase = true) ||
                            it.title.contains(cleanArtistName, ignoreCase = true)
                    }
                    (strict + soft).distinctBy { it.videoId }
                }
            }
            artistSongs = fetched
            if (fetched.isEmpty()) {
                errorMessage = "No songs found for $cleanArtistName right now."
            }
        } catch (e: Exception) {
            errorMessage = "Couldn't load $cleanArtistName's catalog. Please try again."
        } finally {
            isLoading = false
        }
    }

    val soloCount = remember(artistSongs, cleanArtistName) {
        artistSongs.count { isSoloTrackByArtist(it, cleanArtistName) }
    }
    val collabCount = remember(artistSongs, soloCount) {
        (artistSongs.size - soloCount).coerceAtLeast(0)
    }

    val displayedSongs = remember(artistSongs, activeTab, sortMode, filterQuery, cleanArtistName) {
        val byTab = when (activeTab) {
            ArtistFilterTab.ALL -> artistSongs
            ArtistFilterTab.SOLO -> artistSongs.filter { isSoloTrackByArtist(it, cleanArtistName) }
            ArtistFilterTab.COLLABS -> artistSongs.filterNot { isSoloTrackByArtist(it, cleanArtistName) }
        }
        val q = filterQuery.trim().lowercase()
        val byQuery = if (q.isBlank()) {
            byTab
        } else {
            byTab.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) }
        }
        when (sortMode) {
            ArtistSortMode.POPULAR -> byQuery
            ArtistSortMode.TITLE_AZ -> byQuery.sortedBy { it.title.lowercase() }
            ArtistSortMode.DURATION -> byQuery.sortedByDescending { it.durationMs }
        }
    }

    val isLiquidGlass = ThemeState.isLiquidGlassTheme
    val bgColor = if (isLiquidGlass) Color.Transparent else MaterialTheme.colorScheme.background

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // ── Top Navigation Bar ──────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Surface(
                    shape = themeCircleOrSquare(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Artist Hub",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = cleanArtistName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Refresh Artist Catalog button
            IconButton(
                onClick = { if (!isLoading) refreshTrigger++ },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh artist songs",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            // Sort dropdown button
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Sort songs",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    containerColor = if (isLiquidGlass) Color.Transparent else MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .liquidGlassDialogSurface(borderRadius = 16.dp)
                        .then(if (!isLiquidGlass) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
                ) {
                    ArtistSortMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = mode.label,
                                    fontWeight = if (mode == sortMode) FontWeight.Bold else FontWeight.Normal,
                                    color = if (mode == sortMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                sortMode = mode
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomPadding + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── Artist Hero Banner (Album Holder Header) ────────────────────
            item(key = "artist_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .claySurface(borderRadius = 24.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    Color.Transparent
                                )
                            ),
                            shape = themeShape(24.dp)
                        )
                        .padding(18.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            val artUrl = resolvedPhoto ?: artistSongs.firstOrNull()?.thumbnailUrl
                            if (!artUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artUrl,
                                    contentDescription = cleanArtistName,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = cleanArtistName,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(4.dp))

                        Text(
                            text = if (isLoading) {
                                "Loading $cleanArtistName's songs..."
                            } else {
                                "Only $cleanArtistName • ${artistSongs.size} tracks ($soloCount solo, $collabCount collabs)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (displayedSongs.isNotEmpty()) {
                                        onPlayAll(displayedSongs, false)
                                    }
                                },
                                enabled = displayedSongs.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = ClayPrimary),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play All", fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (displayedSongs.isNotEmpty()) {
                                        onPlayAll(displayedSongs, true)
                                    }
                                },
                                enabled = displayedSongs.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // ── Artist Collection Filter Tabs (All / Solo / Collabs) ────────
            item(key = "artist_tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ArtistFilterTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        val count = when (tab) {
                            ArtistFilterTab.ALL -> artistSongs.size
                            ArtistFilterTab.SOLO -> soloCount
                            ArtistFilterTab.COLLABS -> collabCount
                        }
                        Surface(
                            shape = themeShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { activeTab = tab }
                        ) {
                            Text(
                                text = "${tab.label} ($count)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            // ── In-Artist Quick Filter Search Bar ───────────────────────────
            if (artistSongs.isNotEmpty()) {
                item(key = "artist_filter_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clayConcave(borderRadius = 16.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (filterQuery.isEmpty()) {
                                Text(
                                    text = "Filter inside $cleanArtistName...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BasicTextField(
                                value = filterQuery,
                                onValueChange = { filterQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (filterQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { filterQuery = "" },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear filter",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── Loading / Error / Empty / Track List ────────────────────────
            when {
                isLoading -> {
                    item(key = "artist_loading") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 42.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = ClayPrimary)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Gathering $cleanArtistName's catalog...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                errorMessage != null && displayedSongs.isEmpty() -> {
                    item(key = "artist_error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Album,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = errorMessage ?: "No songs found",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { scope.launch { refreshTrigger++ } },
                                colors = ButtonDefaults.buttonColors(containerColor = ClayPrimary)
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }

                displayedSongs.isEmpty() -> {
                    item(key = "artist_empty_tab") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "No matching tracks in this tab.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                else -> {
                    itemsIndexed(
                        items = displayedSongs,
                        key = { index, song -> "artist_${song.videoId}_$index" }
                    ) { index, song ->
                        val isDownloaded = song.videoId in downloadedIds
                        val isStreaming = isLoadingStream == song.videoId
                        val isDownloading = isLoadingStream == song.videoId + "_dl" || song.videoId in downloadProgress

                        OnlineSongCard(
                            index = index,
                            song = song,
                            isDownloaded = isDownloaded,
                            isStreaming = isStreaming,
                            isDownloading = isDownloading,
                            onPlayClick = { onPlaySong(song, displayedSongs) },
                            onDownloadClick = { onDownloadClick(song) },
                            onExportFileClick = { fmt -> onExportFileClick(song, fmt) },
                            onPlayNextClick = { onPlayNextClick(song) },
                            onAddToQueueClick = { onAddToQueueClick(song) },
                            onAddToPlaylistClick = { onAddToPlaylistClick(song) },
                            onRemoveDownloadClick = { onRemoveDownloadClick(song) }
                        )
                    }
                }
            }
        }
    }
}

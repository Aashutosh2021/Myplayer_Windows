package com.example.myplayer.ui.screens.search

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import coil.compose.AsyncImage
import com.example.myplayer.data.artist.ArtistInfo
import com.example.myplayer.data.online.model.OnlineSong
import com.example.myplayer.data.local.entity.PlaylistEntity
import com.example.myplayer.data.local.entity.RecentSearchEntity
import com.example.myplayer.data.local.entity.sourceDisplayLabel
import com.example.myplayer.data.local.entity.sourceSortPriority
import com.example.myplayer.ui.components.ClayIconButton
import com.example.myplayer.ui.myplayer.*
import com.example.myplayer.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchScreen(
    onNavigateToNowPlaying: () -> Unit,
    bottomPadding: Dp = 100.dp,
    viewModel: OnlineSearchViewModel = hiltViewModel() // parent can pass its own instance
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val isLoadingStream by viewModel.isLoadingStream.collectAsStateWithLifecycle()
    val downloadedIds by viewModel.downloadedIds.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    val searchResults = viewModel.searchResults.collectAsLazyPagingItems()

    var songToAddToPlaylist by remember { mutableStateOf<OnlineSong?>(null) }
    var showAddAllDialog by remember { mutableStateOf(false) }
    var songToRemoveDownload by remember { mutableStateOf<OnlineSong?>(null) }
    var selectedGenreOrMood by remember { mutableStateOf<String?>(null) }
    var selectedArtist by remember { mutableStateOf<ArtistInfo?>(null) }
    val matchingArtists by viewModel.matchingArtists.collectAsStateWithLifecycle()
    val currentOnlineSong by viewModel.musicController.currentOnlineSong.collectAsStateWithLifecycle()
    val currentLocalSong by viewModel.musicController.currentSong.collectAsStateWithLifecycle()
    val isPlayingNow by viewModel.musicController.isPlaying.collectAsStateWithLifecycle()

    if (selectedGenreOrMood != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { selectedGenreOrMood = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (ThemeState.isLiquidGlassTheme) {
                    LiquidGlassBackdropLayer(modifier = Modifier.fillMaxSize())
                }
                com.example.myplayer.ui.screens.trending.OpenTuneGenreMoodDetailScreen(
                    genreTitle = selectedGenreOrMood!!,
                    innertubeApi = viewModel.innertubeApi,
                    currentPlayingVideoId = currentOnlineSong?.videoId ?: currentLocalSong?.videoId ?: currentLocalSong?.id,
                    isPlaying = isPlayingNow,
                    bottomPadding = 32.dp,
                    onBack = { selectedGenreOrMood = null },
                    onPlaySongs = { songs, startIndex ->
                        val target = songs.getOrNull(startIndex) ?: songs.firstOrNull()
                        if (target != null) {
                            viewModel.playSongFromSearch(target, songs)
                            selectedGenreOrMood = null
                            onNavigateToNowPlaying()
                        }
                    }
                )
            }
        }
    }

    if (selectedArtist != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { selectedArtist = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (ThemeState.isLiquidGlassTheme) {
                    LiquidGlassBackdropLayer(modifier = Modifier.fillMaxSize())
                }
                ArtistDetailScreen(
                    artistName = selectedArtist!!.name,
                    artistImageUrl = selectedArtist!!.imageUrl,
                    innertubeApi = viewModel.innertubeApi,
                    artistSearchRepository = viewModel.artistSearchRepository,
                    downloadedIds = downloadedIds,
                    downloadProgress = downloadProgress,
                    isLoadingStream = isLoadingStream,
                    bottomPadding = 32.dp,
                    onBack = { selectedArtist = null },
                    onPlaySong = { song, contextSongs ->
                        viewModel.playSongFromArtistHub(song, contextSongs)
                        selectedArtist = null
                        onNavigateToNowPlaying()
                    },
                    onPlayAll = { songs, shuffle ->
                        viewModel.playArtistSongs(songs, shuffle)
                        selectedArtist = null
                        onNavigateToNowPlaying()
                    },
                    onPlayNextClick = { song ->
                        viewModel.playNext(song)
                        Toast.makeText(context, "Playing next: ${song.title}", Toast.LENGTH_SHORT).show()
                    },
                    onAddToQueueClick = { song ->
                        viewModel.addToQueue(song)
                        Toast.makeText(context, "Added to queue: ${song.title}", Toast.LENGTH_SHORT).show()
                    },
                    onDownloadClick = { song -> viewModel.downloadSong(song) },
                    onExportFileClick = { song, fmt -> viewModel.exportSongAsFile(song, fmt) },
                    onAddToPlaylistClick = { song -> songToAddToPlaylist = song },
                    onRemoveDownloadClick = { song -> songToRemoveDownload = song }
                )
            }
        }
    }

    // Show error snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            viewModel.clearError()
        }
    }

    if (songToRemoveDownload != null) {
        AlertDialog(
            onDismissRequest = { songToRemoveDownload = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Remove Download?") },
            text = { Text("This will remove the downloaded audio and any associated offline resources from your device. The song will remain available for online streaming.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteDownload(songToRemoveDownload!!.videoId)
                        songToRemoveDownload = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { songToRemoveDownload = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) { Text("Cancel") }
            }
        )
    }

    if (songToAddToPlaylist != null) {
        AlertDialog(
            onDismissRequest = { songToAddToPlaylist = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Add to Playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists available. Create one first.")
                } else {
                    val orderedPlaylists = remember(playlists) {
                        playlists.sortedWith(
                            compareBy<PlaylistEntity> { it.sourceSortPriority() }.thenByDescending { it.createdAt }
                        )
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(orderedPlaylists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .claySurface(borderRadius = 12.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                                    .clickable {
                                        viewModel.addSongToPlaylist(playlist.id, songToAddToPlaylist!!)
                                        songToAddToPlaylist = null
                                    }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = ClayPrimary)
                                Spacer(Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = playlist.sourceDisplayLabel(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { songToAddToPlaylist = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = ClayPrimary)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAddAllDialog) {
        AlertDialog(
            onDismissRequest = { showAddAllDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Add All Results to Playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists available. Create one first.")
                } else {
                    val orderedPlaylists = remember(playlists) {
                        playlists.sortedWith(
                            compareBy<PlaylistEntity> { it.sourceSortPriority() }.thenByDescending { it.createdAt }
                        )
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(orderedPlaylists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .claySurface(borderRadius = 12.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                                    .clickable {
                                        val items = searchResults.itemSnapshotList.items.filterNotNull()
                                        viewModel.addSongsToPlaylist(playlist.id, items)
                                        showAddAllDialog = false
                                    }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = ClayPrimary)
                                Spacer(Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = playlist.sourceDisplayLabel(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAddAllDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = ClayPrimary)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Content — no search bar here; it lives in the parent SearchScreen
        if (query.length < 2) {
            SearchHistorySection(
                searches = recentSearches,
                onSearchClick = { q -> viewModel.onSearch(q) },
                onMoodGenreClick = { genreTitle -> selectedGenreOrMood = genreTitle },
                onDeleteSearchClick = { q -> viewModel.deleteRecentSearch(q) },
                onClearSearches = { viewModel.clearRecentSearches() },
                bottomPadding = bottomPadding
            )
        } else {
            OnlineResultsList(
                results = searchResults,
                matchingArtists = matchingArtists,
                downloadedIds = downloadedIds,
                isLoadingStream = isLoadingStream,
                downloadProgress = downloadProgress,
                onArtistClick = { artist -> selectedArtist = artist },
                onViewSongArtistClick = { rawArtist ->
                    val primary = extractPrimaryArtistName(rawArtist)
                    if (primary.isNotBlank()) {
                        selectedArtist = ArtistInfo(name = primary, imageUrl = null)
                    }
                },
                onPlayClick = { song, contextSongs ->
                    viewModel.playSongFromSearch(song, contextSongs)
                    onNavigateToNowPlaying()
                },
                onDownloadClick = { song -> viewModel.downloadSong(song) },
                onExportFileClick = { song, fmt -> viewModel.exportSongAsFile(song, fmt) },
                onPlayNextClick = { song ->
                    viewModel.playNext(song)
                    Toast.makeText(context, "Playing next: ${song.title}", Toast.LENGTH_SHORT).show()
                },
                onAddToQueueClick = { song ->
                    viewModel.addToQueue(song)
                    Toast.makeText(context, "Added to queue: ${song.title}", Toast.LENGTH_SHORT).show()
                },
                onAddToPlaylistClick = { song -> songToAddToPlaylist = song },
                onRemoveDownloadClick = { songToRemoveDownload = it },
                onAddAllClick = { showAddAllDialog = true },
                bottomPadding = bottomPadding,
                isLinkSearch = remember(query) { com.example.myplayer.data.online.InnertubeApi.extractYouTubeVideoId(query) != null }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
fun SearchHistorySection(
    searches: List<RecentSearchEntity>,
    onSearchClick: (String) -> Unit,
    onMoodGenreClick: (String) -> Unit = onSearchClick,
    onDeleteSearchClick: (String) -> Unit,
    onClearSearches: () -> Unit = {},
    bottomPadding: Dp = 100.dp
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Clear Search History?") },
            text = { Text("This will clear all your recent search queries.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearSearches()
                        showClearConfirmDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── MyPlayer Moods & Moments ──────────────────────────────────────────
        item {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Moods & Moments",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "MyPlayer AI",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    items(MYPLAYER_MOODS.size) { idx ->
                        val mood = MYPLAYER_MOODS[idx]
                        MyPlayerMoodGenreCard(
                            item = mood,
                            onClick = { onMoodGenreClick(mood.title) },
                            modifier = Modifier.width(160.dp)
                        )
                    }
                }
            }
        }

        // ── MyPlayer Explore Genres ───────────────────────────────────────────
        item {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    text = "Explore Genres",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    items(MYPLAYER_GENRES.size) { idx ->
                        val genre = MYPLAYER_GENRES[idx]
                        MyPlayerMoodGenreCard(
                            item = genre,
                            onClick = { onMoodGenreClick(genre.title) },
                            modifier = Modifier.width(160.dp)
                        )
                    }
                }
            }
        }

        if (searches.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Search History",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = themeShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.padding(start = 2.dp)
                        ) {
                            Text(
                                text = "${searches.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    TextButton(
                        onClick = { showClearConfirmDialog = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = "Clear all",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            items(searches.size, key = { i -> "search_${searches[i].query}_${i}" }) { i ->
                val s = searches[i]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .slidePopIn(i)
                        .claySurface(borderRadius = 16.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                        .bouncyPopClick { onSearchClick(s.query) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(
                        s.query,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onDeleteSearchClick(s.query) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun RecentSearchesSection(
    searches: List<RecentSearchEntity>,
    onSearchClick: (String) -> Unit,
    onDeleteClick: (String) -> Unit,
    bottomPadding: Dp = 100.dp
) {
    SearchHistorySection(
        searches = searches,
        onSearchClick = onSearchClick,
        onDeleteSearchClick = onDeleteClick,
        bottomPadding = bottomPadding
    )
}

@Composable
fun OnlineResultsList(
    results: LazyPagingItems<OnlineSong>,
    matchingArtists: List<ArtistInfo> = emptyList(),
    downloadedIds: Set<String>,
    isLoadingStream: String?,
    downloadProgress: Map<String, Int>,
    onArtistClick: (ArtistInfo) -> Unit = {},
    onViewSongArtistClick: (String) -> Unit = {},
    onPlayClick: (OnlineSong, List<OnlineSong>) -> Unit,
    onDownloadClick: (OnlineSong) -> Unit,
    onExportFileClick: (OnlineSong, String) -> Unit = { _, _ -> },
    onPlayNextClick: (OnlineSong) -> Unit = {},
    onAddToQueueClick: (OnlineSong) -> Unit = {},
    onAddToPlaylistClick: (OnlineSong) -> Unit,
    onRemoveDownloadClick: (OnlineSong) -> Unit,
    onAddAllClick: () -> Unit,
    bottomPadding: Dp = 100.dp,
    isLinkSearch: Boolean = false
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentPadding = PaddingValues(bottom = bottomPadding, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Dedicated Artist Hub section when searching by artist name
        if (matchingArtists.isNotEmpty() && !isLinkSearch) {
            item(key = "artist_hub_matches") {
                val topArtist = matchingArtists.first()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Artist Hub",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    // Prominent Top Artist Card -> opens Artist-Only Catalog
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .claySurface(borderRadius = 20.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                            .clickable { onArtistClick(topArtist) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!topArtist.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = topArtist.imageUrl,
                                    contentDescription = topArtist.name,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = topArtist.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Open Artist Hub • Only ${topArtist.name}'s songs",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open Artist Hub",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (matchingArtists.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(matchingArtists.drop(1), key = { idx, artist -> "artist_chip_${artist.name.trim().lowercase()}_$idx" }) { _, artist ->
                                Surface(
                                    shape = themeShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.clickable { onArtistClick(artist) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!artist.imageUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = artist.imageUrl,
                                                    contentDescription = artist.name,
                                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Filled.Person,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = artist.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Loading header
        if (results.loadState.refresh is LoadState.Loading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ClayPrimary)
                }
            }
        }

        // Add All button
        if (results.itemCount > 0 && results.loadState.refresh !is LoadState.Loading) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isLinkSearch) "Matched from YouTube link • ${results.itemCount} songs"
                        else "${results.itemCount} online results",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isLinkSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isLinkSearch) FontWeight.SemiBold else FontWeight.Normal
                    )
                    TextButton(
                        onClick = onAddAllClick,
                        colors = ButtonDefaults.textButtonColors(contentColor = ClayPrimary)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add All to Playlist")
                    }
                }
            }
        }

        // Error state
        if (results.loadState.refresh is LoadState.Error) {
            item {
                val e = (results.loadState.refresh as LoadState.Error).error
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clayConcave(borderRadius = 40.dp, backgroundColor = MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.WifiOff, contentDescription = null, tint = TextMuted, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("Couldn't reach server", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        com.example.myplayer.playback.userErrorMessage("Check your internet connection and try again.", e),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { results.retry() }, colors = ButtonDefaults.buttonColors(containerColor = ClayPrimary)) { Text("Retry") }
                }
            }
        }

        items(results.itemCount, key = { index -> "${results[index]?.videoId ?: index}_${index}" }) { index ->
            val song = results[index] ?: return@items
            val isDownloaded = song.videoId in downloadedIds
            val isStreaming = isLoadingStream == song.videoId
            val isDownloading = isLoadingStream == song.videoId + "_dl" || song.videoId in downloadProgress
 
            OnlineSongCard(
                index = index,
                song = song,
                isDownloaded = isDownloaded,
                isStreaming = isStreaming,
                isDownloading = isDownloading,
                isLinkMatch = isLinkSearch && index == 0,
                onPlayClick = {
                    val contextSongs = mutableListOf<OnlineSong>()
                    for (i in 0 until results.itemCount) {
                        results.peek(i)?.let { contextSongs.add(it) }
                    }
                    onPlayClick(song, contextSongs)
                },
                onDownloadClick = { onDownloadClick(song) },
                onExportFileClick = { fmt -> onExportFileClick(song, fmt) },
                onPlayNextClick = { onPlayNextClick(song) },
                onAddToQueueClick = { onAddToQueueClick(song) },
                onAddToPlaylistClick = { onAddToPlaylistClick(song) },
                onRemoveDownloadClick = { onRemoveDownloadClick(song) },
                onViewArtistClick = { onViewSongArtistClick(song.artist) }
            )
        }

        // Load more indicator
        if (results.loadState.append is LoadState.Loading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = ClayPrimary)
                }
            }
        }
    }
}

@Composable
fun OnlineSongCard(
    index: Int = 0,
    song: OnlineSong,
    isDownloaded: Boolean,
    isStreaming: Boolean,
    isDownloading: Boolean,
    isLinkMatch: Boolean = false,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onExportFileClick: (String) -> Unit = {},
    onPlayNextClick: () -> Unit = {},
    onAddToQueueClick: () -> Unit = {},
    onAddToPlaylistClick: () -> Unit,
    onRemoveDownloadClick: () -> Unit,
    onViewArtistClick: (() -> Unit)? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .slidePopIn(index)
            .bouncyPopClick(onClick = onPlayClick)
            .claySurface(borderRadius = 20.dp, backgroundColor = MaterialTheme.colorScheme.surface)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clayConcave(borderRadius = 14.dp)
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            val smallThumbUrl = remember(song.thumbnailUrl) {
                song.thumbnailUrl
                    .replace("=w800-h800-l90-rj", "=w226-h226-l90-rj")
                    .replace("w800-h800", "w226-h226")
            }
            AsyncImage(
                model = smallThumbUrl.ifBlank {
                    com.example.myplayer.data.artwork.model.ArtworkModel(
                        title = song.title,
                        artist = song.artist,
                        localUri = song.thumbnailUrl
                    )
                },
                contentDescription = null,
                modifier = Modifier.fillMaxSize().clip(themeShape(12.dp)),
                contentScale = ContentScale.Crop
            )
            // Play loading overlay
            if (isStreaming) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(themeShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                }
            }
        }
        
        Spacer(Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (song.durationText.isNotBlank()) {
                    Text(
                        " • ${song.durationText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isLinkMatch) {
                    Surface(
                        border = if (ThemeState.isCrimsonTheme) BorderStroke(2.dp, CrimsonDayInk) else null,
                        shape = themeShape(4.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        modifier = Modifier.padding(start = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(10.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "Link Match",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Download button
            when {
                isDownloaded -> {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = ClayPrimary,
                        modifier = Modifier.size(20.dp).padding(2.dp)
                    )
                }
                isDownloading -> {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ClayPrimary)
                }
                else -> {
                    ClayIconButton(onClick = onDownloadClick, size = 36.dp) {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = "Download",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            
            // Play button
            if (!isStreaming) {
                ClayIconButton(onClick = onPlayClick, size = 40.dp) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = "Stream",
                        tint = ClayPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // More Options (Add to Playlist) Dropdown
            Box {
                ClayIconButton(onClick = { showMenu = true }, size = 36.dp) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "More",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (showMenu) {
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        containerColor = if (ThemeState.isLiquidGlassTheme) Color.Transparent else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .liquidGlassDialogSurface(borderRadius = 16.dp)
                            .then(if (!ThemeState.isLiquidGlassTheme) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play Next", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.Filled.SkipNext, null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = {
                                showMenu = false
                                onPlayNextClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Queue", color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                            onClick = {
                                showMenu = false
                                onAddToQueueClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Playlist", color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                            onClick = {
                                showMenu = false
                                onAddToPlaylistClick()
                            }
                        )
                        if (onViewArtistClick != null && song.artist.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("View Artist Hub", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showMenu = false
                                    onViewArtistClick()
                                }
                            )
                        }
                        if (!isDownloaded && !isDownloading) {
                            DropdownMenuItem(
                                text = { Text("Download Offline (In-App)", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Filled.Download, null, tint = ClayPrimary) },
                                onClick = {
                                    showMenu = false
                                    onDownloadClick()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Download MP3 File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Filled.AudioFile, null, tint = ClayPrimary) },
                            onClick = {
                                showMenu = false
                                onExportFileClick("mp3")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Download M4A File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Filled.SaveAlt, null, tint = ClayPrimary) },
                            onClick = {
                                showMenu = false
                                onExportFileClick("m4a")
                            }
                        )
                        if (isDownloaded) {
                            DropdownMenuItem(
                                text = { Text("Remove Download", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showMenu = false
                                    onRemoveDownloadClick()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}



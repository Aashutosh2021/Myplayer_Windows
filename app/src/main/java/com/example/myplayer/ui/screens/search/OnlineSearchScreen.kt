package com.example.myplayer.ui.screens.search

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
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
private fun BitChordSearchCategoryTile(
    item: MyPlayerMoodGenreItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember(item.title) { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (isHovered) 1.015f else 1f,
        animationSpec = tween(180),
        label = "bcCatScale"
    )
    val tileShape = RoundedCornerShape(10.dp)
    val coverUrl = item.coverUrl1.takeIf { it.isNotBlank() } ?: item.coverUrl2.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(tileShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        item.bgColor,
                        item.bgColor.copy(
                            red = (item.bgColor.red * 0.55f).coerceIn(0f, 1f),
                            green = (item.bgColor.green * 0.55f).coerceIn(0f, 1f),
                            blue = (item.bgColor.blue * 0.55f).coerceIn(0f, 1f)
                        )
                    )
                )
            )
            .border(
                0.5.dp,
                if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f),
                tileShape
            )
            .hoverable(interaction)
            .clickable(onClick = onClick)
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Dark duotone scrim so bold white title always pops
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            item.bgColor.copy(alpha = 0.35f),
                            Color.Black.copy(alpha = 0.48f),
                            Color.Black.copy(alpha = 0.78f)
                        )
                    )
                )
        )
        // Exact BitChord CategoryTiles solid 10dp left color stripe
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(10.dp)
                .background(item.bgColor)
        )
        Text(
            text = item.title,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 20.dp, end = 14.dp, bottom = 12.dp, top = 12.dp)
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

    val isCrimsonLanding = ThemeState.isCrimsonTheme
    val sidePad = if (isCrimsonLanding) 24.dp else 28.dp

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val gridColumns = when {
            maxWidth >= 900.dp -> 4
            maxWidth >= 620.dp -> 3
            else -> 2
        }
        val moodRows = remember(gridColumns) { MYPLAYER_MOODS.chunked(gridColumns) }
        val genreRows = remember(gridColumns) { MYPLAYER_GENRES.chunked(gridColumns) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 8.dp, bottom = bottomPadding + 96.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCrimsonLanding) 10.dp else 14.dp)
        ) {
            if (isCrimsonLanding) {
                // ── Crimson UI preserved horizontal Moods & Genres rows ──
                item {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Moods & Moments",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp
                                ),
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

                item {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            text = "Explore Genres",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            ),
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
            } else {
                // ── Exact BitChord-PC 4-column adaptive CategoryTiles grid ──
                item(key = "bc_moods_title") {
                    Text(
                        text = "Moods & Moments",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }

                itemsIndexed(moodRows, key = { idx, _ -> "bc_mood_row_$idx" }) { _, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        rowItems.forEach { mood ->
                            BitChordSearchCategoryTile(
                                item = mood,
                                onClick = { onMoodGenreClick(mood.title) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(gridColumns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                item(key = "bc_genres_title") {
                    Text(
                        text = "Browse Categories",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 18.dp, bottom = 2.dp)
                    )
                }

                itemsIndexed(genreRows, key = { idx, _ -> "bc_genre_row_$idx" }) { _, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        rowItems.forEach { genre ->
                            BitChordSearchCategoryTile(
                                item = genre,
                                onClick = { onMoodGenreClick(genre.title) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(gridColumns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            if (searches.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 4.dp),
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
                                text = "Recent Searches",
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
                    val isDarkHist = ThemeState.effectiveDarkMode
                    val histInteraction = remember(s.query) { MutableInteractionSource() }
                    val histHovered by histInteraction.collectIsHoveredAsState()
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .slidePopIn(i)
                                .then(
                                    if (ThemeState.isCrimsonTheme) {
                                        Modifier.claySurface(borderRadius = 16.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                                    } else {
                                        Modifier
                                            .clip(themeShape(6.dp))
                                            .background(
                                                if (histHovered) {
                                                    if (isDarkHist) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
                                                } else Color.Transparent
                                            )
                                    }
                                )
                                .hoverable(histInteraction)
                                .bouncyPopClick { onSearchClick(s.query) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                s.query,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDeleteSearchClick(s.query) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (!ThemeState.isCrimsonTheme && i < searches.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 42.dp, end = 8.dp),
                                thickness = 0.5.dp,
                                color = if (isDarkHist) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)
                            )
                        }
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
        modifier = Modifier.fillMaxSize().padding(horizontal = if (ThemeState.isCrimsonTheme) 24.dp else 28.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 96.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (ThemeState.isCrimsonTheme) 12.dp else 0.dp)
    ) {
        // Dedicated Artist Hub section when searching by artist name
        if (matchingArtists.isNotEmpty() && !isLinkSearch) {
            item(key = "artist_hub_matches") {
                val topArtist = matchingArtists.first()
                val topInteraction = remember(topArtist.name) { MutableInteractionSource() }
                val topHovered by topInteraction.collectIsHoveredAsState()
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = if (ThemeState.isCrimsonTheme) 0.dp else 20.dp)
                ) {
                    Text(
                        text = if (ThemeState.isCrimsonTheme) "Artist Hub" else "Top Results",
                        style = if (ThemeState.isCrimsonTheme) MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            else MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
                        color = if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    // Prominent Top Artist / Top Result Card (BitChord 90dp art, 12dp rounded, subtle 5% surface)
                    val isDarkArtist = ThemeState.effectiveDarkMode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (ThemeState.isCrimsonTheme) {
                                    Modifier.claySurface(borderRadius = 20.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                                } else {
                                    Modifier
                                        .widthIn(max = 520.dp)
                                        .heightIn(min = 114.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                topHovered && isDarkArtist -> Color.White.copy(alpha = 0.10f)
                                                topHovered && !isDarkArtist -> Color.Black.copy(alpha = 0.08f)
                                                isDarkArtist -> Color.White.copy(alpha = 0.05f)
                                                else -> Color.Black.copy(alpha = 0.04f)
                                            }
                                        )
                                        .hoverable(topInteraction)
                                }
                            )
                            .clickable { onArtistClick(topArtist) }
                            .padding(if (ThemeState.isCrimsonTheme) 14.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val artistArtSize = if (ThemeState.isCrimsonTheme) 56.dp else 90.dp
                        Box(
                            modifier = Modifier
                                .size(artistArtSize)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(
                                    if (ThemeState.isCrimsonTheme) 1.5.dp else 0.5.dp,
                                    if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    else if (isDarkArtist) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.10f),
                                    CircleShape
                                ),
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
                                    modifier = Modifier.size(if (ThemeState.isCrimsonTheme) 26.dp else 36.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = topArtist.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = if (ThemeState.isCrimsonTheme) 16.sp else 17.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (ThemeState.isCrimsonTheme) "Open Artist Hub • Only ${topArtist.name}'s songs"
                                    else "Artist · Open Artist Hub",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open Artist Hub",
                            tint = if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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

        items(results.itemCount, key = { index -> "${results.peek(index)?.videoId ?: index}_${index}" }) { index ->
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
    val isCrimsonCard = ThemeState.isCrimsonTheme
    val isDarkCard = ThemeState.effectiveDarkMode
    val rowInteraction = remember(song.videoId) { MutableInteractionSource() }
    val isHovered by rowInteraction.collectIsHoveredAsState()

    Column(modifier = Modifier.fillMaxWidth()) {
        if (!isCrimsonCard && index > 0) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isHovered) Color.Transparent else {
                    if (isDarkCard) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.15f)
                }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isCrimsonCard) 68.dp else 54.dp)
                .slidePopIn(index)
                .hoverable(rowInteraction)
                .bouncyPopClick(onClick = onPlayClick)
                .then(
                    if (isCrimsonCard) {
                        Modifier.claySurface(borderRadius = 20.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isHovered) {
                                    if (isDarkCard) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
                                } else Color.Transparent
                            )
                    }
                )
                .padding(horizontal = if (isCrimsonCard) 10.dp else 8.dp, vertical = if (isCrimsonCard) 9.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val artSize = if (isCrimsonCard) 50.dp else 40.dp
            val artRadius = if (isCrimsonCard) 12.dp else 5.dp
            Box(
                modifier = Modifier
                    .size(artSize)
                    .then(
                        if (isCrimsonCard) {
                            Modifier.clayConcave(borderRadius = 14.dp).padding(2.dp)
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(artRadius))
                                .border(
                                    BorderStroke(0.5.dp, if (isDarkCard) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.10f)),
                                    RoundedCornerShape(artRadius)
                                )
                        }
                    ),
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
                    modifier = Modifier.fillMaxSize().clip(themeShape(artRadius)),
                    contentScale = ContentScale.Crop
                )
                if (isStreaming) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(themeShape(artRadius))
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    }
                } else if (!isCrimsonCard && isHovered) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(artRadius))
                            .background(Color(0x66000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    song.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isCrimsonCard) 14.sp else 13.sp,
                        fontWeight = if (isCrimsonCard) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(1.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        song.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (song.durationText.isNotBlank()) {
                        Text(
                            " • ${song.durationText}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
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

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (isCrimsonCard) 8.dp else 4.dp)) {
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
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ClayPrimary)
                    }
                    else -> {
                        if (isCrimsonCard) {
                            ClayIconButton(onClick = onDownloadClick, size = 36.dp) {
                                Icon(Icons.Filled.Download, contentDescription = "Download", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            IconButton(onClick = onDownloadClick, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Filled.Download, contentDescription = "Download", modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (!isStreaming) {
                    if (isCrimsonCard) {
                        ClayIconButton(onClick = onPlayClick, size = 40.dp) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Stream", tint = ClayPrimary, modifier = Modifier.size(22.dp))
                        }
                    } else if (isHovered) {
                        IconButton(onClick = onPlayClick, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Stream", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                Box {
                    if (isCrimsonCard) {
                        ClayIconButton(onClick = { showMenu = true }, size = 36.dp) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = if (isHovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                        }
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
}



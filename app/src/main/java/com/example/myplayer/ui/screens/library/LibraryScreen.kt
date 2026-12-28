package com.example.myplayer.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myplayer.data.local.entity.PlayedSongHistoryEntity
import com.example.myplayer.data.local.entity.PlaylistEntity
import com.example.myplayer.data.local.entity.SongEntity
import com.example.myplayer.data.repository.PlayableSong
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.myplayer.*
import com.example.myplayer.ui.theme.*
import java.util.Calendar
import java.util.concurrent.TimeUnit

private enum class LibrarySubPage(val title: String) {
    LIKED("Liked"),
    DOWNLOADS("Downloads"),
    LOCAL("On this PC"),
    PLAYLISTS("Playlists")
}

@Composable
fun LibraryScreen(
    onPlaylistClick: (Long) -> Unit,
    onPlaySong: (List<PlayableSong>, Int) -> Unit,
    onNavigateToSettings: () -> Unit = {},
    myplayerState: MyPlayerUiStateHolder? = null,
    onOpenCustomizeStyles: () -> Unit = {},
    onOpenAudioLab: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onNavigateToSyncPlay: () -> Unit = {},
    onNavigateToDualBud: () -> Unit = {},
    bottomPadding: Dp = 100.dp,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistStats by viewModel.playlistStats.collectAsStateWithLifecycle()
    val playlistBatchStatus by viewModel.playlistBatchStatus.collectAsStateWithLifecycle()
    val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
    val localSongs by viewModel.localSongs.collectAsStateWithLifecycle()
    val isScanningLocal by viewModel.isScanningLocal.collectAsStateWithLifecycle()
    val favoriteSongs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val mostPlayedEntities by viewModel.mostPlayedEntities.collectAsStateWithLifecycle()
    val likedSongEntities by viewModel.likedSongEntities.collectAsStateWithLifecycle()
    val downloadedSongEntities by viewModel.downloadedSongEntities.collectAsStateWithLifecycle()
    val isSpotifyConnected by viewModel.spotifyManager.isLoggedIn.collectAsStateWithLifecycle()
    val isYouTubeConnected by viewModel.youtubeManager.isLoggedIn.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

    val localFolderLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val folderName = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)?.name
                ?: uri.path?.substringAfterLast('/')?.substringAfterLast('\\')
                ?: "Local Music"
            viewModel.addLocalFolder(uri.path ?: uri.toString(), folderName)
        }
    }

    var selectedSection by rememberSaveable { mutableStateOf<LibrarySubPage?>(null) }
    var selectedPlaylistSourceFilter by rememberSaveable { mutableStateOf("ALL") }
    var sortAscending by rememberSaveable { mutableStateOf(true) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showReplayDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var songToAddToPlaylist by remember { mutableStateOf<PlayableSong?>(null) }
    var songToRemoveDownload by remember { mutableStateOf<PlayableSong?>(null) }

    BackHandler(enabled = selectedSection != null) {
        selectedSection = null
    }

    var playlistToRename by remember { mutableStateOf<PlaylistEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }

    if (showReplayDialog) {
        OpenTuneReplayDialog(
            mostPlayed = mostPlayedEntities,
            favoriteSongs = likedSongEntities,
            downloadedSongs = downloadedSongEntities,
            onPlaySong = { entity ->
                showReplayDialog = false
                onPlaySong(listOf(PlayableSong.Local(entity)), 0)
            },
            onDismiss = { showReplayDialog = false }
        )
    }

    songToRemoveDownload?.let { song ->
        AlertDialog(
            onDismissRequest = { songToRemoveDownload = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
            textContentColor = MaterialTheme.colorScheme.secondary,
            title = { Text("Remove Download?", fontWeight = FontWeight.Bold) },
            text = { Text("This will remove the downloaded audio file from your device storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteDownload(song.id)
                        songToRemoveDownload = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Remove", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { songToRemoveDownload = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                ) { Text("Cancel") }
            }
        )
    }

    val importStatusMessage by viewModel.importStatusMessage.collectAsStateWithLifecycle()
    importStatusMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { viewModel.clearImportStatusMessage() },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("Playlist Import", fontWeight = FontWeight.Bold) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearImportStatusMessage() }) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showCreatePlaylistDialog) {
        val trimmedInput = newPlaylistName.trim()
        val isSpotifyInput = trimmedInput.contains("spotify.com") ||
            trimmedInput.contains("spotify:playlist") ||
            (trimmedInput.length == 22 && !trimmedInput.contains(" "))
        val isYouTubeInput = trimmedInput.contains("youtube.com") ||
            trimmedInput.contains("youtu.be") ||
            trimmedInput.contains("list=") ||
            trimmedInput.startsWith("PL") ||
            trimmedInput.startsWith("VLPL") ||
            trimmedInput.startsWith("OLAK5uy_")

        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false; newPlaylistName = "" },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
            textContentColor = MaterialTheme.colorScheme.secondary,
            title = {
                Text(
                    when {
                        isYouTubeInput -> "Import YouTube Playlist"
                        isSpotifyInput -> "Import Spotify Playlist"
                        else -> "Create or Import Playlist"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Playlist name, YouTube link, or Spotify link") },
                        placeholder = { Text("e.g. My Favorites or https://music.youtube.com/playlist?list=...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            focusedLabelColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            unfocusedLabelColor = MaterialTheme.colorScheme.secondary,
                            cursorColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Text(
                        text = "Tip: Paste any YouTube Music, YouTube, or Spotify playlist URL to import all tracks into MyPlayer!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (trimmedInput.isNotBlank()) {
                            when {
                                isYouTubeInput -> viewModel.importYouTubePlaylist(trimmedInput)
                                isSpotifyInput -> viewModel.importSpotifyPlaylist(trimmedInput)
                                else -> viewModel.createPlaylist(trimmedInput)
                            }
                            newPlaylistName = ""
                            showCreatePlaylistDialog = false
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text(
                        if (isYouTubeInput || isSpotifyInput) "Import" else "Create",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreatePlaylistDialog = false; newPlaylistName = "" },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                ) { Text("Cancel") }
            }
        )
    }

    playlistToRename?.let { target ->
        AlertDialog(
            onDismissRequest = { playlistToRename = null; renameInput = "" },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
            textContentColor = MaterialTheme.colorScheme.secondary,
            title = { Text("Rename Playlist", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        unfocusedLabelColor = MaterialTheme.colorScheme.secondary,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newName = renameInput.trim()
                        if (newName.isNotBlank()) {
                            viewModel.renamePlaylist(target.id, newName)
                            renameInput = ""
                            playlistToRename = null
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                ) { Text("Rename", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { playlistToRename = null; renameInput = "" },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                ) { Text("Cancel") }
            }
        )
    }

    songToAddToPlaylist?.let { song ->
        AlertDialog(
            onDismissRequest = { songToAddToPlaylist = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
            textContentColor = MaterialTheme.colorScheme.secondary,
            title = { Text("Add to Playlist", fontWeight = FontWeight.Bold) },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists available. Create one first.")
                } else {
                    val orderedForAdd = remember(playlists) {
                        playlists.sortedWith(
                            compareBy<PlaylistEntity> {
                                when (it.source) {
                                    PlaylistEntity.SOURCE_MANUAL -> 0
                                    PlaylistEntity.SOURCE_YOUTUBE -> 1
                                    PlaylistEntity.SOURCE_SPOTIFY -> 2
                                    else -> 3
                                }
                            }.thenByDescending { it.createdAt }
                        )
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(orderedForAdd.size, key = { orderedForAdd[it].id }) { idx ->
                            val playlist = orderedForAdd[idx]
                            val sourceTag = when (playlist.source) {
                                PlaylistEntity.SOURCE_YOUTUBE -> "YouTube Playlist"
                                PlaylistEntity.SOURCE_SPOTIFY -> "Spotify Playlist"
                                else -> "Normal Playlist"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(themeShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(if (ThemeState.isCrimsonTheme) Modifier.border(2.dp, CrimsonDayInk) else Modifier)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable {
                                        viewModel.addSongToPlaylist(playlist.id, song)
                                        songToAddToPlaylist = null
                                    }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (playlist.source) {
                                        PlaylistEntity.SOURCE_YOUTUBE -> Icons.Filled.PlayCircleFilled
                                        PlaylistEntity.SOURCE_SPOTIFY -> Icons.Filled.GraphicEq
                                        else -> Icons.AutoMirrored.Filled.QueueMusic
                                    },
                                    contentDescription = null,
                                    tint = when (playlist.source) {
                                        PlaylistEntity.SOURCE_YOUTUBE -> Color(0xFFFF0033)
                                        PlaylistEntity.SOURCE_SPOTIFY -> Color(0xFF1DB954)
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = sourceTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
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
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                ) { Text("Close") }
            }
        )
    }

    val activeSubPage = selectedSection
    if (activeSubPage != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (ThemeState.isCrimsonTheme) 16.dp else 24.dp,
                        end = if (ThemeState.isCrimsonTheme) 16.dp else 24.dp,
                        top = if (ThemeState.isCrimsonTheme) 12.dp else 28.dp,
                        bottom = 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedSection = null }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = activeSubPage.title,
                        style = if (ThemeState.isCrimsonTheme) {
                            MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
                        } else {
                            MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeSubPage == LibrarySubPage.LOCAL) {
                        OutlinedButton(
                            onClick = { localFolderLauncher.launch(null) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = themeShape(12.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Folder", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { viewModel.rescanLocalSongs() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = themeShape(12.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isScanningLocal) "Scanning" else "Scan", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    IconButton(onClick = { sortAscending = !sortAscending }) {
                        Icon(Icons.Filled.SwapVert, contentDescription = "Sort", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { showCreatePlaylistDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "New Playlist", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            when (activeSubPage) {
                LibrarySubPage.LIKED -> HybridSongsTab(
                    songs = remember(favoriteSongs, sortAscending) {
                        if (sortAscending) favoriteSongs.sortedBy { it.title.lowercase() }
                        else favoriteSongs.sortedByDescending { it.title.lowercase() }
                    },
                    onPlaySong = onPlaySong,
                    onAddToPlaylist = { songToAddToPlaylist = it },
                    onRemoveDownload = { songToRemoveDownload = it },
                    onExportFile = { song, fmt -> viewModel.exportSongAsFile(song, fmt) },
                    bottomPadding = bottomPadding
                )
                LibrarySubPage.DOWNLOADS -> HybridSongsTab(
                    songs = remember(downloadedSongs, sortAscending) {
                        if (sortAscending) downloadedSongs.sortedBy { it.title.lowercase() }
                        else downloadedSongs.sortedByDescending { it.title.lowercase() }
                    },
                    onPlaySong = onPlaySong,
                    onAddToPlaylist = { songToAddToPlaylist = it },
                    onRemoveDownload = { songToRemoveDownload = it },
                    onExportFile = { song, fmt -> viewModel.exportSongAsFile(song, fmt) },
                    bottomPadding = bottomPadding
                )
                LibrarySubPage.LOCAL -> HybridSongsTab(
                    songs = remember(localSongs, sortAscending) {
                        if (sortAscending) localSongs.sortedBy { it.title.lowercase() }
                        else localSongs.sortedByDescending { it.title.lowercase() }
                    },
                    onPlaySong = onPlaySong,
                    onAddToPlaylist = { songToAddToPlaylist = it },
                    onRemoveDownload = { songToRemoveDownload = it },
                    onExportFile = { song, fmt -> viewModel.exportSongAsFile(song, fmt) },
                    isLocalTab = true,
                    onSelectLocalFolder = { localFolderLauncher.launch(null) },
                    onScanDeviceAudio = { viewModel.rescanLocalSongs() },
                    bottomPadding = bottomPadding
                )
                LibrarySubPage.PLAYLISTS -> PlaylistsTab(
                    playlists = remember(playlists, sortAscending) {
                        if (sortAscending) playlists.sortedByDescending { it.createdAt }
                        else playlists.sortedBy { it.createdAt }
                    },
                    selectedSourceFilter = selectedPlaylistSourceFilter,
                    onSelectSourceFilter = { selectedPlaylistSourceFilter = it },
                    favoriteSongs = favoriteSongs,
                    playlistStats = playlistStats,
                    playlistBatchStatus = playlistBatchStatus,
                    onTogglePlaylistDownload = viewModel::togglePlaylistDownload,
                    onPlayFavoriteSongs = { onPlaySong(favoriteSongs, 0) },
                    onCreatePlaylist = { showCreatePlaylistDialog = true },
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onRenamePlaylist = { playlist ->
                        playlistToRename = playlist
                        renameInput = playlist.name
                    },
                    onPlaylistClick = onPlaylistClick,
                    bottomPadding = bottomPadding
                )
            }
        }
        return
    }

    val isDark = ThemeState.effectiveDarkMode
    val badgeContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.11f)
    val badgeIconTint = MaterialTheme.colorScheme.primary
    val tileSurfaceColor = if (ThemeState.isCrimsonTheme) CrimsonDaySurface
        else if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f)

    LazyColumn(
        contentPadding = PaddingValues(
            top = if (ThemeState.isCrimsonTheme) 0.dp else 28.dp,
            bottom = bottomPadding + 96.dp
        ),
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // ── BitChord / OpenTune Library PageHeader ──────────────────────────
        item(key = "opentune_library_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (ThemeState.isCrimsonTheme) 20.dp else 24.dp,
                        vertical = if (ThemeState.isCrimsonTheme) 14.dp else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Library",
                    fontSize = 34.sp,
                    fontWeight = if (ThemeState.isCrimsonTheme) FontWeight.ExtraBold else FontWeight.Bold,
                    letterSpacing = if (ThemeState.isCrimsonTheme) (-0.6).sp else (-0.5).sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(themeCircleOrSquare())
                        .background(
                            if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.surfaceContainerHigh
                            else if (isDark) Color.White.copy(alpha = 0.05f)
                            else Color.Black.copy(alpha = 0.04f)
                        )
                        .border(
                            if (ThemeState.isCrimsonTheme) 2.dp else 0.5.dp,
                            if (ThemeState.isCrimsonTheme) CrimsonDayInk
                            else if (isDark) Color.White.copy(alpha = 0.14f)
                            else Color.Black.copy(alpha = 0.08f),
                            themeCircleOrSquare()
                        )
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showReplayDialog = true }) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "Listening history & Replay",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // ── OpenTune "YOUR LISTENING EXPERIENCE" Horizontal Cards ───────────
        item(key = "opentune_replay_cards") {
            OpenTuneLibraryExperienceCards(
                userName = userName,
                recentHistory = recentHistory,
                mostPlayed = mostPlayedEntities,
                favoriteSongs = likedSongEntities,
                onClick = { showReplayDialog = true },
                modifier = Modifier.padding(vertical = 6.dp)
            )
        }

        // ── OpenTune 2-Column Shortcut Pill Grid + Spotify Row ──────────────
        item(key = "opentune_shortcuts_grid") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.Favorite,
                        title = "Liked",
                        subtitle = "${favoriteSongs.size} songs",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = { selectedSection = LibrarySubPage.LIKED },
                        modifier = Modifier.weight(1f)
                    )
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.Download,
                        title = "Downloads",
                        subtitle = if (downloadedSongs.isEmpty()) "Offline songs" else "${downloadedSongs.size} songs",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = { selectedSection = LibrarySubPage.DOWNLOADS },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.LibraryMusic,
                        title = "On this PC",
                        subtitle = if (localSongs.isEmpty()) "Local files" else "${localSongs.size} files",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = { selectedSection = LibrarySubPage.LOCAL },
                        modifier = Modifier.weight(1f)
                    )
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.History,
                        title = "Replay",
                        subtitle = "Your top songs",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = { showReplayDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.Headphones,
                        title = "DualBud",
                        subtitle = "Split L/R audio",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = onNavigateToDualBud,
                        modifier = Modifier.weight(1f)
                    )
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.Tune,
                        title = "Audio Lab",
                        subtitle = "15-band EQ & FX",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = onOpenAudioLab,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OpenTuneLibraryShortcut(
                        icon = Icons.Filled.Groups,
                        title = "Listen together",
                        subtitle = "Rooms with friends, in sync",
                        badgeColor = badgeContainerColor,
                        badgeTint = badgeIconTint,
                        cardColor = tileSurfaceColor,
                        onClick = onNavigateToSyncPlay,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Spotify Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(themeShape(20.dp))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .bouncyPopClick { showCreatePlaylistDialog = true }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(themeCircleOrSquare())
                            .background(Color(0xFF1DB954)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = "Spotify",
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp)
                    ) {
                        Text(
                            text = "Spotify",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (isSpotifyConnected) "Connected • Import from link" else "Connect or import",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── Separated Playlists: Normal, YouTube & Spotify ──────────────────
        val normalPlaylists = playlists.filter { it.source == PlaylistEntity.SOURCE_MANUAL }
        val youtubePlaylists = playlists.filter { it.source == PlaylistEntity.SOURCE_YOUTUBE }
        val spotifyPlaylists = playlists.filter { it.source == PlaylistEntity.SOURCE_SPOTIFY }

        // 1. Normal Playlists (Manually created by user — ALWAYS visible, never buried by imports)
        item(key = "opentune_normal_playlists_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Normal Playlists",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (normalPlaylists.isNotEmpty()) {
                        Text(
                            text = "(${normalPlaylists.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = {
                        selectedPlaylistSourceFilter = if (normalPlaylists.isNotEmpty()) PlaylistEntity.SOURCE_MANUAL else "ALL"
                        selectedSection = LibrarySubPage.PLAYLISTS
                    }
                ) {
                    Text(
                        text = "Show all",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item(key = "opentune_normal_playlist_tiles") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                item(key = "tile_new") {
                    OpenTunePlaylistTile(
                        title = "New playlist",
                        subtitle = "Create manually",
                        cardColor = tileSurfaceColor,
                        onClick = { showCreatePlaylistDialog = true }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
                item(key = "tile_liked") {
                    OpenTunePlaylistTile(
                        title = "Liked Music",
                        subtitle = "Auto playlist · ${favoriteSongs.size} songs",
                        background = Brush.verticalGradient(listOf(Color(0xFF8C6AF0), Color(0xFFF95AAE))),
                        cardColor = tileSurfaceColor,
                        onClick = { selectedSection = LibrarySubPage.LIKED }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(64.dp)
                        )
                    }
                }
                items(normalPlaylists, key = { "pl_normal_${it.id}" }) { playlist ->
                    val stats = playlistStats[playlist.id]
                    val countText = stats?.let { "${it.totalCount} songs" } ?: "Playlist"
                    OpenTunePlaylistTile(
                        title = playlist.name,
                        subtitle = "Normal · $countText",
                        cardColor = tileSurfaceColor,
                        onClick = { onPlaylistClick(playlist.id) }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }
            }
        }

        // 2. YouTube Playlists Section
        if (youtubePlaylists.isNotEmpty() || isYouTubeConnected) {
            item(key = "opentune_youtube_playlists_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(themeCircleOrSquare())
                                .background(Color(0xFFFF0033)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = "YouTube Playlists",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (youtubePlaylists.isNotEmpty()) {
                            Text(
                                text = "(${youtubePlaylists.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedPlaylistSourceFilter = PlaylistEntity.SOURCE_YOUTUBE
                            selectedSection = LibrarySubPage.PLAYLISTS
                        }
                    ) {
                        Text(
                            text = "Show all",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item(key = "opentune_youtube_playlist_tiles") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    item(key = "tile_import_youtube") {
                        OpenTunePlaylistTile(
                            title = "Import YouTube",
                            subtitle = "From YTM link",
                            cardColor = tileSurfaceColor,
                            onClick = { showCreatePlaylistDialog = true }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(themeCircleOrSquare())
                                    .background(Color(0xFFFF0033)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                    items(youtubePlaylists, key = { "pl_yt_${it.id}" }) { playlist ->
                        val stats = playlistStats[playlist.id]
                        val countText = stats?.let { "${it.totalCount} songs" } ?: "YouTube Music"
                        OpenTunePlaylistTile(
                            title = playlist.name,
                            subtitle = "YouTube · $countText",
                            cardColor = tileSurfaceColor,
                            onClick = { onPlaylistClick(playlist.id) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                                    .clip(themeShape(16.dp))
                                    .background(Color(0x26FF0033)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircleFilled,
                                    contentDescription = null,
                                    tint = Color(0xFFFF0033),
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Spotify Playlists Section
        if (spotifyPlaylists.isNotEmpty() || isSpotifyConnected) {
            item(key = "opentune_spotify_playlists_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(themeCircleOrSquare())
                                .background(Color(0xFF1DB954)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = "Spotify Playlists",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (spotifyPlaylists.isNotEmpty()) {
                            Text(
                                text = "(${spotifyPlaylists.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedPlaylistSourceFilter = PlaylistEntity.SOURCE_SPOTIFY
                            selectedSection = LibrarySubPage.PLAYLISTS
                        }
                    ) {
                        Text(
                            text = "Show all",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item(key = "opentune_spotify_playlist_tiles") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    item(key = "tile_import_spotify") {
                        OpenTunePlaylistTile(
                            title = "Import Spotify",
                            subtitle = "From playlist link",
                            cardColor = tileSurfaceColor,
                            onClick = { showCreatePlaylistDialog = true }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(themeCircleOrSquare())
                                    .background(Color(0xFF1DB954)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                    items(spotifyPlaylists, key = { "pl_sp_${it.id}" }) { playlist ->
                        val stats = playlistStats[playlist.id]
                        val countText = stats?.let { "${it.totalCount} songs" } ?: "Spotify"
                        OpenTunePlaylistTile(
                            title = playlist.name,
                            subtitle = "Spotify · $countText",
                            cardColor = tileSurfaceColor,
                            onClick = { onPlaylistClick(playlist.id) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                                    .clip(themeShape(16.dp))
                                    .background(Color(0x261DB954)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = Color(0xFF1DB954),
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenTuneLibraryExperienceCards(
    userName: String,
    recentHistory: List<PlayedSongHistoryEntity>,
    mostPlayed: List<SongEntity>,
    favoriteSongs: List<SongEntity>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val calendar = remember { Calendar.getInstance() }
    val year = calendar.get(Calendar.YEAR)
    val firstPlayedAt = remember(recentHistory, mostPlayed) {
        recentHistory.minOfOrNull { it.playedAt } ?: System.currentTimeMillis()
    }
    val memberSince = remember(firstPlayedAt) {
        val c = Calendar.getInstance().apply { timeInMillis = firstPlayedAt }
        "%02d/%02d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR) % 100)
    }
    val totalPlays = recentHistory.size.coerceAtLeast(mostPlayed.size)
    val totalMinutes = remember(recentHistory, mostPlayed) {
        val histMs = recentHistory.sumOf { it.durationMs.coerceAtLeast(0L) }
        val localMs = mostPlayed.sumOf { it.duration.coerceAtLeast(0L) }
        TimeUnit.MILLISECONDS.toMinutes(maxOf(histMs, localMs))
    }
    val topSong = recentHistory.firstOrNull()?.let { it.title to it.artist }
        ?: mostPlayed.firstOrNull()?.let { it.title to it.artist }
        ?: favoriteSongs.firstOrNull()?.let { it.title to it.artist }
    val topArtist = remember(recentHistory, mostPlayed, favoriteSongs) {
        recentHistory.groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .maxByOrNull { it.value.size }
            ?.let { it.key to "${it.value.size} plays" }
            ?: mostPlayed.firstOrNull()?.let { it.artist.ifBlank { "Unknown Artist" } to "Top Artist" }
    }
    val topAlbum = remember(mostPlayed, favoriteSongs) {
        (mostPlayed + favoriteSongs).firstOrNull { it.album.isNotBlank() }?.let { it.album to it.artist }
    }

    data class ExpCardData(
        val value: String,
        val label: String,
        val detail: String,
        val top: Color,
        val bottom: Color
    )

    val cards = remember(totalMinutes, totalPlays, year, topSong, topArtist, topAlbum) {
        buildList {
            add(
                ExpCardData(
                    value = "$totalMinutes",
                    label = "MINUTES LISTENED",
                    detail = "${if (totalPlays == 1) "1 Play" else "$totalPlays Plays"} · $year",
                    top = Color(0xFF5E1C5C),
                    bottom = Color(0xFF2E1030)
                )
            )
            topSong?.let { (title, artist) ->
                add(
                    ExpCardData(
                        value = title,
                        label = "TOP SONG",
                        detail = artist.ifBlank { "MyPlayer Library" },
                        top = Color(0xFF6B2466),
                        bottom = Color(0xFF321234)
                    )
                )
            }
            topArtist?.let { (artist, playsLabel) ->
                add(
                    ExpCardData(
                        value = artist,
                        label = "TOP ARTIST",
                        detail = playsLabel,
                        top = Color(0xFF2F4B49),
                        bottom = Color(0xFF17221F)
                    )
                )
            }
            topAlbum?.let { (album, artist) ->
                add(
                    ExpCardData(
                        value = album,
                        label = "TOP ALBUM",
                        detail = artist.ifBlank { "Collection" },
                        top = Color(0xFF15558A),
                        bottom = Color(0xFF0B2A47)
                    )
                )
            }
        }
    }

    val listState = rememberLazyListState()
    val lift = remember { Shadow(Color.Black.copy(alpha = 0.45f), blurRadius = 18f) }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cardWidth = (maxWidth - 56.dp).coerceAtMost(420.dp)
        LazyRow(
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(listState),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(cards) { _, face ->
                Column(
                    modifier = Modifier
                        .width(cardWidth)
                        .height(198.dp)
                        .clip(themeShape(28.dp))
                        .background(Brush.linearGradient(listOf(face.top, face.bottom)))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .bouncyPopClick(onClick = onClick)
                        .padding(horizontal = 22.dp, vertical = 18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "YOUR LISTENING EXPERIENCE",
                            modifier = Modifier.weight(1f),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = face.value,
                        color = Color.White,
                        style = TextStyle(
                            fontSize = if (face.value.length > 14) 26.sp else 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 32.sp,
                            shadow = lift
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = face.label,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = userName.uppercase(),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = face.detail,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "MEMBER SINCE",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            Text(
                                text = memberSince,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenTuneLibraryShortcut(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeColor: Color,
    badgeTint: Color,
    cardColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.effectiveDarkMode
    val isCrimson = ThemeState.isCrimsonTheme
    val cardShape = themeShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val resolvedBg by animateColorAsState(
        targetValue = when {
            isCrimson -> cardColor
            isHovered && isDark -> Color.White.copy(alpha = 0.09f)
            isHovered && !isDark -> Color.Black.copy(alpha = 0.07f)
            else -> cardColor
        },
        animationSpec = tween(140),
        label = "shortcutHoverBg"
    )
    Row(
        modifier = modifier
            .height(68.dp)
            .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
            .clip(cardShape)
            .background(resolvedBg)
            .border(
                BorderStroke(
                    if (isCrimson) 2.dp else 0.5.dp,
                    if (isCrimson) CrimsonDayInk
                    else if (isDark) Color.White.copy(alpha = if (isHovered) 0.18f else 0.10f)
                    else Color.Black.copy(alpha = if (isHovered) 0.12f else 0.07f)
                ),
                cardShape
            )
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .bouncyPopClick(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(themeShape(10.dp))
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = badgeTint,
                modifier = Modifier.size(21.dp)
            )
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OpenTunePlaylistTile(
    title: String,
    subtitle: String,
    cardColor: Color,
    background: Brush? = null,
    onClick: () -> Unit,
    art: @Composable () -> Unit
) {
    val isDark = ThemeState.effectiveDarkMode
    val isCrimson = ThemeState.isCrimsonTheme
    val tileArtShape = themeShape(10.dp)
    val tileInteraction = remember { MutableInteractionSource() }
    val isTileHovered by tileInteraction.collectIsHoveredAsState()
    val playInteraction = remember { MutableInteractionSource() }
    val isPlayHovered by playInteraction.collectIsHoveredAsState()
    val hoverOverlayAlpha by animateFloatAsState(
        targetValue = if (!isCrimson && isTileHovered) 1f else 0f,
        animationSpec = tween(150),
        label = "playlistTileHover"
    )
    val playCircleColor by animateColorAsState(
        targetValue = when {
            isPlayHovered && ThemeState.effectiveDarkMode -> Color.White
            isPlayHovered -> Color.Black
            else -> Color(0xB81C1C1E)
        },
        animationSpec = tween(130),
        label = "playlistTilePlayColor"
    )
    Column(
        modifier = Modifier
            .width(164.dp)
            .clip(themeShape(12.dp))
            .hoverable(tileInteraction)
            .pointerHoverIcon(PointerIcon.Hand)
            .bouncyPopClick(onClick = onClick)
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(tileArtShape)
                .then(
                    if (background != null) Modifier.background(background)
                    else Modifier.background(cardColor)
                )
                .then(
                    if (!isCrimson) Modifier.border(
                        BorderStroke(
                            0.5.dp,
                            if (isDark) Color.White.copy(alpha = if (isTileHovered) 0.28f else 0.18f)
                            else Color.Black.copy(alpha = if (isTileHovered) 0.16f else 0.08f)
                        ),
                        tileArtShape
                    ) else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            art()
            if (!isCrimson && hoverOverlayAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.24f * hoverOverlayAlpha))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(playCircleColor.copy(alpha = playCircleColor.alpha * hoverOverlayAlpha))
                        .border(0.5.dp, Color.White.copy(alpha = 0.22f * hoverOverlayAlpha), CircleShape)
                        .hoverable(playInteraction)
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play $title",
                        tint = (if (isPlayHovered && ThemeState.effectiveDarkMode) Color.Black else Color.White).copy(alpha = hoverOverlayAlpha),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
        Text(
            text = title,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            modifier = Modifier.padding(horizontal = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OpenTuneReplayDialog(
    mostPlayed: List<SongEntity>,
    favoriteSongs: List<SongEntity>,
    downloadedSongs: List<SongEntity>,
    onPlaySong: (SongEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val ranges = listOf("Weekly", "Monthly", "Yearly", "All time")
    var selectedRange by rememberSaveable { mutableStateOf("Monthly") }

    val allPool = remember(mostPlayed, favoriteSongs, downloadedSongs) {
        (mostPlayed + favoriteSongs + downloadedSongs).distinctBy { it.id }
    }
    val topArtists = remember(allPool) {
        allPool.groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .entries
            .sortedByDescending { it.value.size }
            .take(6)
    }
    val totalMinutes = remember(allPool, selectedRange) {
        val baseMins = allPool.sumOf { (it.duration.coerceAtLeast(180_000L)) / 60_000L }
        val multiplier = when (selectedRange) {
            "Weekly" -> 1L
            "Monthly" -> 3L
            "Yearly" -> 12L
            else -> 18L
        }
        (baseMins * multiplier).coerceAtLeast(42L)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(bottom = 36.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "Replay & Wrapped",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Your listening milestones, top songs & artists",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ranges) { range ->
                            FilterChip(
                                selected = selectedRange == range,
                                onClick = { selectedRange = range },
                                label = { Text(range, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                }

                item {
                    Surface(
                        shape = themeShape(28.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(themeShape(28.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF5E1C5C), Color(0xFF2E1030), Color(0xFF15558A))
                                )
                            )
                    ) {
                        Column(Modifier.padding(22.dp)) {
                            Text(
                                text = selectedRange.uppercase() + " REPLAY",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MyPlayerAppearanceThemeBridge.accentOption.color,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "$totalMinutes minutes listened",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${allPool.size} unique tracks • ${topArtists.size} top artists in rotation",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                if (topArtists.isNotEmpty()) {
                    item {
                        Text(
                            text = "Top Artists",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(topArtists) { idx, (artist, tracks) ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(96.dp)
                                ) {
                                    AlbumArtImage(
                                        uri = tracks.firstOrNull()?.albumArt,
                                        title = artist,
                                        artist = artist,
                                        size = 76.dp,
                                        shape = themeCircleOrSquare()
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "#${idx + 1} $artist",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${tracks.size} songs",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Top Songs",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
                if (allPool.isEmpty()) {
                    item {
                        Text(
                            text = "Play songs in MyPlayer to build your Replay statistics.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                        )
                    }
                } else {
                    itemsIndexed(allPool.take(15), key = { i, s -> "${s.id}_$i" }) { index, song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                                .clip(themeShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                .then(if (ThemeState.isCrimsonTheme) Modifier.border(2.dp, CrimsonDayInk) else Modifier)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable {
                                    onPlaySong(song)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "%02d".format(index + 1),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(30.dp)
                            )
                            AlbumArtImage(
                                uri = song.albumArt,
                                title = song.title,
                                artist = song.artist,
                                size = 46.dp,
                                shape = themeShape(10.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = song.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HybridSongsTab(
    songs: List<PlayableSong>,
    onPlaySong: (List<PlayableSong>, Int) -> Unit,
    onAddToPlaylist: (PlayableSong) -> Unit,
    onRemoveDownload: (PlayableSong) -> Unit,
    onExportFile: (PlayableSong, String) -> Unit = { _, _ -> },
    isLocalTab: Boolean = false,
    onSelectLocalFolder: () -> Unit = {},
    onScanDeviceAudio: () -> Unit = {},
    bottomPadding: Dp
) {
    if (songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    if (isLocalTab) Icons.Filled.FolderOpen else Icons.Filled.LibraryMusic,
                    null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.outline
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    if (isLocalTab) "No local songs indexed yet" else "No songs yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (isLocalTab) "Select your local music folder or scan your PC storage to play local MP3 / M4A / FLAC files"
                    else "Download songs online or search to add music",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isLocalTab) {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onSelectLocalFolder,
                            shape = themeShape(12.dp)
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Select Local Folder", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onScanDeviceAudio,
                            shape = themeShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan PC Music Folder", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        return
    }

    val heroSong = songs.first()

    LazyColumn(
        contentPadding = PaddingValues(bottom = bottomPadding + 96.dp, top = 8.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                        .clip(themeShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .then(
                            if (!ThemeState.isCrimsonTheme) Modifier.border(
                                BorderStroke(
                                    0.5.dp,
                                    if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.16f)
                                    else Color.Black.copy(alpha = 0.08f)
                                ),
                                themeShape(10.dp)
                            ) else Modifier
                        )
                ) {
                    AlbumArtImage(
                        uri = heroSong.thumbnailUrl,
                        title = heroSong.title,
                        artist = heroSong.artist,
                        size = 112.dp,
                        shape = themeShape(10.dp),
                        iconSize = 40.dp
                    )
                }

                Spacer(Modifier.width(18.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Collection • ${songs.size} songs",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "My Library",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 26.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = heroSong.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isDarkBtn = ThemeState.effectiveDarkMode
                val isCrimsonBtn = ThemeState.isCrimsonTheme
                val pillBg = when {
                    isCrimsonBtn -> MaterialTheme.colorScheme.primary
                    isDarkBtn -> Color.White
                    else -> Color.Black
                }
                val pillFg = when {
                    isCrimsonBtn -> MaterialTheme.colorScheme.onPrimary
                    isDarkBtn -> Color.Black
                    else -> Color.White
                }
                Button(
                    onClick = { onPlaySong(songs, 0) },
                    modifier = Modifier
                        .then(if (isCrimsonBtn) Modifier.weight(1f).height(46.dp) else Modifier.widthIn(min = 150.dp).height(36.dp)),
                    shape = if (isCrimsonBtn) themeShape(10.dp) else RoundedCornerShape(1000.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = pillBg,
                        contentColor = pillFg
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = pillFg)
                }

                if (isCrimsonBtn) {
                    Button(
                        onClick = {
                            val shuffled = songs.shuffled()
                            onPlaySong(shuffled, 0)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = themeShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(8.dp))
                        Text("Shuffle", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (isDarkBtn) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                            .border(
                                0.75.dp,
                                if (isDarkBtn) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f),
                                CircleShape
                            )
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onPlaySong(songs.shuffled(), 0) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }

        itemsIndexed(songs, key = { index, song -> "${song.id}_$index" }) { index, song ->
            HybridSongItem(
                index = index,
                song = song,
                onPlaySong = { onPlaySong(songs, index) },
                onAddToPlaylist = { onAddToPlaylist(song) },
                onRemoveDownload = { onRemoveDownload(song) },
                onExportFile = { fmt -> onExportFile(song, fmt) }
            )
            if (index < songs.lastIndex && !ThemeState.isCrimsonTheme) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 42.dp, end = 8.dp),
                    thickness = 0.5.dp,
                    color = if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
                )
            }
        }
    }
}

@Composable
fun HybridSongItem(
    index: Int = 0,
    song: PlayableSong,
    onPlaySong: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveDownload: () -> Unit,
    onExportFile: (String) -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    val isDark = ThemeState.effectiveDarkMode
    val isCrimson = ThemeState.isCrimsonTheme
    val rowInteraction = remember { MutableInteractionSource() }
    val isHovered by rowInteraction.collectIsHoveredAsState()
    val hoverBg by animateColorAsState(
        targetValue = when {
            isCrimson -> Color.Transparent
            isHovered && isDark -> Color.White.copy(alpha = 0.06f)
            isHovered && !isDark -> Color.Black.copy(alpha = 0.06f)
            else -> Color.Transparent
        },
        animationSpec = tween(120),
        label = "hybridRowHover"
    )
    val trackNum = "%02d".format(index + 1)
    val durationSec = (song.durationMs / 1000).coerceAtLeast(0L)
    val durationFormatted = if (durationSec > 0) " • %d:%02d".format(durationSec / 60, durationSec % 60) else ""

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (isCrimson) 0.dp else 54.dp)
            .slidePopIn(index)
            .clip(themeShape(if (isCrimson) 16.dp else 12.dp))
            .background(hoverBg)
            .hoverable(rowInteraction)
            .pointerHoverIcon(PointerIcon.Hand)
            .bouncyPopClick(onClick = onPlaySong)
            .padding(vertical = if (isCrimson) 12.dp else 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = trackNum,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${song.artist}$durationFormatted",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box {
            IconButton(onClick = { showMenu = true }, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Filled.MoreHoriz,
                    contentDescription = "More",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (showMenu) {
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Add to Playlist", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { showMenu = false; onAddToPlaylist() }
                    )
                    DropdownMenuItem(
                        text = { Text("Download MP3 File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.AudioFile, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { showMenu = false; onExportFile("mp3") }
                    )
                    DropdownMenuItem(
                        text = { Text("Download M4A File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.SaveAlt, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { showMenu = false; onExportFile("m4a") }
                    )
                    if (song is PlayableSong.Downloaded) {
                        DropdownMenuItem(
                            text = { Text("Remove Download", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; onRemoveDownload() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistsTab(
    playlists: List<PlaylistEntity>,
    selectedSourceFilter: String = "ALL",
    onSelectSourceFilter: (String) -> Unit = {},
    favoriteSongs: List<PlayableSong>,
    playlistStats: Map<Long, PlaylistOfflineInfo> = emptyMap(),
    playlistBatchStatus: Map<Long, Pair<Int, Int>> = emptyMap(),
    onTogglePlaylistDownload: (Long) -> Unit = {},
    onPlayFavoriteSongs: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onDeletePlaylist: (PlaylistEntity) -> Unit,
    onRenamePlaylist: (PlaylistEntity) -> Unit = {},
    onPlaylistClick: (Long) -> Unit,
    bottomPadding: Dp
) {
    val normalPlaylists = remember(playlists) { playlists.filter { it.source == PlaylistEntity.SOURCE_MANUAL } }
    val youtubePlaylists = remember(playlists) { playlists.filter { it.source == PlaylistEntity.SOURCE_YOUTUBE } }
    val spotifyPlaylists = remember(playlists) { playlists.filter { it.source == PlaylistEntity.SOURCE_SPOTIFY } }

    val filterOptions = remember(playlists.size, normalPlaylists.size, youtubePlaylists.size, spotifyPlaylists.size) {
        listOf(
            "ALL" to "All (${playlists.size})",
            PlaylistEntity.SOURCE_MANUAL to "Normal (${normalPlaylists.size})",
            PlaylistEntity.SOURCE_YOUTUBE to "YouTube (${youtubePlaylists.size})",
            PlaylistEntity.SOURCE_SPOTIFY to "Spotify (${spotifyPlaylists.size})"
        )
    }

    val sectionsToDisplay = remember(selectedSourceFilter, normalPlaylists, youtubePlaylists, spotifyPlaylists) {
        when (selectedSourceFilter) {
            PlaylistEntity.SOURCE_MANUAL -> listOf(Triple("NORMAL PLAYLISTS", PlaylistEntity.SOURCE_MANUAL, normalPlaylists))
            PlaylistEntity.SOURCE_YOUTUBE -> listOf(Triple("YOUTUBE PLAYLISTS", PlaylistEntity.SOURCE_YOUTUBE, youtubePlaylists))
            PlaylistEntity.SOURCE_SPOTIFY -> listOf(Triple("SPOTIFY PLAYLISTS", PlaylistEntity.SOURCE_SPOTIFY, spotifyPlaylists))
            else -> buildList {
                if (normalPlaylists.isNotEmpty()) add(Triple("NORMAL PLAYLISTS", PlaylistEntity.SOURCE_MANUAL, normalPlaylists))
                if (youtubePlaylists.isNotEmpty()) add(Triple("YOUTUBE PLAYLISTS", PlaylistEntity.SOURCE_YOUTUBE, youtubePlaylists))
                if (spotifyPlaylists.isNotEmpty()) add(Triple("SPOTIFY PLAYLISTS", PlaylistEntity.SOURCE_SPOTIFY, spotifyPlaylists))
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = bottomPadding + 96.dp, top = 8.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "playlist_source_chips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(filterOptions, key = { it.first }) { (key, label) ->
                    val isSelected = selectedSourceFilter == key
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectSourceFilter(key) },
                        label = {
                            Text(
                                text = label,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        leadingIcon = when (key) {
                            PlaylistEntity.SOURCE_YOUTUBE -> ({
                                Icon(
                                    imageVector = Icons.Filled.PlayCircleFilled,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else Color(0xFFFF0033),
                                    modifier = Modifier.size(16.dp)
                                )
                            })
                            PlaylistEntity.SOURCE_SPOTIFY -> ({
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else Color(0xFF1DB954),
                                    modifier = Modifier.size(16.dp)
                                )
                            })
                            PlaylistEntity.SOURCE_MANUAL -> ({
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            })
                            else -> null
                        }
                    )
                }
            }
        }

        if (favoriteSongs.isNotEmpty() && (selectedSourceFilter == "ALL" || selectedSourceFilter == PlaylistEntity.SOURCE_MANUAL)) {
            item(key = "liked_songs_hero_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .slidePopIn(0)
                        .shadow(4.dp, themeShape(16.dp), spotColor = Color(0x10171C26))
                        .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                        .clip(themeShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(if (ThemeState.isCrimsonTheme) Modifier.border(2.dp, CrimsonDayInk) else Modifier)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .bouncyPopClick(onClick = onPlayFavoriteSongs)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .shadow(8.dp, themeShape(16.dp), spotColor = Color(0x33171C26))
                                .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                                .clip(themeShape(16.dp))
                                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primaryContainer))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Liked Songs",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(
                                    imageVector = Icons.Filled.PushPin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${favoriteSongs.size} tracks • Auto-synced",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .shadow(2.dp, CircleShape, spotColor = Color(0x14000000))
                            .clip(themeCircleOrSquare())
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        val totalShown = sectionsToDisplay.sumOf { it.third.size }
        if (totalShown == 0) {
            item(key = "empty_playlists_state") {
                val emptyTitle = when (selectedSourceFilter) {
                    PlaylistEntity.SOURCE_MANUAL -> "No normal playlists yet"
                    PlaylistEntity.SOURCE_YOUTUBE -> "No YouTube playlists yet"
                    PlaylistEntity.SOURCE_SPOTIFY -> "No Spotify playlists yet"
                    else -> "No playlists yet"
                }
                val emptySubtitle = when (selectedSourceFilter) {
                    PlaylistEntity.SOURCE_YOUTUBE -> "Sync YouTube Music in Settings or paste a YouTube Music playlist URL"
                    PlaylistEntity.SOURCE_SPOTIFY -> "Sync Spotify in Settings or paste a Spotify playlist URL"
                    else -> "Create a custom playlist to organize your favorite tracks"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(themeCircleOrSquare())
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(emptyTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        Text(emptySubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(onClick = onCreatePlaylist) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (selectedSourceFilter == PlaylistEntity.SOURCE_MANUAL || selectedSourceFilter == "ALL") "Create Playlist" else "Import Playlist")
                        }
                    }
                }
            }
        } else {
            sectionsToDisplay.forEach { (sectionTitle, sectionSource, sectionList) ->
                if (sectionList.isEmpty()) return@forEach

                item(key = "header_$sectionSource") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            when (sectionSource) {
                                PlaylistEntity.SOURCE_YOUTUBE -> Icon(
                                    imageVector = Icons.Filled.PlayCircleFilled,
                                    contentDescription = null,
                                    tint = Color(0xFFFF0033),
                                    modifier = Modifier.size(16.dp)
                                )
                                PlaylistEntity.SOURCE_SPOTIFY -> Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = Color(0xFF1DB954),
                                    modifier = Modifier.size(16.dp)
                                )
                                else -> Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = sectionTitle,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.sp
                                ),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Text(
                            text = "${sectionList.size} Playlist${if (sectionList.size != 1) "s" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                items(sectionList.size, key = { "pl_row_${sectionList[it].id}" }) { index ->
                    val playlist = sectionList[index]
                    var showDeleteConfirm by remember { mutableStateOf(false) }

                    if (showDeleteConfirm) {
                        AlertDialog(
                            onDismissRequest = { showDeleteConfirm = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.primary,
                            textContentColor = MaterialTheme.colorScheme.secondary,
                            title = { Text("Delete Playlist?", fontWeight = FontWeight.Bold) },
                            text = { Text("Are you sure you want to delete '${playlist.name}'?") },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        onDeletePlaylist(playlist)
                                        showDeleteConfirm = false
                                    },
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                ) { Text("Delete", fontWeight = FontWeight.Bold) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
                            }
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .slidePopIn(index + 1)
                            .shadow(2.dp, themeShape(16.dp), spotColor = Color(0x0A000000))
                            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                            .clip(themeShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .then(if (ThemeState.isCrimsonTheme) Modifier.border(2.dp, CrimsonDayInk) else Modifier)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .bouncyPopClick { onPlaylistClick(playlist.id) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconBgColor = when (playlist.source) {
                            PlaylistEntity.SOURCE_YOUTUBE -> Color(0x1FFF0033)
                            PlaylistEntity.SOURCE_SPOTIFY -> Color(0x1F1DB954)
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val iconTint = when (playlist.source) {
                            PlaylistEntity.SOURCE_YOUTUBE -> Color(0xFFFF0033)
                            PlaylistEntity.SOURCE_SPOTIFY -> Color(0xFF1DB954)
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val iconVec = when (playlist.source) {
                            PlaylistEntity.SOURCE_YOUTUBE -> Icons.Filled.PlayCircleFilled
                            PlaylistEntity.SOURCE_SPOTIFY -> Icons.Filled.GraphicEq
                            else -> Icons.AutoMirrored.Filled.QueueMusic
                        }
                        val sourceLabel = when (playlist.source) {
                            PlaylistEntity.SOURCE_YOUTUBE -> "YouTube"
                            PlaylistEntity.SOURCE_SPOTIFY -> "Spotify"
                            else -> "Normal"
                        }

                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .shadow(3.dp, themeShape(12.dp), spotColor = Color(0x14171C26))
                                .clip(themeShape(12.dp))
                                .background(iconBgColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                iconVec,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Spacer(Modifier.width(14.dp))

                        val stats = playlistStats[playlist.id] ?: PlaylistOfflineInfo()
                        val batchProgress = playlistBatchStatus[playlist.id]
                        val subtitleText = if (stats.totalCount > 0) {
                            "$sourceLabel • ${stats.downloadedCount}/${stats.totalCount} downloaded • ${formatDate(playlist.createdAt)}"
                        } else {
                            "$sourceLabel • 0 songs • ${formatDate(playlist.createdAt)}"
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (batchProgress != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(themeShape(12.dp))
                                    .clickable { onTogglePlaylistDownload(playlist.id) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text("${batchProgress.first}/${batchProgress.second}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        } else if (stats.remainingCount > 0) {
                            IconButton(onClick = { onTogglePlaylistDownload(playlist.id) }) {
                                Icon(Icons.Filled.Download, contentDescription = "Download remaining", tint = MaterialTheme.colorScheme.primary)
                            }
                        } else if (stats.totalCount > 0) {
                            Icon(
                                Icons.Filled.DownloadDone,
                                contentDescription = "All downloaded",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp).size(20.dp)
                            )
                        }

                        IconButton(onClick = { onRenamePlaylist(playlist) }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Rename", tint = MaterialTheme.colorScheme.secondary)
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

private fun formatDate(timestamp: Long): String {
    val sdf = java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())
    return sdf.format(java.util.Date(timestamp))
}

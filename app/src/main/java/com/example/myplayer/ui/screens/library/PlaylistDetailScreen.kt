package com.example.myplayer.ui.screens.library

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.example.myplayer.data.local.entity.PlaylistEntity
import com.example.myplayer.data.repository.HybridLibraryRepository
import com.example.myplayer.data.repository.MusicRepository
import com.example.myplayer.data.repository.PlayableSong
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.components.ClayIconButton
import com.example.myplayer.ui.theme.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

// ── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onBack: () -> Unit,
    onPlaySong: (List<PlayableSong>, Int) -> Unit,
    viewModel: PlaylistDetailViewModel = hiltViewModel()
) {
    LaunchedEffect(playlistId) { viewModel.setPlaylistId(playlistId) }

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val transitions by viewModel.transitions.collectAsStateWithLifecycle()
    val trackBpms by viewModel.trackBpms.collectAsStateWithLifecycle()
    val playlistBatchProgress by viewModel.playlistDownloadProgress.collectAsStateWithLifecycle()
    var showAddSheet by remember { mutableStateOf(false) }
    var isMixItMode by remember { mutableStateOf(false) }
    var editingPair by remember { mutableStateOf<Pair<PlayableSong, PlayableSong>?>(null) }
    var pairOutAnalysis by remember { mutableStateOf<com.example.myplayer.playback.automix.TrackAnalysis?>(null) }
    var pairInAnalysis by remember { mutableStateOf<com.example.myplayer.playback.automix.TrackAnalysis?>(null) }
    var isAnalyzingPair by remember { mutableStateOf(false) }
    var songToRemoveDownload by remember { mutableStateOf<PlayableSong?>(null) }

    LaunchedEffect(songs) {
        if (songs.isNotEmpty()) viewModel.refreshCachedBpms(songs)
    }

    editingPair?.let { (outSong, inSong) ->
        LaunchedEffect(outSong.id, inSong.id) {
            isAnalyzingPair = true
            pairOutAnalysis = viewModel.analyzeSongForMixIt(outSong)
            pairInAnalysis = viewModel.analyzeSongForMixIt(inSong)
            isAnalyzingPair = false
        }
        com.example.myplayer.ui.mixit.MixItEditorSheet(
            playlistId = playlistId,
            outSong = outSong,
            inSong = inSong,
            existing = transitions[outSong.id to inSong.id],
            outAnalysis = pairOutAnalysis,
            inAnalysis = pairInAnalysis,
            isAnalyzing = isAnalyzingPair,
            onDismiss = { editingPair = null },
            onSave = { entity ->
                if (playlist?.mixItEnabled != true) viewModel.toggleMixItEnabled(true)
                viewModel.saveTransition(entity)
            },
            onReset = { viewModel.deleteTransition(outSong.id, inSong.id) },
        )
    }
    val exportStatusMessage by viewModel.exportStatusMessage.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(exportStatusMessage) {
        exportStatusMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            viewModel.clearExportStatusMessage()
        }
    }

    // Playlist rename flow: editable name buffer prefilled from current playlist
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }

    songToRemoveDownload?.let { song ->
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
                        viewModel.deleteDownload(song.id)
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

    // Drag state
    var draggedSongId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isSavingOrder by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val itemSpacingPx = with(LocalDensity.current) { 12.dp.toPx() }
    val defaultItemStridePx = with(LocalDensity.current) { 82.dp.toPx() }

    val uniqueSongs = remember(songs) { songs.distinctBy { it.id } }
    var localSongs by remember(playlistId) { mutableStateOf(uniqueSongs) }
    if (draggedSongId == null && !isSavingOrder && localSongs != uniqueSongs) {
        localSongs = uniqueSongs
    }

    // Sync localSongs with DB songs only when not dragging or saving reorder
    LaunchedEffect(uniqueSongs, draggedSongId, isSavingOrder) {
        if (draggedSongId == null && !isSavingOrder) {
            localSongs = uniqueSongs
        }
    }

    if (showAddSheet) {
        AddSongsSheet(
            onDismiss = { showAddSheet = false },
            onAddSongs = { selectedSongs ->
                viewModel.addSongs(selectedSongs)
                showAddSheet = false
            },
            viewModel = viewModel
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClayIconButton(onClick = onBack, size = 48.dp) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }

            Spacer(Modifier.width(16.dp))

            Text(
                playlist?.name ?: "Playlist",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            ClayIconButton(
                onClick = {
                    renameInput = playlist?.name ?: ""
                    showRenameDialog = true
                },
                size = 48.dp
            ) {
                Icon(Icons.Filled.Edit, "Rename Playlist", tint = MaterialTheme.colorScheme.onSurface)
            }

            ClayIconButton(onClick = { showAddSheet = true }, size = 48.dp) {
                Icon(Icons.Filled.Add, "Add Songs", tint = ClayPrimary)
            }
        }

        if (showRenameDialog) {
            AlertDialog(
                onDismissRequest = { showRenameDialog = false; renameInput = "" },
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
                                viewModel.renamePlaylist(newName)
                                renameInput = ""
                                showRenameDialog = false
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) { Text("Rename", fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showRenameDialog = false; renameInput = "" },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                    ) { Text("Cancel") }
                }
            )
        }

        if (localSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .clayConcave(borderRadius = 50.dp, backgroundColor = MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = TextMuted, modifier = Modifier.size(48.dp))
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "No songs yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(24.dp))

                    Box(
                        modifier = Modifier
                            .claySurface(borderRadius = 24.dp, backgroundColor = MaterialTheme.colorScheme.surface)
                            .clickable { showAddSheet = true }
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Add, null, tint = ClayPrimary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Add Music", style = MaterialTheme.typography.labelLarge, color = ClayPrimary)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ── Stitch Screen 6 Album / Playlist Header ──────────────────────────
                item {
                    val firstSong = localSongs.firstOrNull()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isCrimsonHeader = ThemeState.isCrimsonTheme
                        val coverShape = themeShape(20.dp)
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .then(
                                    if (isCrimsonHeader) {
                                        Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp, enabled = true)
                                    } else {
                                        Modifier.shadow(8.dp, coverShape, spotColor = Color(0x22000000))
                                    }
                                )
                                .clip(coverShape)
                                .background(Color(0xFF262C38))
                                .then(if (isCrimsonHeader) Modifier.border(BorderStroke(2.5.dp, CrimsonDayInk), coverShape) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            AlbumArtImage(
                                uri = firstSong?.thumbnailUrl,
                                title = playlist?.name ?: "Playlist",
                                artist = "Collection",
                                size = 88.dp,
                                shape = coverShape,
                                iconSize = 34.dp
                            )
                        }

                        Spacer(Modifier.width(16.dp))

                        val downloadedCount = remember(localSongs) { localSongs.count { it is PlayableSong.Downloaded } }
                        val remainingCount = remember(localSongs) { localSongs.count { it is PlayableSong.Online } }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PLAYLIST • ${localSongs.size} SONGS • $downloadedCount DOWNLOADED",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                ),
                                color = MaterialTheme.colorScheme.secondary,
                                fontSize = 11.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = playlist?.name ?: "Playlist",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Main Action Buttons: [> Play] and [Shuffle] + Mix It
                    val isCrimsonActions = ThemeState.isCrimsonTheme
                    val actionBtnShape = themeShape(24.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.activateMixContextForPlayback()
                                onPlaySong(localSongs, 0)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .then(
                                    if (isCrimsonActions) {
                                        Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, enabled = true)
                                    } else {
                                        Modifier.shadow(8.dp, actionBtnShape, spotColor = Color(0x28000000))
                                    }
                                ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            border = if (isCrimsonActions) BorderStroke(2.dp, CrimsonDayInk) else null,
                            shape = actionBtnShape,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, softWrap = false)
                        }

                        Button(
                            onClick = {
                                viewModel.activateMixContextForPlayback()
                                onPlaySong(localSongs.shuffled(), 0)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .then(
                                    if (isCrimsonActions) {
                                        Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, enabled = true)
                                    } else {
                                        Modifier.shadow(2.dp, actionBtnShape, spotColor = Color(0x0F000000))
                                    }
                                ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            border = BorderStroke(
                                if (isCrimsonActions) 2.dp else 1.dp,
                                if (isCrimsonActions) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = actionBtnShape,
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Filled.Shuffle, contentDescription = null, tint = if (isCrimsonActions) CrimsonDayInk else MaterialTheme.colorScheme.secondary, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Shuffle", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                        }

                        if (localSongs.size >= 2) {
                            val mixActive = playlist?.mixItEnabled == true
                            OutlinedButton(
                                onClick = {
                                    if (!mixActive) viewModel.toggleMixItEnabled(true)
                                    isMixItMode = !isMixItMode
                                },
                                modifier = Modifier
                                    .height(46.dp)
                                    .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp),
                                shape = actionBtnShape,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isCrimsonActions) {
                                        if (isMixItMode || mixActive) CrimsonGold else Color.White
                                    } else Color.Transparent
                                ),
                                border = BorderStroke(
                                    if (isCrimsonActions) 2.dp else 1.dp,
                                    when {
                                        isCrimsonActions -> CrimsonDayInk
                                        isMixItMode || mixActive -> Color(0xFFFFC145)
                                        else -> MaterialTheme.colorScheme.outlineVariant
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = "Mix It",
                                    tint = when {
                                        isCrimsonActions && (isMixItMode || mixActive) -> CrimsonDayInk
                                        isMixItMode || mixActive -> Color(0xFFFFC145)
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    if (isMixItMode) "Done" else "Mix It",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = when {
                                        isCrimsonActions && (isMixItMode || mixActive) -> CrimsonDayInk
                                        isMixItMode || mixActive -> Color(0xFFFFC145)
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                        }
                    }

                    if (playlist?.mixItEnabled == true && localSongs.size >= 2) {
                        com.example.myplayer.ui.mixit.MixItActiveBanner(
                            customCount = transitions.size,
                            isEditingTransitions = isMixItMode,
                            onToggleEditMode = { isMixItMode = !isMixItMode },
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    val downloadedCount = remember(localSongs) { localSongs.count { it is PlayableSong.Downloaded } }
                    val remainingCount = remember(localSongs) { localSongs.count { it is PlayableSong.Online } }
                    val batch = playlistBatchProgress
                    val offlineShape = themeShape(22.dp)
                    OutlinedButton(
                        onClick = { viewModel.toggleDownloadRemainingSongs() },
                        enabled = remainingCount > 0 || batch != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .height(42.dp)
                            .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp),
                        shape = offlineShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isCrimsonActions) Color.White else Color.Transparent,
                            disabledContainerColor = if (isCrimsonActions) CrimsonDaySurfaceLow else Color.Transparent
                        ),
                        border = BorderStroke(
                            if (isCrimsonActions) 2.dp else 1.dp,
                            when {
                                isCrimsonActions -> CrimsonDayInk
                                batch != null || remainingCount > 0 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                    ) {
                        if (batch != null) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Downloading ${batch.first}/${batch.second} • Tap to Cancel", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        } else if (remainingCount == 0) {
                            Icon(Icons.Filled.DownloadDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("All Offline ($downloadedCount/${localSongs.size} Downloaded)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        } else {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            val label = if (downloadedCount == 0) "Download All ($remainingCount)" else "Download Remaining ($remainingCount)"
                            Text("$label • $downloadedCount/${localSongs.size} Ready", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.padding(bottom = 4.dp, start = 4.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${localSongs.size} song${if (localSongs.size != 1) "s" else ""}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "· Hold & drag to reorder",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                }

                itemsIndexed(localSongs, key = { _, s -> s.id }) { index, song ->
                    val isDragged = draggedSongId == song.id
                    val elevation by animateDpAsState(if (isDragged) 16.dp else 0.dp, label = "drag_elev")

                    PlaylistSongRow(
                        song = song,
                        index = index,
                        totalCount = localSongs.size,
                        isDragging = isDragged,
                        elevation = elevation,
                        dragOffsetY = if (isDragged) dragOffsetY else 0f,
                        onPlayClick = {
                            viewModel.activateMixContextForPlayback()
                            onPlaySong(localSongs, index)
                        },
                        onRemove = { viewModel.removeSong(song.id) },
                        onRemoveDownload = { songToRemoveDownload = song },
                        onDownload = if (song is PlayableSong.Online) { { viewModel.downloadSong(song) } } else null,
                        onExportFile = { fmt -> viewModel.exportSongAsFile(song, fmt) },
                        onDragStart = { draggedSongId = song.id; dragOffsetY = 0f },
                        onDrag = { deltaY ->
                            dragOffsetY += deltaY
                            val currentIndex = localSongs.indexOfFirst { it.id == song.id }
                            if (currentIndex == -1) return@PlaylistSongRow

                            val itemStridePx = listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key == song.id }
                                ?.let { (it.size.toFloat() + itemSpacingPx).coerceAtLeast(defaultItemStridePx * 0.5f) }
                                ?: defaultItemStridePx

                            if (dragOffsetY > itemStridePx * 0.6f && currentIndex < localSongs.size - 1) {
                                val currentList = localSongs.toMutableList()
                                val itemToMove = currentList.removeAt(currentIndex)
                                currentList.add(currentIndex + 1, itemToMove)
                                localSongs = currentList
                                dragOffsetY -= itemStridePx
                            } else if (dragOffsetY < -itemStridePx * 0.6f && currentIndex > 0) {
                                val currentList = localSongs.toMutableList()
                                val itemToMove = currentList.removeAt(currentIndex)
                                currentList.add(currentIndex - 1, itemToMove)
                                localSongs = currentList
                                dragOffsetY += itemStridePx
                            } else {
                                if (currentIndex == 0 && dragOffsetY < 0f) dragOffsetY = dragOffsetY.coerceAtLeast(-itemStridePx * 0.35f)
                                if (currentIndex == localSongs.size - 1 && dragOffsetY > 0f) dragOffsetY = dragOffsetY.coerceAtMost(itemStridePx * 0.35f)
                            }
                        },
                        onDragEnd = { 
                            draggedSongId = null 
                            dragOffsetY = 0f 
                            isSavingOrder = true
                            viewModel.saveReorder(localSongs.map { it.id }) {
                                isSavingOrder = false
                            }
                        }
                    )
                    if (isMixItMode && index < localSongs.lastIndex) {
                        val nextSong = localSongs[index + 1]
                        com.example.myplayer.ui.mixit.MixItTransitionConnectorRow(
                            transition = transitions[song.id to nextSong.id],
                            outBpm = trackBpms[song.id],
                            inBpm = trackBpms[nextSong.id],
                            onEditClick = { editingPair = song to nextSong },
                        )
                    }
                }

                item { Spacer(Modifier.height(120.dp)) }
            }
        }
    }
}

// ── Playlist Song Row ─────────────────────────────────────────────────────────

@Composable
fun PlaylistSongRow(
    song: PlayableSong,
    index: Int,
    totalCount: Int,
    isDragging: Boolean = false,
    elevation: androidx.compose.ui.unit.Dp = 0.dp,
    dragOffsetY: Float = 0f,
    onPlayClick: () -> Unit,
    onRemove: () -> Unit,
    onRemoveDownload: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onExportFile: ((String) -> Unit)? = null,
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }

    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val isCrimsonRow = ThemeState.isCrimsonTheme
    val rowShape = themeShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .slidePopIn(index)
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                translationY = if (isDragging) dragOffsetY else 0f
                scaleX = if (isDragging) 1.03f else 1f
                scaleY = if (isDragging) 1.03f else 1f
                shadowElevation = if (isCrimsonRow) 0f else elevation.toPx()
                shape = rowShape
                clip = !isCrimsonRow
            }
            .claySurface(borderRadius = 20.dp, backgroundColor = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface)
            .bouncyPopClick(onClick = onPlayClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Drag handle (long-press to drag)
        Box(
            modifier = Modifier
                .size(36.dp)
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { currentOnDragStart() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            currentOnDrag(dragAmount.y)
                        },
                        onDragEnd = { currentOnDragEnd() },
                        onDragCancel = { currentOnDragEnd() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.DragHandle,
                contentDescription = "Drag to reorder",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.width(8.dp))

        // Number badge
        Box(
            modifier = Modifier
                .size(32.dp)
                .clayConcave(borderRadius = 16.dp, backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "${index + 1}",
                color = ClayPrimary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium
            )
        }

        Spacer(Modifier.width(12.dp))

        // Song Art
        Box(
            modifier = Modifier
                .size(46.dp)
                .clayConcave(borderRadius = 12.dp)
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            val artUri = when (song) {
                is PlayableSong.Local -> song.entity.albumArt
                is PlayableSong.Downloaded -> song.entity.thumbnailUrl
                is PlayableSong.Online -> song.thumbnailUrl
            }
            val artworkRequest = remember(song.title, song.artist, artUri) {
                com.example.myplayer.data.artwork.model.ArtworkModel(
                    title = song.title,
                    artist = song.artist,
                    localUri = artUri
                )
            }
            AsyncImage(
                model = artworkRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().clip(themeShape(10.dp)),
                contentScale = ContentScale.Crop
            )
        }

        Spacer(Modifier.width(12.dp))

        // Text
        Column(modifier = Modifier.weight(1f)) {
            Text(
                song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                song.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Remove button
        Box {
            ClayIconButton(onClick = { showMenu = true }, size = 36.dp) {
                Icon(Icons.Filled.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
            ) {
                DropdownMenuItem(
                    text = { Text("Remove", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { showMenu = false; onRemove() }
                )
                if (song is PlayableSong.Downloaded && onRemoveDownload != null) {
                    DropdownMenuItem(
                        text = { Text("Remove Download", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { showMenu = false; onRemoveDownload() }
                    )
                }
                if (song is PlayableSong.Online && onDownload != null) {
                    DropdownMenuItem(
                        text = { Text("Download Offline (In-App)", color = ClayPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Download, null, tint = ClayPrimary) },
                        onClick = { showMenu = false; onDownload() }
                    )
                }
                if (onExportFile != null) {
                    DropdownMenuItem(
                        text = { Text("Download MP3 File (Save to Phone)", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.AudioFile, null, tint = ClayPrimary) },
                        onClick = { showMenu = false; onExportFile("mp3") }
                    )
                    DropdownMenuItem(
                        text = { Text("Download M4A File (Save to Phone)", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.SaveAlt, null, tint = ClayPrimary) },
                        onClick = { showMenu = false; onExportFile("m4a") }
                    )
                }
            }
        }
    }
}

// ── Add Songs Bottom Sheet ────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongsSheet(
    onDismiss: () -> Unit,
    onAddSongs: (List<PlayableSong>) -> Unit,
    viewModel: PlaylistDetailViewModel
) {
    val library by viewModel.libraryForPicker.collectAsStateWithLifecycle()
    val playlistSongs by viewModel.songs.collectAsStateWithLifecycle()
    val playlistSongIds = remember(playlistSongs) { playlistSongs.map { it.id }.toSet() }

    var searchQuery by remember { mutableStateOf("") }
    // Multi-select: set of selected song IDs
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val filtered = remember(library, searchQuery) {
        val q = searchQuery.trim().lowercase()
        library.filter { song ->
            q.isEmpty() ||
            song.title.lowercase().contains(q) ||
            song.artist.lowercase().contains(q)
        }
    }

    // Map id -> song for fast lookup when confirming
    val songById = remember(library) { library.associateBy { it.id } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxHeight(0.88f)) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Add Songs",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (selectedIds.isNotEmpty()) {
                        Text(
                            "${selectedIds.size} selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClayPrimary
                        )
                    }
                }
                ClayIconButton(onClick = onDismiss, size = 36.dp) {
                    Icon(Icons.Filled.Close, "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }

            // Search
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search songs...") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, null)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                singleLine = true,
                shape = themeShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ClayPrimary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    cursorColor = ClayPrimary
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.End
            ) {
                if (filtered.isNotEmpty()) {
                    val availableToAdd = filtered.filter { it.id !in playlistSongIds }
                    if (availableToAdd.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                val isAllSelected = selectedIds.size == availableToAdd.size
                                selectedIds = if (isAllSelected) {
                                    emptySet()
                                } else {
                                    availableToAdd.map { it.id }.toSet()
                                }
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = ClayPrimary)
                        ) {
                            val isAllSelected = selectedIds.size == availableToAdd.size
                            Text(if (isAllSelected) "Deselect All" else "Select All")
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (library.isEmpty()) "No songs in your library yet.\nDownload songs or search online to add songs."
                        else "No songs match \"$searchQuery\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(32.dp)
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        bottom = if (selectedIds.isNotEmpty()) 100.dp else 24.dp,
                        top = 8.dp, start = 24.dp, end = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(filtered, key = { index, s -> "${s.id}_$index" }) { _, song ->
                        val alreadyAdded = song.id in playlistSongIds
                        val isSelected = song.id in selectedIds

                        val rowBg = when {
                            alreadyAdded -> MaterialTheme.colorScheme.surfaceContainerLow
                            isSelected   -> ClayPrimary.copy(alpha = 0.10f)
                            else         -> MaterialTheme.colorScheme.surface
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .claySurface(borderRadius = 16.dp, backgroundColor = rowBg)
                                .clickable(enabled = !alreadyAdded) {
                                    if (!alreadyAdded) {
                                        selectedIds = if (isSelected) {
                                            selectedIds - song.id
                                        } else {
                                            selectedIds + song.id
                                        }
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Checkbox / check state
                            Box(
                                modifier = Modifier.size(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    alreadyAdded -> Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Already in playlist",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    isSelected -> Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = ClayPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    else -> Icon(
                                        Icons.Filled.RadioButtonUnchecked,
                                        contentDescription = "Not selected",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clayConcave(borderRadius = 10.dp)
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val artUri = when (song) {
                                    is PlayableSong.Local -> song.entity.albumArt
                                    is PlayableSong.Downloaded -> song.entity.thumbnailUrl
                                    is PlayableSong.Online -> song.thumbnailUrl
                                }
                                if (!artUri.isNullOrBlank()) {
                                    AsyncImage(model = artUri, contentDescription = null, modifier = Modifier.fillMaxSize().clip(themeShape(8.dp)), contentScale = ContentScale.Crop)
                                } else {
                                    Icon(Icons.Filled.MusicNote, null, tint = TextMuted)
                                }
                            }

                            Spacer(Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Medium,
                                    color = if (alreadyAdded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        song.artist,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (song is PlayableSong.Downloaded) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 8.dp)
                                                .claySurface(borderRadius = 4.dp, backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                "OFFLINE",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = ClayPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── Sticky "Add X Songs" action bar ──────────────────────────
                if (selectedIds.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .claySurface(borderRadius = 24.dp, backgroundColor = ClayPrimary)
                                .clickable {
                                    val toAdd = selectedIds.mapNotNull { id -> songById[id] }
                                    onAddSongs(toAdd)
                                }
                                .padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.LibraryAdd, null, tint = OnClayPrimary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Add ${selectedIds.size} Song${if (selectedIds.size != 1) "s" else ""}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = OnClayPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}



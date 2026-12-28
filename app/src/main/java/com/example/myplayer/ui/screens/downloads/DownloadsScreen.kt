package com.example.myplayer.ui.screens.downloads
import com.example.myplayer.ui.theme.themeShape
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.brutalistShadow

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.myplayer.data.local.entity.DownloadedSongEntity
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import com.example.myplayer.R
import com.example.myplayer.ui.components.ClayIconButton
import com.example.myplayer.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onNavigateToNowPlaying: () -> Unit,
    bottomPadding: Dp = 100.dp,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val downloads by viewModel.filteredDownloads.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    var songToDelete by remember { mutableStateOf<DownloadedSongEntity?>(null) }
    val exportMessage by viewModel.exportMessage.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(exportMessage) {
        exportMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            viewModel.clearExportMessage()
        }
    }

    // Delete confirmation dialog
    songToDelete?.let { song ->
        AlertDialog(
            onDismissRequest = { songToDelete = null },
            title = { Text("Remove Download?") },
            text = { Text("This will remove the downloaded audio and any associated offline resources from your device. The song will remain available for online streaming.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSong(song)
                        songToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFBA1A1A))
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { songToDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) { Text("Cancel") }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val isCrimson = ThemeState.isCrimsonTheme
    val isDark = ThemeState.effectiveDarkMode
    val shortcutState = com.example.myplayer.ui.screens.main.LocalDesktopShortcutState.current
    DisposableEffect(shortcutState) {
        onDispose { shortcutState?.isTextFieldFocused = false }
    }

    if (!isCrimson) {
        // ── BitChord DownloadsPage (Original UI) ────────────────────────────
        val allDownloads by viewModel.downloads.collectAsStateWithLifecycle()
        val collageUrls = remember(allDownloads) {
            allDownloads.mapNotNull { it.thumbnailUrl.takeIf { u -> u.isNotBlank() } }.distinct().take(4)
        }
        val totalDurationSec = remember(allDownloads) {
            allDownloads.sumOf { (it.durationMs / 1000L).coerceAtLeast(0L) }
        }
        val totalDurationLabel = remember(totalDurationSec) {
            when {
                totalDurationSec <= 0L -> null
                totalDurationSec < 60L -> "${totalDurationSec} sec"
                totalDurationSec < 3600L -> "${(totalDurationSec + 30L) / 60L} min"
                else -> {
                    val hrs = totalDurationSec / 3600L
                    val mins = (totalDurationSec % 3600L) / 60L
                    if (mins > 0L) "$hrs hr $mins min" else "$hrs hr"
                }
            }
        }
        var heroGlow by remember(collageUrls.firstOrNull()) {
            mutableStateOf(
                cachedBitChordArtworkColor(collageUrls.firstOrNull())?.accent
                    ?: if (isDark) BitChordKeyColorDark else BitChordKeyColorLight
            )
        }
        LaunchedEffect(collageUrls.firstOrNull()) {
            val first = collageUrls.firstOrNull()
            if (!first.isNullOrBlank()) {
                loadBitChordArtworkColor(first)?.accent?.let { heroGlow = it }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = 28.dp,
                bottom = bottomPadding + 96.dp
            )
        ) {
            // Large BitChord "Downloads" Header
            item(key = "downloads_page_title") {
                Text(
                    text = "Downloads",
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(bottom = 18.dp)
                )
            }

            // BitChord DetailHeader Summary
            item(key = "downloads_hero_header") {
                val heroShape = RoundedCornerShape(10.dp)
                val coverSize = 168.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 26.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    // 2×2 Collage / Single Cover / Frosted Tile with ambient radiosity glow
                    Box(
                        modifier = Modifier.size(coverSize),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(coverSize * 1.18f)
                                .graphicsLayer { translationY = 8.dp.toPx() }
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            heroGlow.copy(alpha = if (isDark) 0.30f else 0.20f),
                                            heroGlow.copy(alpha = if (isDark) 0.10f else 0.06f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .size(coverSize)
                                .shadow(
                                    elevation = 14.dp,
                                    shape = heroShape,
                                    clip = false,
                                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.42f else 0.14f),
                                    spotColor = heroGlow.copy(alpha = if (isDark) 0.28f else 0.14f)
                                )
                                .clip(heroShape)
                                .background(if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f))
                                .border(
                                    BorderStroke(
                                        0.5.dp,
                                        if (isDark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.10f)
                                    ),
                                    heroShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                collageUrls.size >= 4 -> {
                                    Column(Modifier.fillMaxSize()) {
                                        Row(Modifier.weight(1f).fillMaxWidth()) {
                                            AsyncImage(
                                                model = collageUrls[0],
                                                contentDescription = null,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                contentScale = ContentScale.Crop
                                            )
                                            AsyncImage(
                                                model = collageUrls[1],
                                                contentDescription = null,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                        Row(Modifier.weight(1f).fillMaxWidth()) {
                                            AsyncImage(
                                                model = collageUrls[2],
                                                contentDescription = null,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                contentScale = ContentScale.Crop
                                            )
                                            AsyncImage(
                                                model = collageUrls[3],
                                                contentDescription = null,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                }
                                collageUrls.isNotEmpty() -> {
                                    AsyncImage(
                                        model = collageUrls.first(),
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape)
                                            .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                                            .border(0.5.dp, if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.10f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Headings + Action bar
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = coverSize),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Text(
                                text = "Offline Library",
                                fontSize = 26.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = buildString {
                                    append("${allDownloads.size} ${if (allDownloads.size == 1) "song" else "songs"} · offline library")
                                    totalDurationLabel?.let { append(" · $it") }
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Circular Shuffle button (36.dp)
                            val canPlay = downloads.isNotEmpty()
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                                    .border(
                                        0.75.dp,
                                        if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f),
                                        CircleShape
                                    )
                                    .graphicsLayer { alpha = if (canPlay) 1f else 0.4f }
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable(enabled = canPlay) {
                                        viewModel.playSong(downloads.shuffled(), 0)
                                        onNavigateToNowPlaying()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Shuffle,
                                    contentDescription = "Shuffle downloads",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            // Pill Play button (white w/ black text Dark, black w/ white text Light)
                            val pillBg = if (isDark) Color.White else Color.Black
                            val pillFg = if (isDark) Color.Black else Color.White
                            Button(
                                onClick = {
                                    viewModel.playSong(downloads, 0)
                                    onNavigateToNowPlaying()
                                },
                                enabled = canPlay,
                                modifier = Modifier
                                    .widthIn(min = 146.dp)
                                    .height(36.dp),
                                shape = RoundedCornerShape(1000.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = pillBg,
                                    contentColor = pillFg,
                                    disabledContainerColor = pillBg.copy(alpha = 0.4f),
                                    disabledContentColor = pillFg.copy(alpha = 0.7f)
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, softWrap = false)
                            }

                            Spacer(Modifier.weight(1f))

                            // Compact Search Pill
                            Row(
                                modifier = Modifier
                                    .widthIn(min = 180.dp, max = 260.dp)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(1000.dp))
                                    .background(if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f))
                                    .border(
                                        0.5.dp,
                                        if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f),
                                        RoundedCornerShape(1000.dp)
                                    )
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (query.isEmpty()) {
                                        Text(
                                            "Search downloads",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                            maxLines = 1
                                        )
                                    }
                                    BasicTextField(
                                        value = query,
                                        onValueChange = viewModel::onSearchQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = MaterialTheme.colorScheme.onBackground,
                                            fontSize = 13.sp
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { shortcutState?.isTextFieldFocused = it.isFocused }
                                    )
                                }
                                if (query.isNotEmpty()) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Clear search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { viewModel.onSearchQueryChange("") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (downloads.isEmpty()) {
                item(key = "downloads_empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f))
                                    .border(
                                        0.5.dp,
                                        if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.DownloadForOffline,
                                    contentDescription = null,
                                    modifier = Modifier.size(34.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            Text(
                                if (query.isBlank()) "No downloads yet" else "No results for \"$query\"",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (query.isBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Search online and tap download to save songs for offline playback",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                // 4-Column Track Header
                item(key = "downloads_table_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Song",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(36f)
                        )
                        Text(
                            "Artist",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(22f).padding(end = 10.dp)
                        )
                        Text(
                            "Album",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(24f).padding(end = 10.dp)
                        )
                        Box(
                            modifier = Modifier.weight(18f).padding(end = 10.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                "Time",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                itemsIndexed(downloads, key = { _, song -> song.id }) { index, song ->
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(),
                        thickness = 0.5.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.12f)
                    )
                    DownloadedSongItem(
                        song = song,
                        onPlayClick = {
                            viewModel.playSong(downloads, index)
                            onNavigateToNowPlaying()
                        },
                        onDeleteClick = { songToDelete = song },
                        onExportFileClick = { fmt -> viewModel.exportSongAsFile(song, fmt) }
                    )
                }
            }
        }
        return
    }

    // ── Preserved Crimson Neo-Brutalist DownloadsScreen ─────────────────────
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CloudBlueBackground)
            .statusBarsPadding()
    ) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.inside_logo),
                        contentDescription = null,
                        modifier = Modifier.size(38.dp)
                    )
                    Column {
                        Text(
                            text = "Downloads",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFECEFF4)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Search bar
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { shortcutState?.isTextFieldFocused = it.isFocused },
                placeholder = { Text("Search downloads…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(Icons.Filled.Clear, null)
                        }
                    }
                },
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
        }

        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .clayConcave(borderRadius = 60.dp, backgroundColor = MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.DownloadForOffline,
                            contentDescription = null,
                            modifier = Modifier.size(60.dp),
                            tint = TextMuted
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        if (query.isBlank()) "No downloads yet" else "No results for \"$query\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (query.isBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Search online and tap download to save",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(downloads, key = { _, song -> song.id }) { index, song ->
                    DownloadedSongItem(
                        song = song,
                        onPlayClick = {
                            viewModel.playSong(downloads, index)
                            onNavigateToNowPlaying()
                        },
                        onDeleteClick = { songToDelete = song },
                        onExportFileClick = { fmt -> viewModel.exportSongAsFile(song, fmt) }
                    )
                }
                item { Spacer(Modifier.height(bottomPadding + 20.dp)) }
            }
        }
    }
}

@Composable
fun DownloadedSongItem(
    song: DownloadedSongEntity,
    onPlayClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onExportFileClick: (String) -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    val isCrimson = ThemeState.isCrimsonTheme
    val isDark = ThemeState.effectiveDarkMode
    val context = androidx.compose.ui.platform.LocalContext.current
    val artworkRequest = remember(song.id, song.title, song.artist, song.thumbnailUrl, song.localPath) {
        val artDirFile = java.io.File(java.io.File(context.filesDir, "artwork"), "${song.id}.jpg")
        val audioFile = java.io.File(song.localPath)
        val companionFile = audioFile.parentFile?.let { java.io.File(it, "${audioFile.nameWithoutExtension}.jpg") }
        val effectiveUri = when {
            artDirFile.exists() && artDirFile.length() > 512L ->
                android.net.Uri.fromFile(artDirFile).toString()
            companionFile != null && companionFile.exists() && companionFile.length() > 512L ->
                android.net.Uri.fromFile(companionFile).toString()
            song.thumbnailUrl.startsWith("file://") || song.thumbnailUrl.startsWith("content://") ->
                song.thumbnailUrl
            song.thumbnailUrl.startsWith("/") || song.thumbnailUrl.matches(Regex("^[a-zA-Z]:\\\\.*")) ->
                android.net.Uri.fromFile(java.io.File(song.thumbnailUrl)).toString()
            audioFile.exists() ->
                android.net.Uri.fromFile(audioFile).toString()
            else ->
                song.thumbnailUrl
        }
        com.example.myplayer.data.artwork.model.ArtworkModel(
            title = song.title,
            artist = song.artist,
            album = song.album,
            localUri = effectiveUri
        )
    }

    if (!isCrimson) {
        // ── BitChord 54.dp Hairline-Divided Downloads Row ───────────────────
        val rowInteraction = remember { MutableInteractionSource() }
        val isHovered by rowInteraction.collectIsHoveredAsState()
        val hoverBg by animateColorAsState(
            targetValue = if (isHovered) {
                if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)
            } else Color.Transparent,
            animationSpec = tween(120),
            label = "downloadRowHover"
        )
        val durationSec = (song.durationMs / 1000L).coerceAtLeast(0L)
        val durationText = if (durationSec > 0L) "%d:%02d".format(durationSec / 60L, durationSec % 60L) else "—"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(hoverBg)
                .hoverable(rowInteraction)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onPlayClick)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Song (40.dp art + title)
            Row(
                modifier = Modifier.weight(36f).padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f))
                        .border(
                            BorderStroke(
                                0.5.dp,
                                if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.10f)
                            ),
                            RoundedCornerShape(5.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = artworkRequest,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(5.dp)),
                        contentScale = ContentScale.Crop
                    )
                    if (isHovered) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.42f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = "Play",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    song.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
            }

            // Artist
            Text(
                song.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(22f).padding(end = 10.dp)
            )

            // Album
            Text(
                song.album.ifBlank { "Offline" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(24f).padding(end = 10.dp)
            )

            // Time + Offline Pin + Hover ⋯ Menu
            Box(
                modifier = Modifier.weight(18f).padding(end = 6.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.OfflinePin,
                        contentDescription = "Offline",
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                    )
                    if (!isHovered && !showMenu) {
                        Text(
                            durationText,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { showMenu = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.MoreHoriz,
                                contentDescription = "Options",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Play", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.PlayArrow, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { showMenu = false; onPlayClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Download MP3 File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.AudioFile, null, tint = ClayPrimary) },
                        onClick = { showMenu = false; onExportFileClick("mp3") }
                    )
                    DropdownMenuItem(
                        text = { Text("Download M4A File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                        leadingIcon = { Icon(Icons.Filled.SaveAlt, null, tint = ClayPrimary) },
                        onClick = { showMenu = false; onExportFileClick("m4a") }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = Color(0xFFBA1A1A)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Color(0xFFBA1A1A)) },
                        onClick = { showMenu = false; onDeleteClick() }
                    )
                }
            }
        }
        return
    }

    // ── Preserved Crimson Neo-Brutalist Downloads Row ───────────────────────
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .claySurface(borderRadius = 20.dp, backgroundColor = MaterialTheme.colorScheme.surface)
            .clickable(onClick = onPlayClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Art
        Box(
            modifier = Modifier
                .size(52.dp)
                .clayConcave(borderRadius = 12.dp)
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = artworkRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().clip(themeShape(10.dp)),
                contentScale = ContentScale.Crop
            )
        }
        
        Spacer(Modifier.width(16.dp))

        // Text
        Column(modifier = Modifier.weight(1f)) {
            Text(
                song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
                // Offline badge
                Box(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .claySurface(borderRadius = 4.dp, backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.OfflinePin,
                            contentDescription = null,
                            modifier = Modifier.size(10.dp),
                            tint = ClayPrimary
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            "OFFLINE",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = ClayPrimary
                        )
                    }
                }
            }
        }

        // Options
        Box {
            ClayIconButton(onClick = { showMenu = true }, size = 36.dp) {
                Icon(Icons.Filled.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
            ) {
                DropdownMenuItem(
                    text = { Text("Play", color = MaterialTheme.colorScheme.onSurface) },
                    leadingIcon = { Icon(Icons.Filled.PlayArrow, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = { showMenu = false; onPlayClick() }
                )
                DropdownMenuItem(
                    text = { Text("Download MP3 File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                    leadingIcon = { Icon(Icons.Filled.AudioFile, null, tint = ClayPrimary) },
                    onClick = { showMenu = false; onExportFileClick("mp3") }
                )
                DropdownMenuItem(
                    text = { Text("Download M4A File (Save to PC)", color = MaterialTheme.colorScheme.onSurface) },
                    leadingIcon = { Icon(Icons.Filled.SaveAlt, null, tint = ClayPrimary) },
                    onClick = { showMenu = false; onExportFileClick("m4a") }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = Color(0xFFBA1A1A)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Color(0xFFBA1A1A)) },
                    onClick = { showMenu = false; onDeleteClick() }
                )
            }
        }
    }
}



package com.example.myplayer.ui.screens.home

import java.util.Calendar
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myplayer.R
import com.example.myplayer.data.local.entity.SongEntity
import com.example.myplayer.data.recommendation.model.RecommendationSong
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.myplayer.DeveloperPlaylistHomeSection
import com.example.myplayer.ui.myplayer.DeveloperPlaylistModalSheet
import com.example.myplayer.ui.myplayer.MyPlayerDeveloperPlaylistManager
import com.example.myplayer.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    bottomPadding: Dp = 100.dp,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val recentSongs by viewModel.recentSongs.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val favoriteSongs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()
    val currentSong by viewModel.currentSong.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
    val hotlistSongs by viewModel.hotlistSongs.collectAsStateWithLifecycle()
    val isLoadingRecommendations by viewModel.isLoadingRecommendations.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val popularPool = remember(mostPlayed, recentSongs, allSongs) {
        (mostPlayed.ifEmpty { recentSongs.ifEmpty { allSongs } }).take(8)
    }

    val showTasteOnboarding by viewModel.showTasteOnboarding.collectAsStateWithLifecycle()
    val selectedLanguages by viewModel.selectedLanguages.collectAsStateWithLifecycle()
    val selectedGenres by viewModel.selectedGenres.collectAsStateWithLifecycle()
    val selectedArtists by viewModel.selectedArtists.collectAsStateWithLifecycle()

    var showEditNameDialog by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var showSpeedDialAll by remember { mutableStateOf(false) }
    var showRecentsSheet by remember { mutableStateOf(false) }

    if (showTasteOnboarding) {
        TasteOnboardingDialog(
            initialLanguages = selectedLanguages,
            initialGenres = selectedGenres,
            initialArtists = selectedArtists,
            onDismiss = { viewModel.dismissTasteSelector() },
            onSave = { langs, genres, artists ->
                viewModel.saveUserTastePreferences(langs, genres, artists)
            }
        )
    }

    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    BackHandler(enabled = selectedCategory != "All") {
        viewModel.selectCategory("All")
    }
    val displayedDownloadedSongs by viewModel.displayedDownloadedSongs.collectAsStateWithLifecycle()
    val categories = remember {
        listOf(
            "All",
            "Energize",
            "Relax",
            "Workout",
            "Focus",
            "Party",
            "Romance",
            "Sad",
            "Sleep",
            "Deep Focus",
            "Acoustic Chill",
            "Late Night",
            "Discoveries",
            "Hip Hop",
            "Chill",
            "Pop"
        )
    }

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Late night"
        }
    }

    // Build unified OpenTune Speed Dial items from local favorites, mostPlayed, recents & AI recommendations
    val speedDialItems = remember(mostPlayed, favoriteSongs, recentSongs, recommendations) {
        val localCombined = (mostPlayed + favoriteSongs + recentSongs).distinctBy { it.id }
        val localDial = localCombined.mapIndexed { idx, song ->
            OpenTuneSpeedDialItem(
                id = "local_${song.id}",
                title = song.title,
                subtitle = song.artist,
                thumbnailUrl = song.albumArt,
                onPlay = {
                    viewModel.playSong(localCombined, idx)
                    onNavigateToNowPlaying()
                }
            )
        }
        val onlineDial = recommendations.mapIndexed { idx, reco ->
            OpenTuneSpeedDialItem(
                id = "reco_${reco.videoId}",
                title = reco.title,
                subtitle = reco.artist,
                thumbnailUrl = reco.thumbnailUrl,
                onPlay = {
                    viewModel.playRecommendedSongs(recommendations, idx)
                    onNavigateToNowPlaying()
                }
            )
        }
        (localDial + onlineDial).distinctBy { "${it.title.lowercase()}_${it.subtitle.lowercase()}" }.take(27)
    }

    if (showSpeedDialAll) {
        OpenTuneSpeedDialFullDialog(
            items = speedDialItems,
            onDismiss = { showSpeedDialAll = false }
        )
    }

    if (showRecentsSheet) {
        val recentsPool = remember(recentSongs, mostPlayed, allSongs) {
            (recentSongs + mostPlayed + allSongs).distinctBy { it.id }
        }
        OpenTuneRecentsBottomSheet(
            recentSongs = recentsPool,
            onPlaySongAt = { idx ->
                viewModel.playSong(recentsPool, idx)
                onNavigateToNowPlaying()
            },
            onDismiss = { showRecentsSheet = false }
        )
    }

    if (showEditNameDialog) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            icon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Set Display Name", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Enter your name to personalize your player experience:")
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Your Name", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isNotBlank()) {
                            viewModel.setUserName(nameInput.trim())
                        }
                        showEditNameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = themeShape(12.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEditNameDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    var showDevPlaylistSheet by remember { mutableStateOf(false) }
    val devPlaylist = MyPlayerDeveloperPlaylistManager.playlist
    val isDevPlaylistLoading = MyPlayerDeveloperPlaylistManager.isLoading

    LaunchedEffect(Unit) {
        MyPlayerDeveloperPlaylistManager.fetchIfNeeded(context)
    }

    if (showDevPlaylistSheet && devPlaylist != null) {
        DeveloperPlaylistModalSheet(
            playlist = devPlaylist,
            isLoading = isDevPlaylistLoading,
            onDismiss = { showDevPlaylistSheet = false },
            onRefresh = { MyPlayerDeveloperPlaylistManager.fetchIfNeeded(context, force = true) },
            onPlayTrack = { songs, idx ->
                viewModel.playDeveloperPlaylist(songs, idx)
                onNavigateToNowPlaying()
            }
        )
    }

    val jumpBackInSongs = remember(popularPool, recentSongs, allSongs) {
        (recentSongs.ifEmpty { popularPool.ifEmpty { allSongs } }).take(8)
    }

    PullToRefreshBox(
        isRefreshing = isLoadingRecommendations,
        onRefresh = {
            viewModel.refreshHomeFeed()
            MyPlayerDeveloperPlaylistManager.fetchIfNeeded(context, force = true)
        },
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding + 96.dp)
    ) {
        // ── BitChord Home Header (Original UI) OR Neo-Brutalist Poster Header (Crimson UI) ──
        item(key = "home_top_header") {
            val isCrimsonHeader = ThemeState.isCrimsonTheme
            val isDarkHeader = ThemeState.effectiveDarkMode
            if (isCrimsonHeader) {
                val headerBandBg = crimsonPosterBlock(0).bg
                val headerInk = contrastInkFor(headerBandBg)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp)
                        .background(headerBandBg)
                        .border(2.dp, CrimsonDayInk)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                nameInput = userName
                                showEditNameDialog = true
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.inside_logo),
                            contentDescription = null,
                            modifier = Modifier.size(42.dp)
                        )
                        Column {
                            Text(
                                text = greeting,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = headerInk.copy(alpha = 0.88f)
                            )
                            Text(
                                text = userName.ifBlank { "MyPlayer" },
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp
                                ),
                                color = headerInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(themeCircleOrSquare())
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(BorderStroke(2.dp, CrimsonDayInk), themeCircleOrSquare())
                                .clickable(enabled = !isLoadingRecommendations) {
                                    viewModel.refreshHomeFeed()
                                    MyPlayerDeveloperPlaylistManager.fetchIfNeeded(context, force = true)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoadingRecommendations) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh Home Feed",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(themeCircleOrSquare())
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(BorderStroke(2.dp, CrimsonDayInk), themeCircleOrSquare())
                                .clickable { ThemeState.toggleUiTheme() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = "Switch UI Theme",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                                .clip(themeCircleOrSquare())
                                .background(CrimsonGold)
                                .border(2.dp, CrimsonDayInk)
                                .clickable(onClick = onNavigateToSettings),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Settings",
                                tint = CrimsonDayInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                // BitChord-PC Normal UI Header: clears frameless drag strip (top = 28.dp)
                val pillBg = if (isDarkHeader) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f)
                val pillBorder = if (isDarkHeader) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Home",
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontSize = 34.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(1000.dp),
                            color = pillBg,
                            border = BorderStroke(0.5.dp, pillBorder),
                            modifier = Modifier
                                .padding(bottom = 5.dp)
                                .clickable {
                                    nameInput = userName
                                    showEditNameDialog = true
                                }
                        ) {
                            Text(
                                text = "$greeting, ${userName.ifBlank { "Listener" }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Compact right-aligned pill chips: Music Taste | Streak | Refresh | Theme | Settings
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(1000.dp),
                            color = pillBg,
                            border = BorderStroke(0.5.dp, pillBorder),
                            modifier = Modifier.clickable { viewModel.openTasteSelector() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = "Music Taste",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Music Taste",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (OpenTuneUiPrefs.showStreakPill) {
                            Surface(
                                shape = RoundedCornerShape(1000.dp),
                                color = pillBg,
                                border = BorderStroke(0.5.dp, pillBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalFireDepartment,
                                        contentDescription = "Daily Streak",
                                        tint = Color(0xFFF97316),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Streak",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(pillBg)
                                .border(0.5.dp, pillBorder, CircleShape)
                                .clickable(enabled = !isLoadingRecommendations) {
                                    viewModel.refreshHomeFeed()
                                    MyPlayerDeveloperPlaylistManager.fetchIfNeeded(context, force = true)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLoadingRecommendations) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh Home Feed",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(pillBg)
                                .border(0.5.dp, pillBorder, CircleShape)
                                .clickable { ThemeState.toggleUiTheme() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = "Switch UI Theme",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(pillBg)
                                .border(0.5.dp, pillBorder, CircleShape)
                                .clickable(onClick = onNavigateToSettings),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // ── OpenTune Streak Pill Row (Crimson UI only; Original UI shows it inline in header) ──
        if (OpenTuneUiPrefs.showStreakPill && ThemeState.isCrimsonTheme) {
            item(key = "home_streak_row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    item {
                        Surface(
                            modifier = Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp),
                            shape = themeShape(1000.dp),
                            color = CrimsonGold,
                            border = BorderStroke(2.dp, CrimsonDayInk)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = Color(0xFFF97316),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Daily Listening Streak Active",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Category & Mood Filter Pills ─────────────────────────────────────
        item(key = "home_category_pills") {
            val isCrimsonRow = ThemeState.isCrimsonTheme
            LazyRow(
                contentPadding = PaddingValues(horizontal = if (isCrimsonRow) 20.dp else 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            ) {
                if (isCrimsonRow) {
                    item {
                        AssistChip(
                            onClick = { viewModel.openTasteSelector() },
                            label = { Text("Music Taste", fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.AutoAwesome,
                                    contentDescription = "Customize Music Taste",
                                    tint = NeonLimePrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = BorderStroke(2.dp, CrimsonDayInk),
                            shape = themeShape(1000.dp)
                        )
                    }
                }

                items(categories) { category ->
                    val isSelected = category == selectedCategory
                    val isCrimsonPill = ThemeState.isCrimsonTheme
                    val pillBg by animateColorAsState(
                        targetValue = if (isCrimsonPill) {
                            if (isSelected) CrimsonHeroRed else CrimsonDaySurface
                        } else {
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.05f)
                            else Color.Black.copy(alpha = 0.04f)
                        },
                        label = "pillBg_$category"
                    )
                    val textTint by animateColorAsState(
                        targetValue = if (isCrimsonPill) {
                            contrastInkFor(pillBg)
                        } else {
                            if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        label = "textTint_$category"
                    )

                    Box(
                        modifier = Modifier
                            .then(if (isCrimsonPill) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp) else Modifier)
                            .clip(themeShape(1000.dp))
                            .background(pillBg)
                            .then(
                                if (isCrimsonPill) Modifier.border(BorderStroke(2.dp, CrimsonDayInk), themeShape(1000.dp))
                                else if (!isSelected) Modifier.border(
                                    BorderStroke(
                                        0.5.dp,
                                        if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.14f)
                                        else Color.Black.copy(alpha = 0.10f)
                                    ),
                                    themeShape(1000.dp)
                                ) else Modifier
                            )
                            .clickable { viewModel.selectCategory(category) }
                            .padding(horizontal = if (isCrimsonPill) 16.dp else 14.dp, vertical = if (isCrimsonPill) 8.dp else 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = category,
                            fontSize = if (isCrimsonPill) 14.sp else 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textTint
                        )
                    }
                }
            }
        }

        if (selectedCategory == "All") {
            // ── 1. OpenTune Speed Dial (3x3 Paged Square Grid) ───────────────
            if (OpenTuneUiPrefs.showSpeedDialOnHome && speedDialItems.isNotEmpty()) {
                item(key = "opentune_speed_dial") {
                    OpenTuneSpeedDialSection(
                        items = speedDialItems,
                        userName = userName,
                        onOpenAll = { showSpeedDialAll = true }
                    )
                }
            }

            // ── 2. OpenTune Daylist Hero Banner ──────────────────────────────
            if (OpenTuneUiPrefs.showDaylistOnHome && recommendations.isNotEmpty()) {
                item(key = "opentune_daylist_hero") {
                    OpenTuneDaylistHeroCard(
                        songs = recommendations,
                        onPlayMix = {
                            viewModel.playRecommendedSongs(recommendations, 0)
                            onNavigateToNowPlaying()
                        }
                    )
                }
            }

            // ── 2.5. Live Developer's Playlist (Vercel /api/developer-playlist) ──
            if (devPlaylist != null || isDevPlaylistLoading) {
                item(key = "developer_playlist_section") {
                    DeveloperPlaylistHomeSection(
                        playlist = devPlaylist,
                        isLoading = isDevPlaylistLoading,
                        onPlayTrack = { songs, idx ->
                            viewModel.playDeveloperPlaylist(songs, idx)
                            onNavigateToNowPlaying()
                        },
                        onOpenAll = { showDevPlaylistSheet = true },
                        onRefresh = { MyPlayerDeveloperPlaylistManager.fetchIfNeeded(context, force = true) }
                    )
                }
            }

            // ── 3. OpenTune Quick Picks (4-Row Horizontal Pager) ─────────────
            if (OpenTuneUiPrefs.showQuickPicksOnHome && recommendations.isNotEmpty()) {
                item(key = "opentune_quick_picks") {
                    OpenTuneQuickPicksSection(
                        songs = recommendations,
                        currentPlayingId = currentSong?.videoId ?: currentSong?.id,
                        onPlaySongAt = { index ->
                            viewModel.playRecommendedSongs(recommendations, index)
                            onNavigateToNowPlaying()
                        },
                        onOpenRecents = { showRecentsSheet = true },
                        onPlayAll = {
                            viewModel.playRecommendedSongs(recommendations, 0)
                            onNavigateToNowPlaying()
                        }
                    )
                }
            }

            // ── 4. OpenTune "Made For You Today" Mixes Shelf ─────────────────
            if (OpenTuneUiPrefs.showMixesOnHome && (recommendations.isNotEmpty() || hotlistSongs.isNotEmpty())) {
                item(key = "opentune_made_for_you_mixes") {
                    OpenTuneMadeForYouMixesShelf(
                        recommendations = recommendations,
                        hotlistSongs = hotlistSongs,
                        onPlayMix = { mixSongs ->
                            viewModel.playRecommendedSongs(mixSongs, 0)
                            onNavigateToNowPlaying()
                        }
                    )
                }
            }

            // ── 5. MyPlayer Preserved: Jump Back In (Horizontal Scroll) ──────
            if (jumpBackInSongs.isNotEmpty()) {
                item(key = "jump_back_in_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp,
                                end = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp,
                                top = if (ThemeState.isCrimsonTheme) 6.dp else 28.dp,
                                bottom = 8.dp
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Jump Back In",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = if (ThemeState.isCrimsonTheme) 19.sp else 18.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                item(key = "jump_back_in_row") {
                    val jumpBackInListState = rememberLazyListState()
                    BitChordShelfScrollRow(
                        listState = jumpBackInListState,
                        contentPadding = PaddingValues(horizontal = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp),
                        horizontalSpacing = if (ThemeState.isCrimsonTheme) 16.dp else 18.dp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        itemsIndexed(jumpBackInSongs, key = { index, song -> "${song.id}_$index" }) { index, song ->
                            JumpBackInCard(
                                song = song,
                                isPlaying = currentSong?.id == song.id,
                                modifier = Modifier.carouselSlidePop(jumpBackInListState, index),
                                onClick = {
                                    viewModel.playSong(jumpBackInSongs, index)
                                    onNavigateToNowPlaying()
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(if (ThemeState.isCrimsonTheme) 10.dp else 18.dp))
                }
            }

            // ── 6. MyPlayer Preserved: Recommended For You Track List ────────
            item(key = "recommended_for_you_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp,
                            end = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp,
                            top = if (ThemeState.isCrimsonTheme) 8.dp else 20.dp,
                            bottom = 8.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recommended For You",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = if (ThemeState.isCrimsonTheme) 19.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Button(
                        onClick = {
                            if (recommendations.isNotEmpty()) {
                                viewModel.playRecommendedSongs(recommendations, 0)
                                onNavigateToNowPlaying()
                            } else if (allSongs.isNotEmpty()) {
                                viewModel.playSong(allSongs, 0)
                                onNavigateToNowPlaying()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.surfaceVariant
                                else if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.08f)
                                else Color.Black.copy(alpha = 0.06f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = themeShape(1000.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Play all", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (recommendations.isNotEmpty()) {
                itemsIndexed(recommendations.take(12), key = { index, reco -> "${reco.videoId}_$index" }) { index, reco ->
                    val isPlaying = currentSong?.videoId == reco.videoId || currentSong?.id == reco.videoId
                    StitchTrackRow(
                        title = reco.title,
                        artist = reco.artist,
                        album = reco.album,
                        artUri = reco.thumbnailUrl,
                        durationMs = reco.durationMs,
                        isPlaying = isPlaying,
                        showTopDivider = index > 0,
                        modifier = Modifier.padding(horizontal = if (ThemeState.isCrimsonTheme) 12.dp else 22.dp).slidePopIn(index),
                        onClick = {
                            viewModel.playRecommendedSongs(recommendations, index)
                            onNavigateToNowPlaying()
                        }
                    )
                }
            } else if (allSongs.isNotEmpty()) {
                itemsIndexed(allSongs.take(12), key = { index, s -> "${s.id}_$index" }) { index, s ->
                    val isPlaying = currentSong?.id == s.id
                    StitchTrackRow(
                        title = s.title,
                        artist = s.artist,
                        album = s.album,
                        artUri = s.albumArt,
                        durationMs = s.duration,
                        isPlaying = isPlaying,
                        showTopDivider = index > 0,
                        modifier = Modifier.padding(horizontal = if (ThemeState.isCrimsonTheme) 12.dp else 22.dp).slidePopIn(index),
                        onClick = {
                            viewModel.playSong(allSongs, index)
                            onNavigateToNowPlaying()
                        }
                    )
                }
            }
        } else {
            // ── Category Specific Mode (Energize, Relax, Workout, Deep Focus, etc.) ─
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(themeCircleOrSquare())
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { viewModel.selectCategory("All") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to All",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = selectedCategory,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (recommendations.isNotEmpty()) {
                        Button(
                            onClick = {
                                viewModel.playRecommendedSongs(recommendations, 0)
                                onNavigateToNowPlaying()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = themeShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Play Mix",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }

            if (displayedDownloadedSongs.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Downloaded",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${displayedDownloadedSongs.size} songs",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                item {
                    val downloadedState = rememberLazyListState()
                    BitChordShelfScrollRow(
                        listState = downloadedState,
                        contentPadding = PaddingValues(horizontal = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp),
                        horizontalSpacing = 18.dp,
                        modifier = Modifier.padding(vertical = 10.dp)
                    ) {
                        itemsIndexed(displayedDownloadedSongs, key = { index, song -> "${song.id}_$index" }) { index, song ->
                            PopularSongCard(
                                song = song,
                                isPlaying = currentSong?.id == song.id,
                                modifier = Modifier.carouselSlidePop(downloadedState, index),
                                onClick = {
                                    viewModel.playSong(displayedDownloadedSongs, index)
                                    onNavigateToNowPlaying()
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                            .clip(themeShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, if (ThemeState.isCrimsonTheme) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant), themeShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "No downloaded $selectedCategory songs",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Stream from 30+ $selectedCategory recommendations below",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            if (recommendations.isEmpty() && isLoadingRecommendations) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Loading $selectedCategory tracks...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selectedCategory Recommendations",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (recommendations.isNotEmpty()) {
                        Text(
                            text = "${recommendations.size} tracks",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item {
                val catRecoState = rememberLazyListState()
                BitChordShelfScrollRow(
                    listState = catRecoState,
                    contentPadding = PaddingValues(horizontal = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp),
                    horizontalSpacing = 18.dp
                ) {
                    if (recommendations.isNotEmpty()) {
                        itemsIndexed(recommendations.take(10), key = { index, reco -> "${reco.videoId}_$index" }) { index, reco ->
                            RecommendedSongCard(
                                song = reco,
                                isPlaying = currentSong?.videoId == reco.videoId || currentSong?.id == reco.videoId,
                                modifier = Modifier.carouselSlidePop(catRecoState, index),
                                onClick = {
                                    viewModel.playRecommendedSongs(recommendations, index)
                                    onNavigateToNowPlaying()
                                }
                            )
                        }
                    } else {
                        items(4) {
                            RecommendationPlaceholderCard()
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (recommendations.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "All $selectedCategory Tracks (${recommendations.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                itemsIndexed(recommendations, key = { index, s -> "${s.videoId}_$index" }) { index, reco ->
                    DarkRecommendationListItem(
                        index = index,
                        song = reco,
                        isPlaying = currentSong?.videoId == reco.videoId || currentSong?.id == reco.videoId,
                        onClick = {
                            viewModel.playRecommendedSongs(recommendations, index)
                            onNavigateToNowPlaying()
                        }
                    )
                }
                item {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        // ── Empty State ───────────────────────────────────────────────────────
        if (allSongs.isEmpty() && recentSongs.isEmpty() && recommendations.isEmpty()) {
            item { DarkEmptyState() }
        }
    }
    }
}

@Composable
private fun RecommendationPlaceholderCard() {
    val isDark = ThemeState.effectiveDarkMode
    val cardBg = if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.surface
        else if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f)
    val cardBorder = if (ThemeState.isCrimsonTheme) CrimsonDayInk
        else if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    Box(
        modifier = Modifier
            .width(156.dp)
            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
            .clip(themeShape(12.dp))
            .background(cardBg)
            .border(BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 0.5.dp, cardBorder), themeShape(12.dp))
            .padding(10.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .size(136.dp)
                    .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                    .clip(themeShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .width(90.dp)
                    .height(14.dp)
                    .clip(themeShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            )
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .width(60.dp)
                    .height(10.dp)
                    .clip(themeShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            )
        }
    }
}

@Composable
private fun RecommendedSongCard(
    song: RecommendationSong,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val interaction = remember(song.videoId) { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val artRadius = if (isCrimson) 8.dp else 7.dp
    val cardWidth = if (isCrimson) 156.dp else 184.dp
    val artSize = if (isCrimson) 136.dp else 184.dp

    if (isCrimson) {
        Box(
            modifier = modifier
                .width(cardWidth)
                .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp)
                .clip(themeShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    BorderStroke(if (isPlaying) 1.dp else 0.5.dp, if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else CrimsonDayInk),
                    themeShape(12.dp)
                )
                .bouncyPopClick(onClick = onClick)
                .padding(10.dp)
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .size(artSize)
                        .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp)
                        .clip(themeShape(artRadius))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center
                ) {
                    AlbumArtImage(uri = song.thumbnailUrl, title = song.title, artist = song.artist, size = artSize, shape = themeShape(artRadius), iconSize = 44.dp)
                    if (isPlaying) {
                        Box(
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp).clip(themeCircleOrSquare()).background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) { AnimatedEqualizerBars(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(song.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Column(
            modifier = modifier
                .width(cardWidth)
                .hoverable(interaction)
                .bouncyPopClick(onClick = onClick)
        ) {
            Box(
                modifier = Modifier
                    .size(artSize)
                    .clip(RoundedCornerShape(artRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        BorderStroke(
                            if (isPlaying) 1.dp else 0.5.dp,
                            if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else bitChordArtStroke()
                        ),
                        RoundedCornerShape(artRadius)
                    ),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtImage(uri = song.thumbnailUrl, title = song.title, artist = song.artist, size = artSize, shape = RoundedCornerShape(artRadius), iconSize = 44.dp)
                BitChordCardHoverOverlay(cardHovered = isHovered, onPlayClick = onClick)
                if (isPlaying && !isHovered) {
                    Box(
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).size(28.dp).clip(CircleShape).background(Color(0xCC282828)),
                        contentAlignment = Alignment.Center
                    ) { AnimatedEqualizerBars(modifier = Modifier.size(14.dp), color = Color.White) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(song.title, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium), color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(1.dp))
            Text(song.artist, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DarkRecommendationListItem(
    index: Int = 0,
    song: RecommendationSong,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    val durSec = (song.durationMs / 1000).coerceAtLeast(0L)
    val durText = if (durSec > 0) " • %d:%02d".format(durSec / 60, durSec % 60) else ""
    val isCrimson = ThemeState.isCrimsonTheme
    val interaction = remember(song.videoId) { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = if (isCrimson) 20.dp else 22.dp)) {
        if (!isCrimson && index > 0) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isHovered || isPlaying) Color.Transparent else bitChordHairline()
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isCrimson) 56.dp else 54.dp)
                .slidePopIn(index)
                .padding(vertical = if (isCrimson) 3.dp else 0.dp)
                .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                .clip(themeShape(if (isCrimson) 16.dp else 6.dp))
                .background(
                    if (isCrimson) {
                        if (isPlaying) CrimsonGold else CrimsonDaySurface
                    } else {
                        when {
                            isPlaying -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            isHovered -> bitChordRowHover()
                            else -> Color.Transparent
                        }
                    }
                )
                .then(if (isCrimson) Modifier.border(1.5.dp, CrimsonDayInk, themeShape(16.dp)) else Modifier)
                .hoverable(interaction)
                .bouncyPopClick(onClick = onClick)
                .padding(horizontal = if (isCrimson) 14.dp else 8.dp, vertical = if (isCrimson) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.width(34.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (isPlaying) {
                    Icon(
                        Icons.Filled.Equalizer,
                        contentDescription = "Playing",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (!isCrimson && isHovered) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = "Play",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = "%02d".format(index + 1),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isCrimson) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isCrimson || isPlaying) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (isCrimson) 15.sp else 13.sp
                    ),
                    color = if (isPlaying && !isCrimson) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "${song.artist}$durText",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                Icons.Filled.MoreHoriz,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PopularSongCard(
    song: SongEntity,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val interaction = remember(song.id) { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val artRadius = if (isCrimson) 8.dp else 7.dp
    val cardWidth = if (isCrimson) 156.dp else 184.dp
    val artSize = if (isCrimson) 136.dp else 184.dp

    if (isCrimson) {
        Box(
            modifier = modifier
                .width(cardWidth)
                .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp)
                .clip(themeShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    BorderStroke(if (isPlaying) 1.dp else 0.5.dp, if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else CrimsonDayInk),
                    themeShape(12.dp)
                )
                .bouncyPopClick(onClick = onClick)
                .padding(10.dp)
        ) {
            Column {
                Box(
                    modifier = Modifier.size(artSize).brutalistShadow(offsetX = 4.dp, offsetY = 4.dp).clip(themeShape(artRadius)).background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center
                ) {
                    AlbumArtImage(uri = song.albumArt, title = song.title, artist = song.artist, size = artSize, shape = themeShape(artRadius), iconSize = 44.dp)
                    if (isPlaying) {
                        Box(
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp).clip(themeCircleOrSquare()).background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) { AnimatedEqualizerBars(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(song.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Column(
            modifier = modifier
                .width(cardWidth)
                .hoverable(interaction)
                .bouncyPopClick(onClick = onClick)
        ) {
            Box(
                modifier = Modifier
                    .size(artSize)
                    .clip(RoundedCornerShape(artRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        BorderStroke(
                            if (isPlaying) 1.dp else 0.5.dp,
                            if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else bitChordArtStroke()
                        ),
                        RoundedCornerShape(artRadius)
                    ),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtImage(uri = song.albumArt, title = song.title, artist = song.artist, size = artSize, shape = RoundedCornerShape(artRadius), iconSize = 44.dp)
                BitChordCardHoverOverlay(cardHovered = isHovered, onPlayClick = onClick)
                if (isPlaying && !isHovered) {
                    Box(
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).size(28.dp).clip(CircleShape).background(Color(0xCC282828)),
                        contentAlignment = Alignment.Center
                    ) { AnimatedEqualizerBars(modifier = Modifier.size(14.dp), color = Color.White) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(song.title, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium), color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(1.dp))
            Text(song.artist, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DarkEmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(60.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(themeCircleOrSquare())
                .background(MaterialTheme.colorScheme.surface)
                .border(BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, if (ThemeState.isCrimsonTheme) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant), themeCircleOrSquare()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("No music yet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            "Search online to stream or download songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun AnimatedEqualizerBars(
    modifier: Modifier = Modifier.size(18.dp),
    color: Color = MaterialTheme.colorScheme.primary
) {
    val transition = rememberInfiniteTransition(label = "eqBars")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.85f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(340), RepeatMode.Reverse), label = "b2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.4f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "b3"
    )

    Canvas(modifier = modifier) {
        val barWidth = size.width / 5f
        val maxH = size.height
        val heights = floatArrayOf(bar1, bar2, bar3)
        for (i in 0..2) {
            val h = (heights[i] * maxH).coerceAtLeast(barWidth)
            val x = i * (barWidth * 1.8f) + barWidth / 2f
            drawLine(
                color = color,
                start = Offset(x, maxH - (maxH - h) / 2f),
                end = Offset(x, (maxH - h) / 2f),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun JumpBackInCard(
    song: SongEntity,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val interaction = remember(song.id) { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val cardSize = if (isCrimson) 144.dp else 184.dp
    val artRadius = if (isCrimson) 10.dp else 7.dp

    Column(
        modifier = modifier
            .width(cardSize)
            .hoverable(interaction)
            .bouncyPopClick(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(cardSize)
                .then(
                    if (isCrimson) Modifier.brutalistShadow(offsetX = 5.dp, offsetY = 5.dp)
                    else Modifier
                )
                .clip(themeShape(artRadius))
                .background(
                    if (isCrimson) CrimsonDaySurface
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .border(
                    BorderStroke(
                        if (isCrimson) 2.dp else 0.5.dp,
                        if (isCrimson) CrimsonDayInk else bitChordArtStroke()
                    ),
                    themeShape(artRadius)
                ),
            contentAlignment = Alignment.Center
        ) {
            AlbumArtImage(
                uri = song.albumArt,
                title = song.title,
                artist = song.artist,
                size = cardSize,
                shape = themeShape(artRadius),
                iconSize = 52.dp
            )

            if (isCrimson) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(6.dp, CircleShape, spotColor = Color(0x33000000))
                        .clip(themeCircleOrSquare())
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(themeShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(themeCircleOrSquare())
                            .background(Color(0xFF34D399))
                    )
                    Text(
                        text = "Recent",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            } else {
                BitChordCardHoverOverlay(cardHovered = isHovered, onPlayClick = onClick)
                if (isPlaying && !isHovered) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC282828)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedEqualizerBars(modifier = Modifier.size(14.dp), color = Color.White)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = song.title,
            style = if (isCrimson) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                else MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
            color = if (isPlaying && !isCrimson) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = song.artist,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StitchTrackRow(
    title: String,
    artist: String,
    album: String?,
    artUri: String?,
    durationMs: Long,
    isPlaying: Boolean,
    showTopDivider: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val interaction = remember(title, artist) { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()

    Column(modifier = modifier.fillMaxWidth()) {
        if (!isCrimson && showTopDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isHovered || isPlaying) Color.Transparent else bitChordHairline()
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isCrimson) 60.dp else 54.dp)
                .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                .clip(themeShape(if (isCrimson) 10.dp else 6.dp))
                .background(
                    if (isCrimson) {
                        if (isPlaying) CrimsonGold else CrimsonDaySurface
                    } else {
                        when {
                            isPlaying -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            isHovered -> bitChordRowHover()
                            else -> Color.Transparent
                        }
                    }
                )
                .then(if (isCrimson) Modifier.border(2.dp, CrimsonDayInk) else Modifier)
                .hoverable(interaction)
                .bouncyPopClick(onClick = onClick)
                .padding(horizontal = if (isCrimson) 8.dp else 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val artSize = if (isCrimson) 48.dp else 40.dp
            val artRadius = if (isCrimson) 7.dp else 5.dp
            Box(
                modifier = Modifier
                    .size(artSize)
                    .clip(themeShape(artRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(BorderStroke(0.5.dp, bitChordArtStroke()), themeShape(artRadius)),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtImage(
                    uri = artUri,
                    title = title,
                    artist = artist,
                    size = artSize,
                    shape = themeShape(artRadius),
                    iconSize = 20.dp
                )

                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedEqualizerBars(modifier = Modifier.size(16.dp), color = Color.White)
                    }
                } else if (!isCrimson && isHovered) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = if (isCrimson) MaterialTheme.typography.titleMedium.copy(fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold)
                            else MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (isPlaying && !isCrimson) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isPlaying && isCrimson) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(themeCircleOrSquare())
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "$artist${if (!album.isNullOrBlank()) " • $album" else ""}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (durationMs > 0) {
                val minutes = (durationMs / 1000) / 60
                val seconds = (durationMs / 1000) % 60
                Text(
                    text = String.format("%d:%02d", minutes, seconds),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            IconButton(
                onClick = onClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Play track",
                    tint = if (!isCrimson && isHovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

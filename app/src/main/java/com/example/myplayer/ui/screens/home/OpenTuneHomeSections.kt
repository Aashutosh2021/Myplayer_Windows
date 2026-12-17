package com.example.myplayer.ui.screens.home

import com.example.myplayer.ui.theme.*

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myplayer.data.local.entity.SongEntity
import com.example.myplayer.data.recommendation.model.RecommendationSong
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.theme.bouncyPopClick
import java.util.Calendar

object OpenTuneUiPrefs {
    var showSpeedDialOnHome by mutableStateOf(true)
    var showDaylistOnHome by mutableStateOf(true)
    var showQuickPicksOnHome by mutableStateOf(true)
    var showMixesOnHome by mutableStateOf(true)
    var showStreakPill by mutableStateOf(true)
}

data class OpenTuneSpeedDialItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val isArtist: Boolean = false,
    val onPlay: () -> Unit
)

data class OpenTuneMixData(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val accentColor: Color,
    val songs: List<RecommendationSong>
)

@Composable
private fun OpenTuneSectionTitle(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** 2x2 cover collage shared by Daylist and Made-For-You Mix cards. */
@Composable
private fun CollageCover2x2(
    covers: List<RecommendationSong>,
    containerSize: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier
) {
    val tileSize = containerSize / 2
    val first = covers.getOrNull(0)
    val second = covers.getOrNull(1) ?: first
    val third = covers.getOrNull(2) ?: first
    val fourth = covers.getOrNull(3) ?: second
    val rows = listOf(first to second, third to fourth)

    Box(
        modifier = modifier
            .size(containerSize)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.fillMaxSize()) {
            rows.forEach { (left, right) ->
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    listOf(left, right).forEach { song ->
                        AlbumArtImage(
                            uri = song?.thumbnailUrl,
                            title = song?.title,
                            artist = song?.artist,
                            size = tileSize,
                            shape = themeShape(0.dp),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OpenTuneSpeedDialSection(
    items: List<OpenTuneSpeedDialItem>,
    userName: String,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shown = items.take(18)
    if (shown.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenAll)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(themeCircleOrSquare())
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                val initial = userName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M"
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            OpenTuneSectionTitle(
                eyebrow = (userName.ifBlank { "YOUR ROTATION" }).uppercase(),
                title = "Speed dial",
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Show all",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp)
            )
        }

        val side = 20.dp
        val gap = 8.dp
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            val columns = when {
                maxWidth >= 680.dp -> 6
                maxWidth >= 480.dp -> 4
                else -> 3
            }
            val rows = if (columns > 3) 2 else 3
            val perPage = columns * rows
            val pageCount = (shown.size + perPage - 1) / perPage
            val pagerState = rememberPagerState(pageCount = { pageCount })

            val tileSize = ((maxWidth - side * 2 - gap * (columns - 1)) / columns).coerceAtLeast(64.dp)
            val safePage = pagerState.currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            val visibleCount = (shown.size - safePage * perPage).coerceIn(1, perPage)
            val visibleRows = ((visibleCount + columns - 1) / columns).coerceIn(1, rows)
            val pageHeight by animateDpAsState(
                targetValue = tileSize * visibleRows + gap * (visibleRows - 1),
                label = "speedDialHeight"
            )

            Column(Modifier.fillMaxWidth()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().height(pageHeight),
                    contentPadding = PaddingValues(horizontal = side),
                    pageSpacing = 12.dp,
                    verticalAlignment = Alignment.Top
                ) { page ->
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                        val pageItems = (shown.size - page * perPage).coerceIn(0, perPage)
                        val pageRows = (pageItems + columns - 1) / columns
                        for (row in 0 until pageRows) {
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                for (col in 0 until columns) {
                                    val item = shown.getOrNull(page * perPage + row * columns + col)
                                    if (item != null) {
                                        SpeedDialSquareTile(
                                            item = item,
                                            tileSize = tileSize,
                                            modifier = Modifier.size(tileSize)
                                        )
                                    } else {
                                        Spacer(Modifier.size(tileSize))
                                    }
                                }
                            }
                        }
                    }
                }

                if (pageCount > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        repeat(pageCount) { i ->
                            val active = pagerState.currentPage == i
                            Box(
                                Modifier
                                    .padding(horizontal = 3.dp)
                                    .size(if (active) 7.dp else 6.dp)
                                    .clip(themeCircleOrSquare())
                                    .background(
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.9f else 0.28f)
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedDialSquareTile(
    item: OpenTuneSpeedDialItem,
    tileSize: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
            .clip(themeShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .bouncyPopClick(onClick = item.onPlay)
    ) {
        AlbumArtImage(
            uri = item.thumbnailUrl,
            title = item.title,
            artist = item.subtitle,
            size = tileSize,
            shape = themeShape(14.dp),
            iconSize = 32.dp,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.38f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.84f)
                    )
                )
        )
        Text(
            text = item.title,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun OpenTuneSpeedDialFullDialog(
    items: List<OpenTuneSpeedDialItem>,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Speed dial",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 128.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(items, key = { i, item -> "${item.id}_$i" }) { _, item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bouncyPopClick {
                                    item.onPlay()
                                    onDismiss()
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                                    .clip(themeShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            ) {
                                AlbumArtImage(
                                    uri = item.thumbnailUrl,
                                    title = item.title,
                                    artist = item.subtitle,
                                    size = 128.dp,
                                    shape = themeShape(16.dp),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** OpenTune Daylist Hero Banner — dynamic time-of-day mix card with 2x2 collage cover. */
@Composable
fun OpenTuneDaylistHeroCard(
    songs: List<RecommendationSong>,
    onPlayMix: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (songs.isEmpty()) return
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val (daylistTitle, daylistSub, gradientColors) = remember(hour) {
        when (hour) {
            in 5..11 -> Triple(
                "Morning Acoustic & Energy daylist",
                "Fresh vocals, acoustic warmth & upbeat rhythms for your morning",
                listOf(Color(0xFF1F3B4D), Color(0xFF12232E))
            )
            in 12..16 -> Triple(
                "Afternoon Flow & Chill daylist",
                "Smooth melodies, indie grooves & focus beats for the afternoon",
                listOf(Color(0xFF3E2753), Color(0xFF1E132A))
            )
            in 17..21 -> Triple(
                "Evening Sunset & Drive daylist",
                "Golden-hour hits, soulful vocals & atmospheric synth mixes",
                listOf(Color(0xFF4A2538), Color(0xFF211119))
            )
            else -> Triple(
                "Late Night Lo-Fi & After Hours daylist",
                "Midnight ambient, deep basslines & slow nocturnal vibes",
                listOf(Color(0xFF1B2845), Color(0xFF0D1322))
            )
        }
    }

    val covers = songs.take(4)
    Surface(
        border = if (ThemeState.isCrimsonTheme) BorderStroke(2.dp, CrimsonDayInk) else null,
        shape = themeShape(26.dp),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(themeShape(26.dp))
            .background(Brush.linearGradient(gradientColors))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), themeShape(26.dp))
            .bouncyPopClick(onClick = onPlayMix)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CollageCover2x2(
                covers = covers,
                containerSize = 84.dp,
                cornerRadius = 18.dp
            )

            Spacer(Modifier.width(16.dp))

            Column(Modifier.weight(1f)) {
                val daylistAccent = com.example.myplayer.ui.myplayer.MyPlayerAppearanceThemeBridge.accentOption.color
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = daylistAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "DAYLIST • FOR RIGHT NOW",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = daylistAccent,
                        letterSpacing = 0.8.sp
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = daylistTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = daylistSub,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .shadow(6.dp, themeCircleOrSquare())
                    .clip(themeCircleOrSquare())
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play Daylist",
                    tint = Color(0xFF17171C),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/** OpenTune 4-Row Horizontal Pager Quick Picks Section with Recents History button. */
@Composable
fun OpenTuneQuickPicksSection(
    songs: List<RecommendationSong>,
    currentPlayingId: String?,
    onPlaySongAt: (Int) -> Unit,
    onOpenRecents: () -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shown = songs.take(20)
    if (shown.isEmpty()) return
    val pageCount = (shown.size + 3) / 4
    val pagerState = rememberPagerState(pageCount = { pageCount })

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OpenTuneSectionTitle(
                eyebrow = "START RADIO FROM A SONG",
                title = "Quick picks",
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = onOpenRecents,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(themeCircleOrSquare())
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "Recently played",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(19.dp)
                    )
                }
                FilledTonalButton(
                    onClick = onPlayAll,
                    shape = themeShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play all", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val isWide = maxWidth >= 680.dp
            val isCrimson = ThemeState.isCrimsonTheme
            HorizontalPager(
                state = pagerState,
                pageSize = if (isWide) PageSize.Fixed(340.dp) else PageSize.Fill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCrimson) 72.dp * 4 else 66.dp * 4),
                contentPadding = if (isWide) PaddingValues(horizontal = 20.dp) else PaddingValues(start = 20.dp, end = 44.dp),
                pageSpacing = 12.dp,
                verticalAlignment = Alignment.Top
            ) { page ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isCrimson) 6.dp else 0.dp)
                ) {
                    for (i in page * 4 until minOf(page * 4 + 4, shown.size)) {
                        val song = shown[i]
                        val isPlaying = currentPlayingId != null && currentPlayingId == song.videoId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp) else Modifier)
                                .clip(themeShape(14.dp))
                                .background(
                                    if (isCrimson) {
                                        if (isPlaying) CrimsonGold else CrimsonDaySurface
                                    } else {
                                        if (isPlaying) MaterialTheme.colorScheme.surfaceContainerHigh
                                        else Color.Transparent
                                    }
                                )
                                .then(if (isCrimson) Modifier.border(1.5.dp, CrimsonDayInk, themeShape(14.dp)) else Modifier)
                                .clickable { onPlaySongAt(i) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtImage(
                                uri = song.thumbnailUrl,
                                title = song.title,
                                artist = song.artist,
                                size = 48.dp,
                                shape = themeShape(10.dp),
                                iconSize = 22.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = song.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isPlaying) {
                                Icon(
                                    imageVector = Icons.Filled.Equalizer,
                                    contentDescription = "Playing",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp).padding(end = 4.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** OpenTune "Made For You Today" Mixes Shelf with 2x2 collage covers. */
@Composable
fun OpenTuneMadeForYouMixesShelf(
    recommendations: List<RecommendationSong>,
    hotlistSongs: List<RecommendationSong>,
    onPlayMix: (List<RecommendationSong>) -> Unit,
    modifier: Modifier = Modifier
) {
    val mixes = remember(recommendations, hotlistSongs) {
        val pool = (recommendations + hotlistSongs).distinctBy { it.videoId }
        if (pool.size < 4) emptyList()
        else buildList {
            val chunk1 = pool.take(12)
            if (chunk1.isNotEmpty()) {
                add(
                    OpenTuneMixData(
                        id = "daily_mix_1",
                        title = "Daily Mix 1",
                        subtitle = chunk1.map { it.artist }.distinct().take(3).joinToString(", "),
                        badge = "MIX 01",
                        accentColor = Color(0xFF7C3AED),
                        songs = chunk1
                    )
                )
            }
            val chunk2 = pool.drop(6).take(12).ifEmpty { pool.shuffled().take(10) }
            if (chunk2.isNotEmpty()) {
                add(
                    OpenTuneMixData(
                        id = "daily_mix_2",
                        title = "Daily Mix 2",
                        subtitle = chunk2.map { it.artist }.distinct().take(3).joinToString(", "),
                        badge = "MIX 02",
                        accentColor = Color(0xFF10B981),
                        songs = chunk2
                    )
                )
            }
            val chunk3 = hotlistSongs.take(12).ifEmpty { pool.takeLast(10) }
            if (chunk3.isNotEmpty()) {
                add(
                    OpenTuneMixData(
                        id = "discover_mix",
                        title = "Discover Weekly",
                        subtitle = "Fresh tracks matched to your 128-D taste profile",
                        badge = "DISCOVER",
                        accentColor = Color(0xFFF59E0B),
                        songs = chunk3
                    )
                )
            }
            val chunk4 = pool.reversed().take(12)
            if (chunk4.isNotEmpty()) {
                add(
                    OpenTuneMixData(
                        id = "vibe_radar",
                        title = "Release & Vibe Radar",
                        subtitle = chunk4.map { it.artist }.distinct().take(3).joinToString(", "),
                        badge = "RADAR",
                        accentColor = Color(0xFFEC4899),
                        songs = chunk4
                    )
                )
            }
        }
    }

    if (mixes.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        OpenTuneSectionTitle(
            eyebrow = "FROM YOUR LISTENING & TASTE",
            title = "Made for you today",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(mixes, key = { it.id }) { mix ->
                val covers = mix.songs.take(4)
                Column(
                    modifier = Modifier
                        .width(164.dp)
                        .bouncyPopClick { onPlayMix(mix.songs) }
                ) {
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                            .clip(themeShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        CollageCover2x2(
                            covers = covers,
                            containerSize = 164.dp,
                            cornerRadius = 22.dp,
                            modifier = Modifier.fillMaxSize()
                        )

                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.45f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.78f)
                                    )
                                )
                        )

                        Text(
                            text = mix.badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(themeShape(8.dp))
                                .background(mix.accentColor.copy(alpha = 0.9f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .size(36.dp)
                                .clip(themeCircleOrSquare())
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play ${mix.title}",
                                tint = Color.Black,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = mix.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = mix.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** OpenTune Recents Modal Bottom Sheet with List/Grid Toggle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenTuneRecentsBottomSheet(
    recentSongs: List<SongEntity>,
    onPlaySongAt: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var showAsGrid by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Recents",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = { showAsGrid = !showAsGrid }) {
                    Icon(
                        imageVector = if (showAsGrid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                        contentDescription = "Toggle layout"
                    )
                }
            }

            if (recentSongs.isEmpty()) {
                Text(
                    text = "Your recently played & downloaded songs will appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            } else if (showAsGrid) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(recentSongs, key = { i, s -> "${s.id}_$i" }) { index, song ->
                        Column(
                            modifier = Modifier
                                .width(132.dp)
                                .clickable {
                                    onPlaySongAt(index)
                                    onDismiss()
                                }
                        ) {
                            AlbumArtImage(
                                uri = song.albumArt,
                                title = song.title,
                                artist = song.artist,
                                size = 132.dp,
                                shape = themeShape(16.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.labelLarge,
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
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    itemsIndexed(recentSongs, key = { i, s -> "${s.id}_$i" }) { index, song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(themeShape(14.dp))
                                .clickable {
                                    onPlaySongAt(index)
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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

package com.example.myplayer.ui.screens.home

import com.example.myplayer.ui.theme.*

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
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

/** BitChord-PC artwork inset stroke token (0.5dp, white 22% dark / black 10% light). */
internal fun bitChordArtStroke(): Color =
    if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.10f)

/** BitChord-PC hairline divider token (0.5dp). */
internal fun bitChordHairline(): Color =
    if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.15f)

/** BitChord-PC track row hover tint. */
internal fun bitChordRowHover(): Color =
    if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)

/**
 * BitChord-PC hover scrim + bottom-left 30dp frosted play platter turning `#FA233B` on hover.
 */
@Composable
internal fun BitChordCardHoverOverlay(
    cardHovered: Boolean,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playInteraction = remember { MutableInteractionSource() }
    val playHovered by playInteraction.collectIsHoveredAsState()
    val scrimColor by animateColorAsState(
        targetValue = if (cardHovered) Color(0x4D333333) else Color.Transparent,
        animationSpec = tween(100),
        label = "bcScrim"
    )
    val platterBg by animateColorAsState(
        targetValue = when {
            playHovered && ThemeState.effectiveDarkMode -> Color.White
            playHovered -> Color.Black
            ThemeState.effectiveDarkMode -> Color(0xCC282828)
            else -> Color(0xC2F6F6F6)
        },
        animationSpec = tween(100),
        label = "bcPlatterBg"
    )
    if (cardHovered || playHovered) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(scrimColor)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(platterBg)
                    .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .hoverable(playInteraction)
                    .clickable(onClick = onPlayClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play",
                    tint = when {
                        playHovered && ThemeState.effectiveDarkMode -> Color.Black
                        playHovered -> Color.White
                        ThemeState.effectiveDarkMode -> Color.White
                        else -> Color(0xFF1F1F1F)
                    },
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * BitChord-PC 28×52dp frosted scroll arrows shown on horizontal shelf hover when scrollable.
 */
@Composable
internal fun BitChordShelfScrollRow(
    listState: LazyListState,
    contentPadding: PaddingValues,
    horizontalSpacing: Dp = 18.dp,
    modifier: Modifier = Modifier,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    val shelfInteraction = remember { MutableInteractionSource() }
    val shelfHovered by shelfInteraction.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    val isDark = ThemeState.effectiveDarkMode
    val canBack = listState.canScrollBackward
    val canForward = listState.canScrollForward

    Box(
        modifier = modifier
            .fillMaxWidth()
            .hoverable(shelfInteraction)
    ) {
        LazyRow(
            state = listState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
        if (!ThemeState.isCrimsonTheme && shelfHovered && canBack) {
            BitChordShelfArrowButton(
                isLeft = true,
                isDark = isDark,
                onClick = {
                    val target = (listState.firstVisibleItemIndex - 3).coerceAtLeast(0)
                    scope.launch { listState.animateScrollToItem(target) }
                },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
            )
        }
        if (!ThemeState.isCrimsonTheme && shelfHovered && canForward) {
            BitChordShelfArrowButton(
                isLeft = false,
                isDark = isDark,
                onClick = {
                    val total = listState.layoutInfo.totalItemsCount
                    val target = (listState.firstVisibleItemIndex + 3).coerceAtMost((total - 1).coerceAtLeast(0))
                    scope.launch { listState.animateScrollToItem(target) }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
            )
        }
    }
}

@Composable
private fun BitChordShelfArrowButton(
    isLeft: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .width(28.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(1000.dp))
            .background(
                if (isDark) {
                    if (hovered) Color(0xE6343438) else Color(0xBF282828)
                } else {
                    if (hovered) Color(0xE6FFFFFF) else Color(0xB8F6F6F6)
                }
            )
            .border(
                0.5.dp,
                if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.12f),
                RoundedCornerShape(1000.dp)
            )
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isLeft) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (isLeft) "Previous Page" else "Next Page",
            tint = if (hovered) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun OpenTuneSectionTitle(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        if (ThemeState.isCrimsonTheme) {
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = if (ThemeState.isCrimsonTheme) 20.sp else 18.sp,
                letterSpacing = (-0.2).sp,
                lineHeight = 22.sp
            ),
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

    val artBorder = bitChordArtStroke()
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(BorderStroke(0.5.dp, artBorder), RoundedCornerShape(cornerRadius))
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

    val sideGutter = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp
    Column(modifier = modifier.fillMaxWidth().padding(top = if (ThemeState.isCrimsonTheme) 6.dp else 22.dp, bottom = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenAll)
                .padding(horizontal = sideGutter, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (ThemeState.isCrimsonTheme) {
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
            }
            OpenTuneSectionTitle(
                eyebrow = (userName.ifBlank { "YOUR ROTATION" }).uppercase(),
                title = "Speed dial",
                modifier = if (ThemeState.isCrimsonTheme) Modifier.weight(1f) else Modifier
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Show all",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (ThemeState.isCrimsonTheme) 26.dp else 20.dp).padding(start = 2.dp)
            )
        }

        val side = sideGutter
        val gap = if (ThemeState.isCrimsonTheme) 8.dp else 14.dp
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
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val tileShape = themeShape(10.dp)
    Box(
        modifier = modifier
            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
            .clip(tileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (!ThemeState.isCrimsonTheme) Modifier.border(
                    BorderStroke(0.5.dp, bitChordArtStroke()),
                    tileShape
                ) else Modifier
            )
            .hoverable(interaction)
            .bouncyPopClick(onClick = item.onPlay)
    ) {
        AlbumArtImage(
            uri = item.thumbnailUrl,
            title = item.title,
            artist = item.subtitle,
            size = tileSize,
            shape = tileShape,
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
        if (!ThemeState.isCrimsonTheme) {
            BitChordCardHoverOverlay(
                cardHovered = isHovered,
                onPlayClick = item.onPlay
            )
        }
        Text(
            text = item.title,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = if (!ThemeState.isCrimsonTheme && isHovered) 46.dp else 10.dp,
                    end = 10.dp,
                    top = 8.dp,
                    bottom = if (!ThemeState.isCrimsonTheme && isHovered) 14.dp else 8.dp
                )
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
                                    .clip(themeShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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
                                    uri = item.thumbnailUrl,
                                    title = item.title,
                                    artist = item.subtitle,
                                    size = 128.dp,
                                    shape = themeShape(10.dp),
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
    val daylistInteraction = remember { MutableInteractionSource() }
    val daylistHovered by daylistInteraction.collectIsHoveredAsState()
    val sidePad = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp
    Surface(
        border = if (ThemeState.isCrimsonTheme) BorderStroke(2.dp, CrimsonDayInk) else BorderStroke(0.5.dp, bitChordArtStroke()),
        shape = themeShape(10.dp),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = sidePad, vertical = if (ThemeState.isCrimsonTheme) 8.dp else 14.dp)
            .clip(themeShape(10.dp))
            .background(Brush.linearGradient(gradientColors))
            .hoverable(daylistInteraction)
            .bouncyPopClick(onClick = onPlayMix)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                CollageCover2x2(
                    covers = covers,
                    containerSize = 84.dp,
                    cornerRadius = 7.dp
                )
                if (!ThemeState.isCrimsonTheme && daylistHovered) {
                    BitChordCardHoverOverlay(
                        cardHovered = true,
                        onPlayClick = onPlayMix,
                        modifier = Modifier.size(84.dp).clip(RoundedCornerShape(7.dp))
                    )
                }
            }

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
    val sidePad = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp

    Column(modifier = modifier.fillMaxWidth().padding(top = if (ThemeState.isCrimsonTheme) 8.dp else 24.dp, bottom = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 8.dp),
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
                        .size(34.dp)
                        .clip(themeCircleOrSquare())
                        .background(
                            if (ThemeState.isCrimsonTheme) MaterialTheme.colorScheme.surfaceContainerHigh
                            else if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.06f)
                            else Color.Black.copy(alpha = 0.05f)
                        )
                        .then(
                            if (!ThemeState.isCrimsonTheme) Modifier.border(0.5.dp, bitChordArtStroke(), CircleShape) else Modifier
                        )
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = "Recently played",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(17.dp)
                    )
                }
                FilledTonalButton(
                    onClick = onPlayAll,
                    shape = themeShape(1000.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play all", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                    .height(if (isCrimson) 72.dp * 4 else 55.dp * 4),
                contentPadding = if (isWide) PaddingValues(horizontal = sidePad) else PaddingValues(start = sidePad, end = 44.dp),
                pageSpacing = if (isCrimson) 12.dp else 20.dp,
                verticalAlignment = Alignment.Top
            ) { page ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isCrimson) 6.dp else 0.dp)
                ) {
                    for (i in page * 4 until minOf(page * 4 + 4, shown.size)) {
                        val song = shown[i]
                        val isPlaying = currentPlayingId != null && currentPlayingId == song.videoId
                        val rowInteraction = remember(song.videoId) { MutableInteractionSource() }
                        val rowHovered by rowInteraction.collectIsHoveredAsState()
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (!isCrimson && i > page * 4) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = if (rowHovered || isPlaying) Color.Transparent else bitChordHairline()
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isCrimson) 64.dp else 54.dp)
                                    .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp) else Modifier)
                                    .clip(themeShape(if (isCrimson) 10.dp else 6.dp))
                                    .background(
                                        if (isCrimson) {
                                            if (isPlaying) CrimsonGold else CrimsonDaySurface
                                        } else {
                                            when {
                                                isPlaying -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                                rowHovered -> bitChordRowHover()
                                                else -> Color.Transparent
                                            }
                                        }
                                    )
                                    .then(if (isCrimson) Modifier.border(1.5.dp, CrimsonDayInk, themeShape(10.dp)) else Modifier)
                                    .hoverable(rowInteraction)
                                    .clickable { onPlaySongAt(i) }
                                    .padding(horizontal = if (isCrimson) 8.dp else 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val artSize = if (isCrimson) 48.dp else 40.dp
                                val artRadius = if (isCrimson) 7.dp else 5.dp
                                Box(
                                    modifier = Modifier
                                        .size(artSize)
                                        .clip(themeShape(artRadius))
                                        .border(
                                            BorderStroke(0.5.dp, bitChordArtStroke()),
                                            themeShape(artRadius)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AlbumArtImage(
                                        uri = song.thumbnailUrl,
                                        title = song.title,
                                        artist = song.artist,
                                        size = artSize,
                                        shape = themeShape(artRadius),
                                        iconSize = 20.dp
                                    )
                                    if (!isCrimson && rowHovered) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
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
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = if (isCrimson) MaterialTheme.typography.titleSmall
                                            else MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp),
                                        fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        text = song.artist,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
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
                                        modifier = Modifier.size(18.dp).padding(end = 4.dp)
                                    )
                                } else if (isCrimson || rowHovered) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Play",
                                        tint = if (isCrimson) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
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
    val sidePad = if (ThemeState.isCrimsonTheme) 20.dp else 28.dp
    val mixesListState = rememberLazyListState()

    Column(modifier = modifier.fillMaxWidth().padding(top = if (ThemeState.isCrimsonTheme) 8.dp else 26.dp, bottom = 8.dp)) {
        OpenTuneSectionTitle(
            eyebrow = "FROM YOUR LISTENING & TASTE",
            title = "Made for you today",
            modifier = Modifier.padding(horizontal = sidePad, vertical = 8.dp)
        )

        BitChordShelfScrollRow(
            listState = mixesListState,
            contentPadding = PaddingValues(horizontal = sidePad, vertical = 6.dp),
            horizontalSpacing = if (ThemeState.isCrimsonTheme) 14.dp else 18.dp
        ) {
            items(mixes, key = { it.id }) { mix ->
                val covers = mix.songs.take(4)
                val mixInteraction = remember(mix.id) { MutableInteractionSource() }
                val mixHovered by mixInteraction.collectIsHoveredAsState()
                val artRadius = if (ThemeState.isCrimsonTheme) 10.dp else 7.dp
                Column(
                    modifier = Modifier
                        .width(if (ThemeState.isCrimsonTheme) 164.dp else 186.dp)
                        .hoverable(mixInteraction)
                        .bouncyPopClick { onPlayMix(mix.songs) }
                ) {
                    val cardSize = if (ThemeState.isCrimsonTheme) 164.dp else 186.dp
                    Box(
                        modifier = Modifier
                            .size(cardSize)
                            .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                            .clip(themeShape(artRadius))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .then(
                                if (!ThemeState.isCrimsonTheme) Modifier.border(0.5.dp, bitChordArtStroke(), themeShape(artRadius))
                                else Modifier
                            )
                    ) {
                        CollageCover2x2(
                            covers = covers,
                            containerSize = cardSize,
                            cornerRadius = artRadius,
                            modifier = Modifier.fillMaxSize()
                        )

                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.45f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.72f)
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
                                .clip(themeShape(6.dp))
                                .background(mix.accentColor.copy(alpha = 0.9f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )

                        if (ThemeState.isCrimsonTheme) {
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
                        } else {
                            BitChordCardHoverOverlay(
                                cardHovered = mixHovered,
                                onPlayClick = { onPlayMix(mix.songs) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = mix.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 16.sp),
                        fontWeight = if (ThemeState.isCrimsonTheme) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = mix.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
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
                            Box(
                                modifier = Modifier
                                    .size(132.dp)
                                    .clip(themeShape(10.dp))
                                    .border(
                                        BorderStroke(
                                            0.5.dp,
                                            if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.16f)
                                            else Color.Black.copy(alpha = 0.08f)
                                        ),
                                        themeShape(10.dp)
                                    )
                            ) {
                                AlbumArtImage(
                                    uri = song.albumArt,
                                    title = song.title,
                                    artist = song.artist,
                                    size = 132.dp,
                                    shape = themeShape(10.dp)
                                )
                            }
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
                                .clip(themeShape(10.dp))
                                .clickable {
                                    onPlaySongAt(index)
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(themeShape(7.dp))
                                    .border(
                                        BorderStroke(
                                            0.5.dp,
                                            if (ThemeState.effectiveDarkMode) Color.White.copy(alpha = 0.16f)
                                            else Color.Black.copy(alpha = 0.08f)
                                        ),
                                        themeShape(7.dp)
                                    )
                            ) {
                                AlbumArtImage(
                                    uri = song.albumArt,
                                    title = song.title,
                                    artist = song.artist,
                                    size = 46.dp,
                                    shape = themeShape(7.dp)
                                )
                            }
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

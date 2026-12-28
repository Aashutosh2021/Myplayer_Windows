package com.example.myplayer.ui.screens.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.example.myplayer.data.local.entity.SongEntity
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

// Signature Crimson-mode thumb core (kept intact for legacy branch)
private val MiniPurpleMid = Color(0xFF831886)
private val MiniThumbCore = Color(0xFF24093A)

/**
 * Windows Desktop MiniPlayer:
 * - Original UI (`AppUiTheme.ORIGINAL`): BitChord-PC 56.dp centered frosted-glass floating pill
 *   with 3-column layout (transport | LCD + thin bottom scrubber | favorite + volume slider).
 * - Crimson UI (`AppUiTheme.CRIMSON_POSTER`): Neo-Brutalist poster block kept 100% intact.
 */
@Composable
fun MiniPlayer(
    song: SongEntity,
    isPlaying: Boolean,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onPlayerClick: () -> Unit,
    onPreviousClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    mainViewModel: MainViewModel = hiltViewModel(),
    onLyricsClick: (() -> Unit)? = null,
    isLyricsOpen: Boolean = false,
    onUpNextClick: (() -> Unit)? = null,
    isUpNextOpen: Boolean = false,
    isMixing: Boolean = false
) {
    val livePositionMs by mainViewModel.currentPosition.collectAsStateWithLifecycle()
    val liveDurationMs by mainViewModel.currentDuration.collectAsStateWithLifecycle()
    val isFavorite by mainViewModel.isFavorite.collectAsStateWithLifecycle()
    val isShuffleOn by mainViewModel.isShuffleOn.collectAsStateWithLifecycle()
    val repeatMode by mainViewModel.repeatMode.collectAsStateWithLifecycle()
    val playerVolume by mainViewModel.playerVolume.collectAsStateWithLifecycle()

    val effectiveDurationMs = remember(song.duration, liveDurationMs) {
        liveDurationMs.takeIf { it > 0L } ?: song.duration.takeIf { it > 0L } ?: 1L
    }

    // Funny mood / vibe-check streak tracker
    LaunchedEffect(song.title, song.artist, song.album, isPlaying) {
        com.example.myplayer.ui.myplayer.MyPlayerVibeCheckManager.onPlaybackTick(
            song.title,
            song.artist,
            song.album,
            isPlaying
        )
    }

    if (ThemeState.isCrimsonTheme) {
        CrimsonMiniPlayer(
            song = song,
            isPlaying = isPlaying,
            livePositionMs = livePositionMs,
            effectiveDurationMs = effectiveDurationMs,
            isFavorite = isFavorite,
            repeatMode = repeatMode,
            onPlayPauseClick = onPlayPauseClick,
            onNextClick = onNextClick,
            onPreviousClick = onPreviousClick,
            onPlayerClick = onPlayerClick,
            onSeek = { mainViewModel.seekTo(it) },
            onToggleFavorite = { mainViewModel.toggleFavorite() },
            onCycleRepeatMode = { mainViewModel.cycleRepeatMode() },
            modifier = modifier
        )
    } else {
        BitChordMiniPlayerPill(
            song = song,
            isPlaying = isPlaying,
            livePositionMs = livePositionMs,
            effectiveDurationMs = effectiveDurationMs,
            isFavorite = isFavorite,
            isShuffleOn = isShuffleOn,
            repeatMode = repeatMode,
            playerVolume = playerVolume,
            onPlayPauseClick = onPlayPauseClick,
            onNextClick = onNextClick,
            onPreviousClick = onPreviousClick,
            onPlayerClick = onPlayerClick,
            onSeek = { mainViewModel.seekTo(it) },
            onToggleFavorite = { mainViewModel.toggleFavorite() },
            onToggleShuffle = { mainViewModel.toggleShuffle() },
            onCycleRepeatMode = { mainViewModel.cycleRepeatMode() },
            onVolumeChange = { mainViewModel.setPlayerVolume(it) },
            onLyricsClick = onLyricsClick,
            isLyricsOpen = isLyricsOpen,
            onUpNextClick = onUpNextClick,
            isUpNextOpen = isUpNextOpen,
            isMixing = isMixing,
            modifier = modifier
        )
    }
}

@Composable
private fun BitChordMiniPlayerPill(
    song: SongEntity,
    isPlaying: Boolean,
    livePositionMs: Long,
    effectiveDurationMs: Long,
    isFavorite: Boolean,
    isShuffleOn: Boolean,
    repeatMode: Int,
    playerVolume: Float,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayerClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onLyricsClick: (() -> Unit)? = null,
    isLyricsOpen: Boolean = false,
    onUpNextClick: (() -> Unit)? = null,
    isUpNextOpen: Boolean = false,
    isMixing: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val textPrimary = if (isDark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.88f)
    val textSecondary = if (isDark) Color.White.copy(alpha = 0.64f) else Color.Black.copy(alpha = 0.56f)
    val keyColor = if (isDark) BitChordKeyColorDark else BitChordKeyColorLight
    val activePillBg = textPrimary.copy(alpha = 0.10f)
    val trackBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f)
    val artPlaceholderBg = if (isDark) Color(0xFF3A3A3C) else Color(0xFFEBEBEB)

    val pillInteraction = remember { MutableInteractionSource() }
    val isPillHovered by pillInteraction.collectIsHoveredAsState()

    var isScrubHover by remember { mutableStateOf(false) }
    var isScrubDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }

    val liveProgress = (livePositionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
    val displayProgress = if (isScrubDragging) dragProgress else liveProgress
    val displayPosMs = if (isScrubDragging) (dragProgress * effectiveDurationMs).roundToLong() else livePositionMs
    val remainingMs = (effectiveDurationMs - displayPosMs).coerceAtLeast(0L)
    val showScrubTimes = isScrubHover || isScrubDragging

    val scrubberHeight: Dp by animateDpAsState(
        targetValue = if (showScrubTimes) 4.dp else 2.dp,
        animationSpec = tween(100),
        label = "pillScrubberHeight"
    )
    val namesAlpha by animateFloatAsState(
        targetValue = if (showScrubTimes) 0.28f else 1f,
        animationSpec = tween(120),
        label = "pillNamesAlpha"
    )

    var volumeOpen by remember { mutableStateOf(false) }
    val currentVolume by rememberUpdatedState(playerVolume)
    val currentOnVolumeChange by rememberUpdatedState(onVolumeChange)
    val volumeAreaInteraction = remember { MutableInteractionSource() }
    val isVolumeAreaHovered by volumeAreaInteraction.collectIsHoveredAsState()
    var lastNonZeroVolume by remember { mutableFloatStateOf(if (playerVolume > 0f) playerVolume else 0.8f) }

    LaunchedEffect(playerVolume) {
        if (playerVolume > 0.01f) lastNonZeroVolume = playerVolume
    }

    LaunchedEffect(isVolumeAreaHovered) {
        if (isVolumeAreaHovered) {
            volumeOpen = true
        } else if (volumeOpen) {
            delay(450L)
            volumeOpen = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 460.dp, max = 668.dp)
                .height(56.dp)
                .bitChordGlassPill(darkMode = isDark)
                .clickable(
                    interactionSource = pillInteraction,
                    indication = null,
                    onClick = onPlayerClick
                )
        ) {
            // Subtle Automix glow overlay (pulsing radial halo & rim stroke when mixing)
            if (isMixing) {
                val mixTransition = rememberInfiniteTransition(label = "miniMixGlow")
                val mixPulse by mixTransition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 0.90f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "miniMixPulse"
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(1000.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    textPrimary.copy(alpha = 0.16f * mixPulse),
                                    textPrimary.copy(alpha = 0.05f * mixPulse),
                                    Color.Transparent
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = textPrimary.copy(alpha = 0.26f * mixPulse),
                            shape = RoundedCornerShape(1000.dp)
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
            // 1. Left Transport: Shuffle | Prev | Play/Pause | Next | Repeat
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PillIconButton(
                    icon = Icons.Filled.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (isShuffleOn) textPrimary else textSecondary,
                    activeBg = if (isShuffleOn) activePillBg else Color.Transparent,
                    hoverBg = textPrimary.copy(alpha = 0.06f),
                    iconSize = 16.dp,
                    onClick = onToggleShuffle
                )
                PillIconButton(
                    icon = Icons.Filled.SkipPrevious,
                    contentDescription = "Previous",
                    tint = textPrimary,
                    hoverBg = textPrimary.copy(alpha = 0.08f),
                    iconSize = 22.dp,
                    onClick = onPreviousClick
                )
                PillIconButton(
                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = textPrimary,
                    hoverBg = textPrimary.copy(alpha = 0.08f),
                    iconSize = 24.dp,
                    size = 32.dp,
                    onClick = onPlayPauseClick
                )
                PillIconButton(
                    icon = Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = textPrimary,
                    hoverBg = textPrimary.copy(alpha = 0.08f),
                    iconSize = 22.dp,
                    onClick = onNextClick
                )
                PillIconButton(
                    icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = "Repeat",
                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) textPrimary else textSecondary,
                    activeBg = if (repeatMode != Player.REPEAT_MODE_OFF) activePillBg else Color.Transparent,
                    hoverBg = textPrimary.copy(alpha = 0.06f),
                    iconSize = 16.dp,
                    onClick = onCycleRepeatMode
                )
            }

            Spacer(Modifier.width(12.dp))

            // 2. Center LCD: Artwork + Title/Artist + Thin Bottom Scrubber
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 34.dp Artwork with hover expand glyph overlay
                    val artInteraction = remember { MutableInteractionSource() }
                    val isArtHovered by artInteraction.collectIsHoveredAsState()
                    val showExpand = isPillHovered || isArtHovered
                    val expandAlpha by animateFloatAsState(
                        targetValue = if (showExpand) 1f else 0f,
                        animationSpec = tween(160),
                        label = "pillArtExpand"
                    )

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(artPlaceholderBg)
                            .bitChordArtworkStroke(borderRadius = 6.dp, darkMode = isDark)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                interactionSource = artInteraction,
                                indication = null,
                                onClick = onPlayerClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AlbumArtImage(
                            uri = song.albumArt,
                            title = song.title,
                            artist = song.artist,
                            size = 34.dp,
                            shape = RoundedCornerShape(6.dp),
                            iconSize = 16.dp
                        )
                        if (expandAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(expandAlpha)
                                    .background(Color.Black.copy(alpha = 0.48f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInFull,
                                    contentDescription = "Open Now Playing",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    // Title + Artist (softens when hovering/dragging scrubber)
                    AnimatedContent(
                        targetState = song.title to song.artist,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { alpha = namesAlpha },
                        transitionSpec = {
                            fadeIn(tween(180)).togetherWith(fadeOut(tween(120)))
                        },
                        label = "pillLcdTrackAnim"
                    ) { (title, artist) ->
                        Column(
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = title.ifBlank { "Unknown Track" },
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = artist.ifBlank { "Unknown Artist" },
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Normal,
                                color = textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Thin bottom scrubber (2.dp resting -> 4.dp hover/drag) + elapsed / -remaining timestamps
                val scrubInteraction = remember { MutableInteractionSource() }
                val scrubHovered by scrubInteraction.collectIsHoveredAsState()
                LaunchedEffect(scrubHovered) { isScrubHover = scrubHovered }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(22.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .hoverable(scrubInteraction)
                        .pointerInput(effectiveDurationMs) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Enter) isScrubHover = true
                                    if (event.type == PointerEventType.Exit) isScrubHover = false
                                }
                            }
                        }
                        .pointerInput(effectiveDurationMs) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeek((frac * effectiveDurationMs).roundToLong())
                            }
                        }
                        .pointerInput(effectiveDurationMs) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isScrubDragging = true
                                    dragProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    dragProgress = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                },
                                onDragEnd = {
                                    onSeek((dragProgress * effectiveDurationMs).roundToLong())
                                    isScrubDragging = false
                                },
                                onDragCancel = { isScrubDragging = false }
                            )
                        }
                ) {
                    if (showScrubTimes) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatMiniPlayerTime(displayPosMs),
                                fontSize = 10.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textPrimary
                            )
                            Text(
                                text = "-${formatMiniPlayerTime(remainingMs)}",
                                fontSize = 10.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textPrimary
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                            .height(scrubberHeight)
                            .clip(RoundedCornerShape(100.dp))
                            .background(trackBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(displayProgress)
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (showScrubTimes) textPrimary else textSecondary)
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            // 3. Right Actions: Favorite + Lyrics + Up Next + Volume speaker with hover/click 96.dp slide-over slider & wheel ±5%
            Box(
                modifier = Modifier
                    .width(128.dp)
                    .fillMaxHeight()
                    .hoverable(volumeAreaInteraction)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Enter -> volumeOpen = true
                                    PointerEventType.Scroll -> {
                                        val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                        if (delta != 0f) {
                                            val step = if (delta < 0f) 0.05f else -0.05f
                                            val next = (currentVolume + step).coerceIn(0f, 1f)
                                            if (next > 0f) lastNonZeroVolume = next
                                            currentOnVolumeChange(next)
                                            volumeOpen = true
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Favorite / Lyrics / Up Next fade out when 96.dp volume slider slides in over them (matching BitChord-PC)
                    Box(
                        modifier = Modifier.width(96.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !volumeOpen,
                            enter = fadeIn(tween(120)),
                            exit = fadeOut(tween(90))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PillIconButton(
                                    icon = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                                    tint = if (isFavorite) keyColor else textSecondary,
                                    hoverBg = textPrimary.copy(alpha = 0.06f),
                                    iconSize = 17.dp,
                                    size = 26.dp,
                                    onClick = onToggleFavorite
                                )
                                if (onLyricsClick != null) {
                                    PillIconButton(
                                        icon = Icons.AutoMirrored.Filled.Notes,
                                        contentDescription = "Lyrics",
                                        tint = if (isLyricsOpen) textPrimary else textSecondary,
                                        activeBg = if (isLyricsOpen) activePillBg else Color.Transparent,
                                        hoverBg = textPrimary.copy(alpha = 0.06f),
                                        iconSize = 17.dp,
                                        size = 26.dp,
                                        onClick = onLyricsClick
                                    )
                                }
                                if (onUpNextClick != null) {
                                    PillIconButton(
                                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                                        contentDescription = "Up Next",
                                        tint = if (isUpNextOpen) textPrimary else textSecondary,
                                        activeBg = if (isUpNextOpen) activePillBg else Color.Transparent,
                                        hoverBg = textPrimary.copy(alpha = 0.06f),
                                        iconSize = 17.dp,
                                        size = 26.dp,
                                        onClick = onUpNextClick
                                    )
                                }
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = volumeOpen,
                            enter = fadeIn(tween(120)) + slideInHorizontally(tween(140)) { it / 4 },
                            exit = fadeOut(tween(100)) + slideOutHorizontally(tween(120)) { it / 4 }
                        ) {
                            PillVolumeSlider(
                                volume = playerVolume,
                                activeColor = textPrimary,
                                trackColor = trackBg,
                                onVolumeChange = { v ->
                                    if (v > 0f) lastNonZeroVolume = v
                                    onVolumeChange(v)
                                }
                            )
                        }
                    }

                    val volumeIcon = when {
                        playerVolume <= 0.001f -> Icons.Filled.VolumeOff
                        playerVolume < 0.35f -> Icons.Filled.VolumeMute
                        playerVolume < 0.70f -> Icons.Filled.VolumeDown
                        else -> Icons.Filled.VolumeUp
                    }
                    PillIconButton(
                        icon = volumeIcon,
                        contentDescription = if (playerVolume <= 0.001f) "Unmute" else "Mute",
                        tint = if (playerVolume <= 0.001f) keyColor else textSecondary,
                        hoverBg = textPrimary.copy(alpha = 0.08f),
                        iconSize = 18.dp,
                        onClick = {
                            if (playerVolume > 0.001f) {
                                lastNonZeroVolume = playerVolume
                                onVolumeChange(0f)
                            } else {
                                onVolumeChange(if (lastNonZeroVolume > 0.01f) lastNonZeroVolume else 0.8f)
                            }
                            volumeOpen = true
                        }
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun PillIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    activeBg: Color = Color.Transparent,
    hoverBg: Color = Color.White.copy(alpha = 0.08f),
    iconSize: Dp = 18.dp,
    size: Dp = 28.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(7.dp))
            .background(
                when {
                    activeBg != Color.Transparent -> activeBg
                    isHovered -> hoverBg
                    else -> Color.Transparent
                }
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun PillVolumeSlider(
    volume: Float,
    activeColor: Color,
    trackColor: Color,
    onVolumeChange: (Float) -> Unit
) {
    val clamped = volume.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .width(96.dp)
            .height(24.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onVolumeChange(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onVolumeChange(frac)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(trackColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped)
                    .clip(RoundedCornerShape(100.dp))
                    .background(activeColor)
            )
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
            val r = 5.dp.toPx()
            val cx = (clamped * size.width).coerceIn(r, (size.width - r).coerceAtLeast(r))
            drawCircle(
                color = Color.White,
                radius = r,
                center = Offset(cx, size.height / 2f)
            )
        }
    }
}

@Composable
private fun CrimsonMiniPlayer(
    song: SongEntity,
    isPlaying: Boolean,
    livePositionMs: Long,
    effectiveDurationMs: Long,
    isFavorite: Boolean,
    repeatMode: Int,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayerClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = (livePositionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)

    var swipeOffsetX by remember { mutableFloatStateOf(0f) }
    val animatedOffsetX by animateFloatAsState(
        targetValue = swipeOffsetX,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "miniSwipe"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .widthIn(min = 360.dp, max = 540.dp)
                .graphicsLayer {
                    translationX = animatedOffsetX * 0.35f
                    rotationZ = (animatedOffsetX / 60f).coerceIn(-2.0f, 2.0f)
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, dragAmount ->
                            swipeOffsetX = (swipeOffsetX + dragAmount).coerceIn(-180f, 180f)
                        },
                        onDragEnd = {
                            if (swipeOffsetX < -80f) {
                                onNextClick()
                            } else if (swipeOffsetX > 80f) {
                                onPreviousClick()
                            }
                            swipeOffsetX = 0f
                        },
                        onDragCancel = { swipeOffsetX = 0f }
                    )
                }
        ) {
            val crimsonMiniBg = ThemeState.crimsonPalette.miniPlayerBg
            val crimsonMiniInk = contrastInkFor(crimsonMiniBg)
            val cardShape = RectangleShape
            val cardInteraction = remember { MutableInteractionSource() }
            val isCardHovered by cardInteraction.collectIsHoveredAsState()

            // 1. Main Card (Crimson Neo-Brutalist solid poster block)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 9.dp)
                    .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp)
                    .clip(cardShape)
                    .background(crimsonMiniBg)
                    .border(2.dp, CrimsonDayInk, cardShape)
                    .then(
                        if (isCardHovered) Modifier.background(Color.White.copy(alpha = 0.06f))
                        else Modifier
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = onPlayerClick
                    )
                    .padding(top = 5.dp, bottom = 6.dp, start = 10.dp, end = 12.dp)
            ) {
                AnimatedContent(
                    targetState = song.title to song.artist,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 66.dp),
                    transitionSpec = {
                        (slideInHorizontally { it / 2 } + fadeIn(tween(200)))
                            .togetherWith(slideOutHorizontally { -it / 2 } + fadeOut(tween(150)))
                    },
                    label = "miniTitleArtistAnim"
                ) { (title, artist) ->
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.heightIn(min = 24.dp)
                    ) {
                        Text(
                            text = title.ifBlank { "Unknown Track" },
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = crimsonMiniInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = Color.White.copy(alpha = 0.80f),
                                        fontWeight = FontWeight.Normal
                                    )
                                ) {
                                    append("by ")
                                }
                                withStyle(
                                    SpanStyle(
                                        color = crimsonMiniInk,
                                        fontWeight = FontWeight.Bold
                                    )
                                ) {
                                    append(artist.ifBlank { "Unknown Artist" })
                                }
                            },
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.48f)
                            .padding(end = 10.dp)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(11.dp)
                                .pointerInput(effectiveDurationMs) {
                                    detectTapGestures { offset ->
                                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        onSeek((frac * effectiveDurationMs).roundToLong())
                                    }
                                }
                                .pointerInput(effectiveDurationMs) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        onSeek((frac * effectiveDurationMs).roundToLong())
                                    }
                                }
                        ) {
                            val w = size.width
                            val cy = size.height / 2f
                            val thumbX = (progress * w).coerceIn(
                                4.5.dp.toPx(),
                                (w - 4.5.dp.toPx()).coerceAtLeast(4.5.dp.toPx())
                            )

                            drawLine(
                                color = Color.White.copy(alpha = 0.45f),
                                start = Offset(0f, cy),
                                end = Offset(w, cy),
                                strokeWidth = 1.8.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = crimsonMiniInk,
                                start = Offset(0f, cy),
                                end = Offset(thumbX, cy),
                                strokeWidth = 2.2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawCircle(
                                color = crimsonMiniInk,
                                radius = 4.5.dp.toPx(),
                                center = Offset(thumbX, cy)
                            )
                            drawCircle(
                                color = MiniThumbCore,
                                radius = 2.4.dp.toPx(),
                                center = Offset(thumbX, cy)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatMiniPlayerTime(livePositionMs),
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                            Text(
                                text = formatMiniPlayerTime(effectiveDurationMs),
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val favInteraction = remember { MutableInteractionSource() }
                        val isFavHovered by favInteraction.collectIsHoveredAsState()
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(themeCircleOrSquare())
                                .background(if (isFavHovered) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(
                                    interactionSource = favInteraction,
                                    indication = null,
                                    onClick = onToggleFavorite
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = crimsonMiniInk,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        val prevInteraction = remember { MutableInteractionSource() }
                        val isPrevHovered by prevInteraction.collectIsHoveredAsState()
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(themeCircleOrSquare())
                                .background(if (isPrevHovered) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(
                                    interactionSource = prevInteraction,
                                    indication = null,
                                    onClick = onPreviousClick
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = "Previous",
                                tint = crimsonMiniInk,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        val playInteraction = remember { MutableInteractionSource() }
                        val isPlayHovered by playInteraction.collectIsHoveredAsState()
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .shadow(3.dp, themeCircleOrSquare())
                                .clip(themeCircleOrSquare())
                                .background(if (isPlayHovered) Color(0xFFF3E8FF) else Color.White)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(
                                    interactionSource = playInteraction,
                                    indication = null,
                                    onClick = onPlayPauseClick
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = MiniPurpleMid,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        val nextInteraction = remember { MutableInteractionSource() }
                        val isNextHovered by nextInteraction.collectIsHoveredAsState()
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(themeCircleOrSquare())
                                .background(if (isNextHovered) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(
                                    interactionSource = nextInteraction,
                                    indication = null,
                                    onClick = onNextClick
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = "Next",
                                tint = crimsonMiniInk,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Filled.RepeatOne
                        } else {
                            Icons.Filled.Repeat
                        }
                        val repeatInteraction = remember { MutableInteractionSource() }
                        val isRepeatHovered by repeatInteraction.collectIsHoveredAsState()
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(themeCircleOrSquare())
                                .background(if (isRepeatHovered) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(
                                    interactionSource = repeatInteraction,
                                    indication = null,
                                    onClick = onCycleRepeatMode
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = "Repeat",
                                tint = if (repeatMode != Player.REPEAT_MODE_OFF) Color.White else Color.White.copy(alpha = 0.78f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 10.dp)
                    .size(width = 58.dp, height = 41.dp)
                    .shadow(elevation = 6.dp, shape = themeShape(11.dp))
                    .clip(themeShape(11.dp))
                    .background(Color(0xFF28123D))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), themeShape(11.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onPlayerClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtImage(
                    uri = song.albumArt,
                    title = song.title,
                    artist = song.artist,
                    size = 58.dp,
                    shape = themeShape(11.dp),
                    iconSize = 17.dp
                )
            }
        }
    }
}

private fun formatMiniPlayerTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

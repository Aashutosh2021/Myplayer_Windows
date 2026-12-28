package com.example.myplayer.ui.screens.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.example.myplayer.playback.AudioQualityInfo
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.playback.PlaybackSourceContext
import com.example.myplayer.playback.automix.AutoMixPhase
import com.example.myplayer.playback.automix.AutoMixTelemetry
import com.example.myplayer.ui.theme.BIT_CHORD_FALLBACK_TRIO
import com.example.myplayer.ui.theme.BitChordFullScreenTheme
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.cachedBitChordTrio
import com.example.myplayer.ui.theme.loadBitChordTrio
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class BitChordSidePanel { NONE, LYRICS, UP_NEXT }

private val BitChordBaseDark = Color(0xFF121212)
private val BitChordGlassBg = Color.White.copy(alpha = 0.11f)
private val BitChordGlassBgActive = Color.White.copy(alpha = 0.22f)
private val BitChordGlassBorder = Color.White.copy(alpha = 0.18f)
private val BitChordMenuBg = Color(0xEC18181C)

/**
 * Full-screen Apple Music / BitChord-PC inspired Now Playing screen for Original UI.
 * Features a drifting 3-colour dynamic MeshBackdrop, centered artwork column that smoothly
 * splits into a two-column layout for Lyrics or Up Next, bounce-shrink artwork on pause,
 * tactile 5-button transport, clean quality badge, and dark frosted glass chrome.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BitChordNowPlayingScreen(
    title: String?,
    artist: String?,
    artUri: String?,
    durationMs: Long,
    isPlaying: Boolean,
    positionState: State<Long>,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onBackClick: () -> Unit,
    sleepTimerRemaining: Long = -1L,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    isShuffleOn: Boolean = false,
    onToggleShuffle: () -> Unit = {},
    repeatMode: Int = Player.REPEAT_MODE_OFF,
    onCycleRepeatMode: () -> Unit = {},
    canDownload: Boolean = true,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    onDownloadClick: () -> Unit = {},
    onRemoveDownloadClick: () -> Unit = {},
    onExportAudioFileClick: (String) -> Unit = {},
    audioQuality: AudioQualityInfo = AudioQualityInfo(),
    automixTelemetry: AutoMixTelemetry = AutoMixTelemetry(),
    lyricsViewModel: LyricsViewModel,
    sideTracks: List<SideTrackItem> = emptyList(),
    sideTrackTitle: String = "Recommended",
    onSideTrackClick: (SideTrackItem) -> Unit = {},
    onContextChange: (PlaybackSourceContext) -> Unit = {},
    playerVolume: Float = 1.0f,
    onVolumeChange: (Float) -> Unit = {},
    onToggleMute: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenAddToPlaylist: () -> Unit = {},
    onOpenStemStudio: () -> Unit = {},
    onOpenSignalPath: () -> Unit = {},
    onOpenAutoMix: () -> Unit = {},
    onOpenCustomLyrics: () -> Unit = {},
    onOpenCustomizeStyles: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onOpenQueueSheet: () -> Unit = {},
    bitPerfectActive: Boolean = DesktopAudioBackend.bitPerfectActive,
    eqEnabled: Boolean = false,
    spatialEnabled: Boolean = false,
    autoEqModel: String? = null
) {
    var activePanel by remember { mutableStateOf(BitChordSidePanel.NONE) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showVolumeSlider by remember { mutableStateOf(false) }
    var targetTrio by remember { mutableStateOf(cachedBitChordTrio(artUri) ?: BIT_CHORD_FALLBACK_TRIO) }

    LaunchedEffect(artUri) {
        cachedBitChordTrio(artUri)?.let {
            targetTrio = it
            return@LaunchedEffect
        }
        targetTrio = loadBitChordTrio(artUri)
    }

    // Smooth 1.4s color crossfade on track change matching MeshBackdrop.tsx FADE_MS = 1400.
    val deepColor by animateColorAsState(targetTrio.deep, tween(1400, easing = FastOutSlowInEasing), label = "meshDeep")
    val primColor by animateColorAsState(targetTrio.prim, tween(1400, easing = FastOutSlowInEasing), label = "meshPrim")
    val accColor by animateColorAsState(targetTrio.acc, tween(1400, easing = FastOutSlowInEasing), label = "meshAcc")

    val hasSong = !title.isNullOrBlank()
    val safeDuration = durationMs.coerceAtLeast(1L)
    val isBitPerfectClean = bitPerfectActive && !eqEnabled && !spatialEnabled && autoEqModel.isNullOrBlank()
    val isAutoMixVisible = automixTelemetry.phase != AutoMixPhase.IDLE
    val fullScreenTheme = ThemeState.fullScreenTheme
    val isGlassy = fullScreenTheme == BitChordFullScreenTheme.GLASSY
    val clipboardManager = LocalClipboardManager.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 64.dp.toPx() }
    var rawPullDragPx by remember { mutableFloatStateOf(0f) }
    var isPullingDown by remember { mutableStateOf(false) }
    val pullDragPx by animateFloatAsState(
        targetValue = if (isPullingDown) rawPullDragPx else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "fsPullDownPx"
    )
    val pullProgress = (pullDragPx / with(density) { 240.dp.toPx() }).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer {
                translationY = pullDragPx * 0.55f
                val pullScale = 1f - pullProgress * 0.035f
                scaleX = pullScale
                scaleY = pullScale
                shape = RoundedCornerShape((pullProgress * 24f).dp)
                clip = pullProgress > 0.005f
            }
            .background(BitChordBaseDark)
    ) {
        val windowHeight = maxHeight
        val windowWidth = maxWidth
        val splitOpen = activePanel != BitChordSidePanel.NONE

        // Dynamically size artwork sleeve to window height & split mode (max ~460.dp).
        val targetArtSize: Dp = if (splitOpen) {
            min(
                min((windowWidth.value * 0.34f), (windowHeight.value - 290f)),
                440f
            ).coerceIn(220f, 440f).dp
        } else {
            min(
                min((windowWidth.value * 0.44f), (windowHeight.value - 280f)),
                460f
            ).coerceIn(240f, 460f).dp
        }
        val artSize by animateDpAsState(
            targetValue = targetArtSize,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow),
            label = "bitChordArtSize"
        )

        // 1. Dynamic Full-Screen Backdrop: SIMPLE (3-pool mesh) vs GLASSY (overscanned blurred artwork)
        AnimatedContent(
            targetState = isGlassy,
            transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(320)) },
            label = "bitChordBackdropTheme",
            modifier = Modifier.fillMaxSize()
        ) { glassyMode ->
            if (glassyMode) {
                BitChordGlassyArtworkBackdrop(
                    artUri = artUri,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                BitChordMeshBackdrop(
                    deep = deepColor,
                    prim = primColor,
                    acc = accColor,
                    isPlaying = isPlaying,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. Main content layout: centered column OR two-column split
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = if (splitOpen) (windowWidth * 0.05f).coerceIn(24.dp, 88.dp) else 24.dp,
                    end = if (splitOpen) (windowWidth * 0.05f).coerceIn(24.dp, 88.dp) else 24.dp,
                    top = 74.dp,
                    bottom = 64.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (splitOpen) Arrangement.spacedBy((windowWidth * 0.045f).coerceIn(28.dp, 76.dp)) else Arrangement.Center
        ) {
            // Left column: Artwork + Track Info + Scrubber + Quality/AutoMix + 5-Button Transport
            Column(
                modifier = Modifier
                    .width(artSize)
                    .wrapContentHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BitChordArtworkSleeve(
                    artUri = artUri,
                    size = artSize,
                    isPlaying = isPlaying,
                    glowColor = lerp(primColor, accColor, 0.45f)
                )

                Spacer(Modifier.height((windowHeight * 0.032f).coerceIn(18.dp, 30.dp)))

                // Track Info + Favorite + More ⋯
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title?.takeIf { it.isNotBlank() } ?: "Nothing Playing",
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = artist?.takeIf { it.isNotBlank() } ?: "MyPlayer Desktop",
                            color = Color.White.copy(alpha = 0.64f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    BitChordGlassIconCircle(
                        icon = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                        tint = if (isFavorite) Color(0xFFFF4D6D) else Color.White.copy(alpha = 0.88f),
                        active = isFavorite,
                        glassy = isGlassy,
                        onClick = onToggleFavorite
                    )

                    Box {
                        BitChordGlassIconCircle(
                            icon = Icons.Filled.MoreHoriz,
                            contentDescription = "More Options",
                            glassy = isGlassy,
                            onClick = { showMoreMenu = true }
                        )

                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = BitChordMenuBg,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.widthIn(min = 252.dp)
                        ) {
                            // BitChord-PC MenuQuickActions tile row: Like | Share | Stems
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                BitChordQuickActionTile(
                                    icon = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    label = if (isFavorite) "Liked" else "Like",
                                    active = isFavorite,
                                    activeTint = Color(0xFFFA586A),
                                    onClick = {
                                        showMoreMenu = false
                                        onToggleFavorite()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                BitChordQuickActionTile(
                                    icon = Icons.Filled.Share,
                                    label = "Share",
                                    enabled = hasSong,
                                    onClick = {
                                        showMoreMenu = false
                                        val shareText = listOfNotNull(
                                            title?.takeIf { it.isNotBlank() },
                                            artist?.takeIf { it.isNotBlank() }
                                        ).joinToString(" — ")
                                        if (shareText.isNotBlank()) {
                                            clipboardManager.setText(AnnotatedString(shareText))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                BitChordQuickActionTile(
                                    icon = Icons.Filled.AutoAwesome,
                                    label = "Stems",
                                    onClick = {
                                        showMoreMenu = false
                                        onOpenStemStudio()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f), modifier = Modifier.padding(vertical = 4.dp))
                            val sleepText = if (sleepTimerRemaining > 0L) {
                                val mins = (sleepTimerRemaining / 60_000L).coerceAtLeast(1L)
                                "Sleep Timer (${mins}m left)"
                            } else "Sleep Timer"
                            BitChordMenuItem(
                                label = sleepText,
                                icon = Icons.Filled.Bedtime,
                                onClick = { showMoreMenu = false; onOpenSleepTimer() }
                            )
                            if (hasSong && canDownload) {
                                BitChordMenuItem(
                                    label = when {
                                        isDownloaded -> "Remove Offline Download"
                                        isDownloading -> "Downloading..."
                                        else -> "Download Offline"
                                    },
                                    icon = if (isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                                    onClick = {
                                        showMoreMenu = false
                                        if (isDownloaded) onRemoveDownloadClick() else if (!isDownloading) onDownloadClick()
                                    }
                                )
                                BitChordMenuItem(
                                    label = "Save MP3 File",
                                    icon = Icons.Filled.AudioFile,
                                    onClick = { showMoreMenu = false; onExportAudioFileClick("mp3") }
                                )
                                BitChordMenuItem(
                                    label = "Save M4A File",
                                    icon = Icons.Filled.SaveAlt,
                                    onClick = { showMoreMenu = false; onExportAudioFileClick("m4a") }
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f), modifier = Modifier.padding(vertical = 4.dp))
                            BitChordMenuItem(
                                label = "Add to Playlist",
                                icon = Icons.Filled.PlaylistAdd,
                                onClick = { showMoreMenu = false; onOpenAddToPlaylist() }
                            )
                            BitChordMenuItem(
                                label = "Signal Path",
                                icon = Icons.Filled.GraphicEq,
                                onClick = { showMoreMenu = false; onOpenSignalPath() }
                            )
                            if (isAutoMixVisible) {
                                BitChordMenuItem(
                                    label = "AutoMix (${automixTelemetry.phase.name.lowercase().replaceFirstChar { it.uppercase() }})",
                                    icon = Icons.Filled.BlurOn,
                                    onClick = { showMoreMenu = false; onOpenAutoMix() }
                                )
                            }
                            BitChordMenuItem(
                                label = "Edit / Custom Lyrics",
                                icon = Icons.Filled.EditNote,
                                onClick = { showMoreMenu = false; onOpenCustomLyrics() }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f), modifier = Modifier.padding(vertical = 4.dp))
                            BitChordMenuItem(
                                label = "Full Screen Theme: ${fullScreenTheme.label} → ${if (isGlassy) "Simple" else "Glassy"}",
                                icon = if (isGlassy) Icons.Filled.BlurOn else Icons.Filled.AutoAwesome,
                                onClick = {
                                    ThemeState.applyFullScreenTheme(
                                        if (isGlassy) BitChordFullScreenTheme.SIMPLE else BitChordFullScreenTheme.GLASSY
                                    )
                                    showMoreMenu = false
                                }
                            )
                            BitChordMenuItem(
                                label = "Player Styles",
                                icon = Icons.Filled.Palette,
                                onClick = { showMoreMenu = false; onOpenCustomizeStyles() }
                            )
                            BitChordMenuItem(
                                label = "Settings",
                                icon = Icons.Filled.Settings,
                                onClick = { showMoreMenu = false; onNavigateToSettings() }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Scrubber + Elapsed / Quality Badge / -Remaining
                BitChordScrubber(
                    positionState = positionState,
                    durationMs = safeDuration,
                    onSeek = onSeek,
                    qualityInfo = audioQuality,
                    isBitPerfect = isBitPerfectClean,
                    automixTelemetry = automixTelemetry,
                    onQualityClick = onOpenSignalPath,
                    onAutoMixClick = onOpenAutoMix
                )

                Spacer(Modifier.height((windowHeight * 0.022f).coerceIn(10.dp, 20.dp)))

                // 5-Button Transport: Shuffle | Prev | Play/Pause (56.dp) | Next | Repeat
                BitChordTransportRow(
                    hasTrack = hasSong,
                    isPlaying = isPlaying,
                    isShuffleOn = isShuffleOn,
                    repeatMode = repeatMode,
                    onToggleShuffle = onToggleShuffle,
                    onPreviousClick = onPreviousClick,
                    onPlayPauseClick = onPlayPauseClick,
                    onNextClick = onNextClick,
                    onCycleRepeatMode = onCycleRepeatMode
                )
            }

            // Right column: LYRICS or UP_NEXT
            AnimatedVisibility(
                visible = splitOpen,
                enter = fadeIn(tween(260)) + slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it / 6 },
                exit = fadeOut(tween(180)) + slideOutHorizontally(tween(240)) { it / 8 },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                AnimatedContent(
                    targetState = activePanel,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                    label = "bitChordSidePanel"
                ) { panel ->
                    when (panel) {
                        BitChordSidePanel.LYRICS -> {
                            val lyricsState by lyricsViewModel.lyricsState.collectAsStateWithLifecycle()
                            LyricsTab(
                                lyricsState = lyricsState,
                                positionMs = positionState,
                                onSeek = onSeek,
                                onAddCustomLyrics = onOpenCustomLyrics,
                                onRetryLyrics = { lyricsViewModel.retryLyrics() },
                                isFullScreenDark = true,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        BitChordSidePanel.UP_NEXT -> {
                            BitChordUpNextPanel(
                                sideTracks = sideTracks,
                                sideTrackTitle = sideTrackTitle,
                                onSideTrackClick = onSideTrackClick,
                                onContextChange = onContextChange,
                                onOpenFullQueue = onOpenQueueSheet,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        BitChordSidePanel.NONE -> Unit
                    }
                }
            }
        }

        // 3. Corner Glass Chrome Controls + Top-Center Pull-Down Grabber
        // Top-Center: Grabber pull-down handle (36×4.dp → 44.dp hover inside 112×36.dp hit zone)
        val grabberInteraction = remember { MutableInteractionSource() }
        val grabberHovered by grabberInteraction.collectIsHoveredAsState()
        val grabberWidth by animateDpAsState(if (grabberHovered) 44.dp else 36.dp, tween(150), label = "grabberWidth")
        val grabberAlpha by animateFloatAsState(if (grabberHovered) 0.55f else 0.30f, tween(150), label = "grabberAlpha")

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(width = 112.dp, height = 36.dp)
                .hoverable(grabberInteraction)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(Unit) {
                    detectTapGestures { onBackClick() }
                }
                .pointerInput(dismissThresholdPx) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            isPullingDown = true
                            rawPullDragPx = 0f
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            rawPullDragPx = (rawPullDragPx + dragAmount).coerceAtLeast(0f)
                        },
                        onDragEnd = {
                            val shouldDismiss = rawPullDragPx >= dismissThresholdPx
                            isPullingDown = false
                            rawPullDragPx = 0f
                            if (shouldDismiss) onBackClick()
                        },
                        onDragCancel = {
                            isPullingDown = false
                            rawPullDragPx = 0f
                        }
                    )
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp)
                    .size(width = grabberWidth, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = grabberAlpha))
            )
        }

        // Top-Left: Close chevron
        BitChordGlassIconCircle(
            icon = Icons.Filled.KeyboardArrowDown,
            contentDescription = "Close Now Playing",
            glassy = isGlassy,
            onClick = onBackClick,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 20.dp, top = 16.dp)
        )

        // Top-Right: Player Style, Stem Studio, Settings pills (48.dp top clearance for frameless WindowControls)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 20.dp, top = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BitChordGlassPillButton(
                icon = Icons.Filled.Palette,
                label = "Style",
                glassy = isGlassy,
                onClick = onOpenCustomizeStyles
            )
            BitChordGlassPillButton(
                icon = Icons.Filled.AutoAwesome,
                label = "Stems",
                glassy = isGlassy,
                onClick = onOpenStemStudio
            )
            BitChordGlassIconCircle(
                icon = Icons.Filled.Settings,
                contentDescription = "Settings",
                glassy = isGlassy,
                onClick = onNavigateToSettings
            )
        }

        // Bottom-Left: Lyrics toggle
        BitChordGlassIconCircle(
            icon = Icons.AutoMirrored.Filled.Notes,
            contentDescription = "Toggle Lyrics",
            active = activePanel == BitChordSidePanel.LYRICS,
            glassy = isGlassy,
            onClick = {
                activePanel = if (activePanel == BitChordSidePanel.LYRICS) BitChordSidePanel.NONE else BitChordSidePanel.LYRICS
            },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 20.dp, bottom = 18.dp)
        )

        // Bottom-Right: Volume (mouse wheel ±5% + mute toggle) + Up Next queue toggle
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 18.dp)
                .onPointerEvent(PointerEventType.Enter) { showVolumeSlider = true }
                .onPointerEvent(PointerEventType.Exit) { showVolumeSlider = false }
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                    if (scrollY != 0f) {
                        val step = if (scrollY < 0f) 0.05f else -0.05f
                        onVolumeChange((playerVolume + step).coerceIn(0f, 1f))
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = showVolumeSlider,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = if (isGlassy) 0.14f else 0.12f))
                        .border(0.5.dp, Color.White.copy(alpha = if (isGlassy) 0.22f else 0.18f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Slider(
                        value = playerVolume.coerceIn(0f, 1f),
                        onValueChange = { onVolumeChange(it.coerceIn(0f, 1f)) },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                        ),
                        modifier = Modifier.width(104.dp)
                    )
                    Text(
                        text = "${(playerVolume * 100f).roundToInt()}%",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(30.dp)
                    )
                }
            }

            BitChordGlassIconCircle(
                icon = when {
                    playerVolume <= 0.001f -> Icons.AutoMirrored.Filled.VolumeOff
                    playerVolume < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
                    else -> Icons.AutoMirrored.Filled.VolumeUp
                },
                contentDescription = if (playerVolume <= 0.001f) "Unmute" else "Mute",
                glassy = isGlassy,
                onClick = onToggleMute
            )

            BitChordGlassIconCircle(
                icon = Icons.AutoMirrored.Filled.QueueMusic,
                contentDescription = "Toggle Up Next",
                active = activePanel == BitChordSidePanel.UP_NEXT,
                glassy = isGlassy,
                onClick = {
                    activePanel = if (activePanel == BitChordSidePanel.UP_NEXT) BitChordSidePanel.NONE else BitChordSidePanel.UP_NEXT
                }
            )
        }
    }
}

/**
 * Full-bleed overscanned blurred album artwork backdrop for `BitChordFullScreenTheme.GLASSY`.
 * Matches BitChord-PC's `GlassyArtworkBackdrop`: `#121212` base, `blur(56.dp)` + `scale(1.35f)`,
 * vertical dark scrim `rgba(0,0,0,0.34) → 0.48 → 0.64`, and subtle top radial sheen `white 8%`.
 */
@Composable
fun BitChordGlassyArtworkBackdrop(
    artUri: String?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(BitChordBaseDark)
            .clipToBounds()
    ) {
        AnimatedContent(
            targetState = artUri,
            transitionSpec = { fadeIn(tween(340)) togetherWith fadeOut(tween(300)) },
            label = "glassyArtworkCrossfade",
            modifier = Modifier.fillMaxSize()
        ) { uri ->
            if (!uri.isNullOrBlank()) {
                AsyncImage(
                    model = uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.35f
                            scaleY = 1.35f
                        }
                        .blur(56.dp)
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(BitChordBaseDark))
            }
        }

        // Contrast vertical scrim (0.34 → 0.48 → 0.64) + top radial sheen (white 8%)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.34f),
                    0.55f to Color.Black.copy(alpha = 0.48f),
                    1f to Color.Black.copy(alpha = 0.64f)
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = maxOf(size.width * 0.85f, size.height * 0.58f)
                )
            )
        }
    }
}

/**
 * Dynamic 3-colour drifting ambient backdrop inspired by BitChord-PC's `MeshBackdrop.tsx`.
 * Uses 3 heavily blurred drifting colour pools + one sweeping luminous arch ribbon + vignette
 * over `#121212`, and holds completely still when paused.
 */
@Composable
fun BitChordMeshBackdrop(
    deep: Color,
    prim: Color,
    acc: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    var driftSeconds by remember { mutableFloatStateOf(0f) }
    val archPath = remember { Path() }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = System.nanoTime()
        while (true) {
            delay(33L)
            val now = System.nanoTime()
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.12f)
            lastNanos = now
            driftSeconds += dt
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val t = driftSeconds

        // Deep base layer over #121212
        drawRect(color = lerp(BitChordBaseDark, deep, 0.92f))

        val maxDim = maxOf(w, h)

        // Pool 1 (dominant primary tone, drifting slowly)
        val c1 = Offset(
            x = w * (0.26f + 0.16f * sin(t * 0.09f)),
            y = h * (0.30f + 0.14f * cos(t * 0.07f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(prim.copy(alpha = 0.85f), prim.copy(alpha = 0.35f), Color.Transparent),
                center = c1,
                radius = maxDim * 0.72f
            ),
            radius = maxDim * 0.72f,
            center = c1
        )

        // Pool 2 (glowing accent tone)
        val c2 = Offset(
            x = w * (0.76f + 0.14f * cos(t * 0.08f)),
            y = h * (0.68f + 0.14f * sin(t * 0.065f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(acc.copy(alpha = 0.62f), acc.copy(alpha = 0.22f), Color.Transparent),
                center = c2,
                radius = maxDim * 0.64f
            ),
            radius = maxDim * 0.64f,
            center = c2
        )

        // Pool 3 (counter-balanced ambient fill)
        val c3 = Offset(
            x = w * (0.66f - 0.15f * sin(t * 0.06f)),
            y = h * (0.24f - 0.10f * cos(t * 0.055f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(lerp(prim, acc, 0.35f).copy(alpha = 0.45f), Color.Transparent),
                center = c3,
                radius = maxDim * 0.56f
            ),
            radius = maxDim * 0.56f,
            center = c3
        )

        // Sweeping luminous arch ribbon (halo + soft core), reusing Path to avoid per-frame allocations
        val ribbonTint = lerp(prim, acc, 0.72f)
        val yLeft = h * (0.66f + 0.08f * sin(t * 0.08f))
        val yCtrl1 = h * (0.30f + 0.10f * cos(t * 0.065f))
        val yCtrl2 = h * (0.72f + 0.09f * sin(t * 0.055f))
        val yRight = h * (0.28f - 0.08f * cos(t * 0.075f))
        archPath.reset()
        archPath.moveTo(-w * 0.12f, yLeft)
        archPath.cubicTo(w * 0.28f, yCtrl1, w * 0.68f, yCtrl2, w * 1.12f, yRight)
        drawPath(
            path = archPath,
            color = ribbonTint.copy(alpha = 0.16f),
            style = Stroke(width = maxDim * 0.18f, cap = StrokeCap.Round)
        )
        drawPath(
            path = archPath,
            color = ribbonTint.copy(alpha = 0.20f),
            style = Stroke(width = maxDim * 0.08f, cap = StrokeCap.Round)
        )
        drawPath(
            path = archPath,
            color = Color.White.copy(alpha = 0.05f),
            style = Stroke(width = maxDim * 0.025f, cap = StrokeCap.Round)
        )

        // Subtle dark vignette for effortless lyric legibility
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.34f)),
                center = Offset(w * 0.5f, h * 0.48f),
                radius = maxDim * 0.78f
            )
        )
    }
}

@Composable
private fun BitChordArtworkSleeve(
    artUri: String?,
    size: Dp,
    isPlaying: Boolean,
    glowColor: Color
) {
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f),
        label = "bitChordArtworkScale"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 0.52f else 0.24f,
        animationSpec = tween(420),
        label = "bitChordGlowAlpha"
    )
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        // Radiosity colored ambient glow behind sleeve (radial gradient renders richly on Skia Desktop)
        Canvas(
            modifier = Modifier
                .fillMaxSize(1.22f)
                .offset(y = 14.dp)
        ) {
            val minSide = minOf(this.size.width, this.size.height)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = glowAlpha),
                        glowColor.copy(alpha = glowAlpha * 0.42f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minSide * 0.56f
                ),
                radius = minSide * 0.56f,
                center = center
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize(0.95f)
                .offset(y = 10.dp)
                .shadow(
                    elevation = 28.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Color(0xFF1E1E24))
                .border(0.5.dp, Color.White.copy(alpha = 0.22f), shape),
            contentAlignment = Alignment.Center
        ) {
            if (!artUri.isNullOrBlank()) {
                AsyncImage(
                    model = artUri,
                    contentDescription = "Album Artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(size * 0.32f)
                )
            }
        }
    }
}

@Composable
private fun BitChordScrubber(
    positionState: State<Long>,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    qualityInfo: AudioQualityInfo,
    isBitPerfect: Boolean,
    automixTelemetry: AutoMixTelemetry,
    onQualityClick: () -> Unit,
    onAutoMixClick: () -> Unit
) {
    val hoverSource = remember { MutableInteractionSource() }
    val isHovered by hoverSource.collectIsHoveredAsState()
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val actualPos = positionState.value.coerceIn(0L, durationMs)
    val actualFraction = (actualPos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val displayedFraction = if (isDragging) dragFraction else actualFraction
    val displayedPosMs = if (isDragging) (dragFraction * durationMs).toLong() else actualPos
    val remainingMs = (durationMs - displayedPosMs).coerceAtLeast(0L)

    val trackHeight by animateDpAsState(
        targetValue = if (isHovered || isDragging) 8.dp else 4.dp,
        animationSpec = tween(120),
        label = "scrubberHeight"
    )
    val fillAlpha by animateFloatAsState(
        targetValue = if (isHovered || isDragging) 1f else 0.64f,
        animationSpec = tween(120),
        label = "scrubberFillAlpha"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        // Hit target (18.dp tall for effortless grabbing)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .hoverable(hoverSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val f = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        onSeek((f * durationMs).toLong())
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek((dragFraction * durationMs).toLong())
                            isDragging = false
                        },
                        onDragCancel = { isDragging = false }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(displayedFraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = fillAlpha))
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        // Timestamps + centered Quality / AutoMix badge
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatBitChordTime(displayedPosMs),
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                )
                Text(
                    text = "-${formatBitChordTime(remainingMs)}",
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                )
            }

            AnimatedContent(
                targetState = automixTelemetry.phase,
                transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                label = "bitChordQualityOrMix"
            ) { phase ->
                if (phase != AutoMixPhase.IDLE) {
                    val isBlending = phase == AutoMixPhase.BLENDING
                    val mixShimmer = rememberInfiniteTransition(label = "mixLabelShimmer")
                    val dotAlpha by mixShimmer.animateFloat(
                        initialValue = 0.45f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                        label = "mixDotAlpha"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BitChordQualityBadge(
                            qualityInfo = qualityInfo,
                            isBitPerfect = isBitPerfect,
                            onClick = onQualityClick
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isBlending) Color(0xFF38BDF8).copy(alpha = 0.22f) else Color(0xFF38BDF8).copy(alpha = 0.14f),
                            border = BorderStroke(
                                width = 0.5.dp,
                                color = Color(0xFF7DD3FC).copy(alpha = if (isBlending) 0.58f else 0.36f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = onAutoMixClick)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isBlending) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF7DD3FC).copy(alpha = dotAlpha))
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.BlurOn,
                                        contentDescription = null,
                                        tint = Color(0xFF7DD3FC),
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                                Text(
                                    text = if (isBlending) "Mixing" else "AutoMix",
                                    color = Color(0xFFE0F2FE),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.2.sp
                                )
                            }
                        }
                    }
                } else {
                    BitChordQualityBadge(
                        qualityInfo = qualityInfo,
                        isBitPerfect = isBitPerfect,
                        onClick = onQualityClick
                    )
                }
            }
        }
    }
}

/**
 * Clean BitChord-style quality pill: `Bit-Perfect`, `Hi-Res Lossless`, `Lossless`, or `HQ`.
 * Never shows raw codec spam. Clickable to inspect the full Signal Path dialog.
 */
@Composable
fun BitChordQualityBadge(
    qualityInfo: AudioQualityInfo,
    isBitPerfect: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isHiRes = qualityInfo.isLossless && ((qualityInfo.bitDepth ?: 0) >= 24 || (qualityInfo.sampleRateHz ?: 0) > 48000)
    val label = when {
        isBitPerfect -> "Bit-Perfect"
        isHiRes -> "Hi-Res Lossless"
        qualityInfo.isLossless -> "Lossless"
        else -> "HQ"
    }
    val tint = if (isBitPerfect) Color(0xFF6EE7B7) else Color.White.copy(alpha = 0.80f)
    val shimmerActive = isBitPerfect || isHiRes
    val infinite = rememberInfiniteTransition(label = "qualityShimmer")
    val shimmerX by infinite.animateFloat(
        initialValue = -1.2f,
        targetValue = 2.2f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "qualityShimmerX"
    )

    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = if (isBitPerfect) 0.14f else 0.10f),
        border = BorderStroke(
            width = 0.5.dp,
            color = if (isBitPerfect) Color(0xFF34D399).copy(alpha = 0.48f) else Color.White.copy(alpha = 0.18f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.drawWithContent {
                drawContent()
                if (shimmerActive) {
                    val band = size.width * 0.45f
                    val startX = shimmerX * size.width
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, tint.copy(alpha = 0.18f), Color.Transparent),
                            startX = startX,
                            endX = startX + band
                        )
                    )
                }
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                BitChordLosslessArchIcon(
                    tint = tint,
                    modifier = Modifier.size(width = 15.dp, height = 8.dp)
                )
                Text(
                    text = label,
                    color = tint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp
                )
            }
        }
    }
}

/** Crisp 3-arch Apple/BitChord lossless wave glyph scaled cleanly in Compose Canvas. */
@Composable
private fun BitChordLosslessArchIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    val archPath = remember { Path() }
    Canvas(modifier = modifier) {
        val sx = size.width / 100f
        val sy = size.height / 53.36f
        val strokePx = 1.15.dp.toPx().coerceAtLeast(1f)
        val finalStroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        archPath.reset()
        archPath.moveTo(1.7f * sx, 30.5f * sy)
        archPath.cubicTo(4.5f * sx, 13.5f * sy, 9.5f * sx, 2.5f * sy, 15.5f * sx, 2.5f * sy)
        archPath.cubicTo(22.5f * sx, 2.5f * sy, 28.5f * sx, 20.0f * sy, 33.5f * sx, 34.5f * sy)
        archPath.cubicTo(37.8f * sx, 46.0f * sy, 41.8f * sx, 50.9f * sy, 46.0f * sx, 50.9f * sy)
        archPath.cubicTo(48.8f * sx, 50.9f * sy, 50.5f * sx, 49.4f * sy, 51.8f * sx, 48.2f * sy)
        drawPath(archPath, color = tint, style = finalStroke)

        archPath.reset()
        archPath.moveTo(28.9f * sx, 5.5f * sy)
        archPath.cubicTo(31.2f * sx, 3.4f * sy, 33.0f * sx, 2.5f * sy, 35.0f * sx, 2.5f * sy)
        archPath.cubicTo(41.8f * sx, 2.5f * sy, 47.2f * sx, 21.0f * sy, 52.0f * sx, 35.5f * sy)
        archPath.cubicTo(56.2f * sx, 46.5f * sy, 60.5f * sx, 50.9f * sy, 65.3f * sx, 50.9f * sy)
        archPath.cubicTo(68.0f * sx, 50.9f * sy, 69.8f * sx, 49.5f * sy, 71.0f * sx, 48.2f * sy)
        drawPath(archPath, color = tint, style = finalStroke)

        archPath.reset()
        archPath.moveTo(48.1f * sx, 5.5f * sy)
        archPath.cubicTo(50.4f * sx, 3.4f * sy, 52.2f * sx, 2.5f * sy, 54.2f * sx, 2.5f * sy)
        archPath.cubicTo(61.2f * sx, 2.5f * sy, 66.8f * sx, 21.5f * sy, 71.8f * sx, 36.0f * sy)
        archPath.cubicTo(76.0f * sx, 46.8f * sy, 80.2f * sx, 50.9f * sy, 84.9f * sx, 50.9f * sy)
        archPath.cubicTo(92.0f * sx, 50.9f * sy, 95.8f * sx, 38.0f * sy, 98.3f * sx, 23.0f * sy)
        drawPath(archPath, color = tint, style = finalStroke)
    }
}

@Composable
private fun BitChordTransportRow(
    hasTrack: Boolean,
    isPlaying: Boolean,
    isShuffleOn: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onCycleRepeatMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 320.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BitChordTransportButton(
            icon = Icons.Filled.Shuffle,
            contentDescription = "Shuffle",
            size = 36.dp,
            iconSize = 21.dp,
            tint = if (isShuffleOn) Color.White else Color.White.copy(alpha = 0.48f),
            onClick = onToggleShuffle
        )
        BitChordTransportButton(
            icon = Icons.Filled.FastRewind,
            contentDescription = "Previous",
            size = 48.dp,
            iconSize = 34.dp,
            enabled = hasTrack,
            tint = Color.White,
            onClick = onPreviousClick
        )
        BitChordTransportButton(
            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            size = 56.dp,
            iconSize = 42.dp,
            enabled = hasTrack,
            tint = Color.White,
            onClick = onPlayPauseClick
        )
        BitChordTransportButton(
            icon = Icons.Filled.FastForward,
            contentDescription = "Next",
            size = 48.dp,
            iconSize = 34.dp,
            enabled = hasTrack,
            tint = Color.White,
            onClick = onNextClick
        )
        val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat
        BitChordTransportButton(
            icon = repeatIcon,
            contentDescription = "Repeat",
            size = 36.dp,
            iconSize = 21.dp,
            tint = if (repeatMode != Player.REPEAT_MODE_OFF) Color.White else Color.White.copy(alpha = 0.48f),
            onClick = onCycleRepeatMode
        )
    }
}

@Composable
private fun BitChordTransportButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "transportPressScale"
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .clip(CircleShape)
            .background(if (hovered && enabled) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .hoverable(interaction)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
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
private fun BitChordGlassIconCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White.copy(alpha = 0.88f),
    active: Boolean = false,
    glassy: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(90), label = "glassCircleScale")
    val bgColor = when {
        active -> if (glassy) Color.White.copy(alpha = 0.26f) else BitChordGlassBgActive
        hovered -> Color.White.copy(alpha = if (glassy) 0.20f else 0.18f)
        glassy -> Color.White.copy(alpha = 0.12f)
        else -> BitChordGlassBg
    }
    val borderColor = when {
        active -> Color.White.copy(alpha = 0.40f)
        glassy -> Color.White.copy(alpha = 0.22f)
        else -> BitChordGlassBorder
    }

    Box(
        modifier = modifier
            .size(32.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(bgColor)
            .border(0.5.dp, borderColor, CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun BitChordGlassPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    glassy: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    hovered -> Color.White.copy(alpha = if (glassy) 0.22f else 0.18f)
                    glassy -> Color.White.copy(alpha = 0.12f)
                    else -> BitChordGlassBg
                }
            )
            .border(0.5.dp, Color.White.copy(alpha = if (glassy) 0.22f else 0.18f), RoundedCornerShape(50))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(14.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun BitChordQuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    activeTint: Color = Color(0xFFFA586A),
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    hovered && enabled -> Color.White.copy(alpha = 0.12f)
                    else -> Color.White.copy(alpha = 0.05f)
                }
            )
            .hoverable(interaction)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = when {
                !enabled -> Color.White.copy(alpha = 0.32f)
                active -> activeTint
                else -> Color.White.copy(alpha = 0.92f)
            },
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = if (enabled) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.35f),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BitChordMenuItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(label, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(17.dp)) },
        onClick = onClick
    )
}

@Composable
private fun BitChordUpNextPanel(
    sideTracks: List<SideTrackItem>,
    sideTrackTitle: String,
    onSideTrackClick: (SideTrackItem) -> Unit,
    onContextChange: (PlaybackSourceContext) -> Unit,
    onOpenFullQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showContextMenu by remember { mutableStateOf(false) }

    Column(modifier = modifier.padding(top = 8.dp)) {
        // Header: Up Next + context selector dropdown + Queue dialog button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Up Next",
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { showContextMenu = true }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = sideTrackTitle,
                            color = Color.White.copy(alpha = 0.58f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Change source",
                            tint = Color.White.copy(alpha = 0.58f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showContextMenu,
                        onDismissRequest = { showContextMenu = false },
                        containerColor = BitChordMenuBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.16f))
                    ) {
                        BitChordMenuItem("Recommended", Icons.Filled.Recommend) {
                            showContextMenu = false; onContextChange(PlaybackSourceContext.RECOMMENDED)
                        }
                        BitChordMenuItem("Playlist / Queue", Icons.AutoMirrored.Filled.QueueMusic) {
                            showContextMenu = false; onContextChange(PlaybackSourceContext.PLAYLIST)
                        }
                        BitChordMenuItem("Downloads", Icons.Filled.Download) {
                            showContextMenu = false; onContextChange(PlaybackSourceContext.DOWNLOADS)
                        }
                    }
                }
            }

            BitChordGlassPillButton(
                icon = Icons.AutoMirrored.Filled.QueueMusic,
                label = "Queue",
                onClick = onOpenFullQueue
            )
        }

        if (sideTracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No upcoming tracks in $sideTrackTitle",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 13.sp
                )
            }
        } else {
            // Vertical fade-out at top (when scrolled) and bottom edge matching UpNext.tsx mask
            val upNextListState = rememberLazyListState()
            val topFadeFraction by remember {
                derivedStateOf {
                    if (upNextListState.firstVisibleItemIndex > 0) 0.08f
                    else (upNextListState.firstVisibleItemScrollOffset / 90f).coerceIn(0f, 1f) * 0.08f
                }
            }
            LazyColumn(
                state = upNextListState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        val topStop = topFadeFraction.coerceIn(0f, 0.16f)
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to if (topStop > 0.002f) Color.Transparent else Color.Black,
                                topStop.coerceAtLeast(0.001f) to Color.Black,
                                0.86f to Color.Black,
                                1f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    },
                contentPadding = PaddingValues(bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(sideTracks, key = { idx, item -> "bc_${item.id}_$idx" }) { _, item ->
                    val hoverSrc = remember { MutableInteractionSource() }
                    val hovered by hoverSrc.collectIsHoveredAsState()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    item.isPlaying -> Color.White.copy(alpha = 0.14f)
                                    hovered -> Color.White.copy(alpha = 0.08f)
                                    else -> Color.Transparent
                                }
                            )
                            .hoverable(hoverSrc)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onSideTrackClick(item) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!item.albumArt.isNullOrBlank()) {
                                AsyncImage(
                                    model = item.albumArt,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = if (item.isPlaying) Color.White else Color.White.copy(alpha = 0.90f),
                                fontSize = 13.5.sp,
                                fontWeight = if (item.isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (item.isPlaying) {
                            BitChordPlayingBars()
                        } else if (item.durationMs > 0L) {
                            Text(
                                text = formatBitChordTime(item.durationMs),
                                color = Color.White.copy(alpha = 0.46f),
                                fontSize = 11.5.sp,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BitChordPlayingBars() {
    val infinite = rememberInfiniteTransition(label = "playingBars")
    val b1 by infinite.animateFloat(0.35f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1")
    val b2 by infinite.animateFloat(0.95f, 0.3f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "b2")
    val b3 by infinite.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "b3")
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(14.dp)
    ) {
        Box(Modifier.width(2.5.dp).fillMaxHeight(b1).background(Color.White, RoundedCornerShape(1.dp)))
        Box(Modifier.width(2.5.dp).fillMaxHeight(b2).background(Color.White, RoundedCornerShape(1.dp)))
        Box(Modifier.width(2.5.dp).fillMaxHeight(b3).background(Color.White, RoundedCornerShape(1.dp)))
    }
}

/**
 * Compact preview card used by `MyPlayerPlayerStylesPickerScreen` for `PlayerStyleMode.BITCHORD`.
 */
@Composable
fun BitChordNowPlayingPreviewCard(
    title: String?,
    artist: String?,
    artUri: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val trio = remember(artUri) { cachedBitChordTrio(artUri) ?: BIT_CHORD_FALLBACK_TRIO }
    val isGlassy = ThemeState.fullScreenTheme == BitChordFullScreenTheme.GLASSY
    Box(modifier = modifier.fillMaxSize()) {
        if (isGlassy) {
            BitChordGlassyArtworkBackdrop(
                artUri = artUri,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            BitChordMeshBackdrop(
                deep = trio.deep,
                prim = trio.prim,
                acc = trio.acc,
                isPlaying = false,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BitChordArtworkSleeve(
                artUri = artUri,
                size = 180.dp,
                isPlaying = isPlaying,
                glowColor = lerp(trio.prim, trio.acc, 0.45f)
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = title?.ifBlank { "BitChord" } ?: "BitChord",
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artist?.ifBlank { "Full-Screen Mesh Player" } ?: "Full-Screen Mesh Player",
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.85f))
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FastRewind, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
                Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                Icon(Icons.Filled.FastForward, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
            }
        }
    }
}

private fun formatBitChordTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

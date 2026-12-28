package com.example.myplayer.ui.screens.nowplaying

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myplayer.data.lyrics.DetectedScript
import com.example.myplayer.data.lyrics.LyricsScript
import com.example.myplayer.ui.myplayer.MyPlayerAccentGreen
import com.example.myplayer.ui.myplayer.MyPlayerAccentPurple
import com.example.myplayer.ui.myplayer.rememberMyPlayerUiStateHolder
import com.example.myplayer.ui.theme.*
import kotlinx.coroutines.delay
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * Lyrics tab for NowPlayingScreen.
 * Displays synced lyrics with real-time line highlighting, Lyrics Shader gradient,
 * High Quality Bloom glow, Lyrics Translation / Script dropdown, and PNG Lyric Card share.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LyricsTab(
    lyricsState: LyricsUiState,
    positionMs: State<Long>,
    onSeek: (Long) -> Unit = {},
    onAddCustomLyrics: () -> Unit = {},
    onRetryLyrics: () -> Unit = {},
    isFullScreenDark: Boolean = false,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isCrimson = ThemeState.isCrimsonTheme && !isFullScreenDark
    val isDark = ThemeState.effectiveDarkMode || isFullScreenDark
    var isPanelHovered by remember { mutableStateOf(false) }
    var isScriptMenuOpen by remember { mutableStateOf(false) }
    val textColor = when {
        isFullScreenDark -> Color.White
        isCrimson -> CrimsonDayInk
        isDark -> Color.White
        else -> CharcoalPrimary
    }
    val textMuted = when {
        isFullScreenDark -> Color.White.copy(alpha = 0.64f)
        isCrimson -> CrimsonDayMuted
        isDark -> Color.White.copy(alpha = 0.7f)
        else -> SlateSecondary
    }
    val iconBg = when {
        isCrimson -> CrimsonGold
        isDark -> Color.White.copy(alpha = 0.08f)
        else -> CharcoalPrimary.copy(alpha = 0.06f)
    }
    val iconTint = when {
        isCrimson -> CrimsonDayInk
        isDark -> Color.White.copy(alpha = 0.6f)
        else -> CharcoalPrimary.copy(alpha = 0.6f)
    }
    val btnBg = when {
        isCrimson -> CrimsonHeroRed
        isDark -> Color.White.copy(alpha = 0.15f)
        else -> CharcoalPrimary
    }
    val btnText = when {
        isCrimson -> contrastInkFor(CrimsonHeroRed)
        isDark -> Color.White
        else -> PureWhite
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .onPointerEvent(PointerEventType.Enter) { isPanelHovered = true }
            .onPointerEvent(PointerEventType.Exit) { isPanelHovered = false },
        contentAlignment = Alignment.TopCenter
    ) {
        when (lyricsState) {
            is LyricsUiState.Idle,
            is LyricsUiState.Loading -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (lyricsState is LyricsUiState.Loading) {
                        CircularProgressIndicator(color = textColor, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Fetching lyrics...", style = MaterialTheme.typography.bodyMedium, color = textMuted)
                    } else {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(iconBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.MusicNote, null, tint = iconTint, modifier = Modifier.size(32.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                        Text("Play a song to see lyrics", style = MaterialTheme.typography.bodyMedium, color = textMuted)
                    }
                }
            }

            is LyricsUiState.NotFound -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(iconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.MusicNote, null, tint = iconTint, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("No lyrics found", style = MaterialTheme.typography.titleMedium, color = textColor)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Lyrics not available online for this song",
                        style = MaterialTheme.typography.bodySmall,
                        color = textMuted
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onRetryLyrics,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = btnBg,
                                contentColor = btnText
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Retry Lyrics",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Retry",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = btnText
                            )
                        }

                        OutlinedButton(
                            onClick = onAddCustomLyrics,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = textColor),
                            border = BorderStroke(1.dp, textColor.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(
                                Icons.Filled.EditNote,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Add Custom",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                        }
                    }
                }
            }

            is LyricsUiState.Found -> {
                val shareContext = LocalContext.current
                val controlsAlpha by animateFloatAsState(
                    targetValue = if (!isFullScreenDark || isPanelHovered || isScriptMenuOpen) 1f else 0f,
                    animationSpec = tween(durationMillis = 200),
                    label = "lyricsControlsAlpha"
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = controlsAlpha }
                            .padding(start = if (isFullScreenDark) 8.dp else 12.dp, top = 8.dp, end = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LyricsScriptPicker(
                            isFullScreenDark = isFullScreenDark,
                            onMenuExpandedChange = { isScriptMenuOpen = it },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = {
                                    val lines = if (lyricsState.syncedLines.isNotEmpty()) {
                                        val idx = lyricsState.syncedLines.indexOfLast { it.first <= positionMs.value }.coerceAtLeast(0)
                                        lyricsState.syncedLines.drop(idx).map { it.second }.filter { it.isNotBlank() }.take(5)
                                            .ifEmpty { lyricsState.syncedLines.map { it.second }.filter { it.isNotBlank() }.take(5) }
                                    } else {
                                        (lyricsState.result.plainLyrics ?: "").lines().filter { it.isNotBlank() }.take(5)
                                    }
                                    if (lines.isNotEmpty()) {
                                        LyricCardExporter.shareLyricCardPng(
                                            context = shareContext,
                                            songTitle = lyricsState.result.trackName,
                                            artistName = lyricsState.result.artistName,
                                            selectedLines = lines
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .size(34.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = "Share Lyric Card",
                                    tint = textMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = onAddCustomLyrics,
                                modifier = Modifier
                                    .size(34.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = "Edit Lyrics",
                                    tint = textMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = onRetryLyrics,
                                modifier = Modifier
                                    .size(34.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "Retry Lyrics",
                                    tint = textMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val fullLyricSizeSp = when {
                            maxWidth >= 680.dp -> 32f
                            maxWidth >= 500.dp -> 29f
                            else -> 26f
                        }
                        if (lyricsState.syncedLines.isNotEmpty()) {
                            SyncedLyricsView(
                                lines = lyricsState.syncedLines,
                                positionMs = positionMs,
                                onSeek = onSeek,
                                isFullScreenDark = isFullScreenDark,
                                isPlaying = isPlaying,
                                fullScreenFontSizeSp = fullLyricSizeSp
                            )
                        } else {
                            PlainLyricsView(
                                text = lyricsState.result.plainLyrics ?: "",
                                isFullScreenDark = isFullScreenDark,
                                fullScreenFontSizeSp = fullLyricSizeSp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsView(
    lines: List<Pair<Long, String>>,
    positionMs: State<Long>,
    onSeek: (Long) -> Unit,
    isFullScreenDark: Boolean = false,
    isPlaying: Boolean = true,
    fullScreenFontSizeSp: Float = 28f
) {
    val isCrimson = ThemeState.isCrimsonTheme && !isFullScreenDark
    val isDark = ThemeState.effectiveDarkMode || isFullScreenDark
    val baseColor = if (isFullScreenDark) Color.White else if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary
    val myplayerState = rememberMyPlayerUiStateHolder()

    // Steered LyricClock for smooth jitter-free line progression
    val lyricClock = remember(lines) { LyricClock(positionMs.value.toDouble()) }
    var smoothedPosMs by remember(lines) { mutableLongStateOf(positionMs.value) }
    val latestPos by rememberUpdatedState(positionMs.value)

    LaunchedEffect(lines, isPlaying) {
        var lastRawPos = latestPos
        if (!isPlaying) {
            lyricClock.hold(lastRawPos, LyricClock.defaultNowMs())
            smoothedPosMs = lastRawPos
            snapshotFlow { latestPos }.collect { pos ->
                lyricClock.hold(pos, LyricClock.defaultNowMs())
                smoothedPosMs = pos
            }
            return@LaunchedEffect
        }

        lyricClock.ingest(lastRawPos, LyricClock.defaultNowMs(), LyricClock.defaultNowMs())
        while (true) {
            val nowMs = LyricClock.defaultNowMs()
            val rawPos = latestPos
            if (abs(rawPos - lastRawPos) > 1200L) {
                lyricClock.jumpTo(rawPos, nowMs)
                lastRawPos = rawPos
            } else if (rawPos != lastRawPos) {
                lyricClock.ingest(rawPos, sampledAtMs = nowMs, nowMs = nowMs)
                lastRawPos = rawPos
            }
            smoothedPosMs = lyricClock.advance(nowMs).toLong()
            delay(33L)
        }
    }

    val infinite = rememberInfiniteTransition(label = "lyricsShaderAnim")
    val shaderShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 520f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "lyricShaderShift"
    )

    val activeIndexState = remember(lines) {
        derivedStateOf {
            val pos = smoothedPosMs
            var lo = 0
            var hi = lines.size - 1
            var idx = -1
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                if (lines[mid].first <= pos) { idx = mid; lo = mid + 1 } else hi = mid - 1
            }
            idx
        }
    }
    val activeIndex by activeIndexState

    val listState = rememberLazyListState()

    LaunchedEffect(lines) {
        snapshotFlow { activeIndexState.value }.collect { index ->
            if (index >= 0) {
                val target = (index - 2).coerceAtLeast(0)
                if (myplayerState.smoothAnimations) {
                    listState.animateScrollToItem(index = target)
                } else {
                    listState.scrollToItem(index = target)
                }
            }
        }
    }

    val topFadeFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 0.12f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f) * 0.12f
        }
    }

    val fadeModifier = if (isFullScreenDark) {
        Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val topStop = topFadeFraction.coerceIn(0f, 0.2f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to if (topStop > 0.002f) Color.Transparent else Color.Black,
                        topStop.coerceAtLeast(0.001f) to Color.Black,
                        0.76f to Color.Black,
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    } else Modifier

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(fadeModifier),
        contentPadding = if (isFullScreenDark) {
            PaddingValues(start = 8.dp, end = 16.dp, top = 40.dp, bottom = 96.dp)
        } else {
            PaddingValues(horizontal = 24.dp, vertical = 20.dp)
        },
        verticalArrangement = Arrangement.spacedBy(
            if (isFullScreenDark) (fullScreenFontSizeSp * 0.70f).dp else 16.dp
        )
    ) {
        itemsIndexed(lines, key = { index, _ -> "synced_$index" }) { index, (timestampMs, lyricLine) ->
            val isActive = index == activeIndex
            val isPast = index < activeIndex
            val isFar = activeIndex >= 0 && abs(index - activeIndex) > 3

            val scale by animateFloatAsState(
                targetValue = when {
                    isFullScreenDark -> if (isActive) 1.02f else 1f
                    isActive -> 1.15f
                    else -> 1f
                },
                animationSpec = if (myplayerState.smoothAnimations) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    snap()
                },
                label = "lyricScale"
            )
            val color by animateColorAsState(
                targetValue = when {
                    isFullScreenDark && isActive -> Color.White.copy(alpha = 0.94f)
                    isFullScreenDark && isFar -> Color.White.copy(alpha = 0.32f)
                    isFullScreenDark -> Color.White.copy(alpha = 0.42f)
                    isActive -> baseColor
                    isPast -> baseColor.copy(alpha = 0.55f)
                    else -> baseColor.copy(alpha = 0.35f)
                },
                animationSpec = if (myplayerState.smoothAnimations) tween(300) else snap(),
                label = "lyricColor"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        when {
                            isCrimson && isActive -> Modifier
                                .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp, shadowColor = CrimsonDayInk, enabled = true)
                                .background(CrimsonGold, RectangleShape)
                                .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                            !isFullScreenDark && !isCrimson && isActive && myplayerState.highQualityBloom -> Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MyPlayerAccentGreen.copy(alpha = 0.18f),
                                            MyPlayerAccentPurple.copy(alpha = 0.16f),
                                            Color.Transparent
                                        )
                                    )
                                )
                            else -> Modifier.clip(if (isFullScreenDark) RoundedCornerShape(12.dp) else themeShape(14.dp))
                        }
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        lyricClock.jumpTo(timestampMs, LyricClock.defaultNowMs())
                        smoothedPosMs = timestampMs
                        onSeek(timestampMs)
                    }
                    .padding(
                        vertical = when {
                            isCrimson && isActive -> 10.dp
                            isFullScreenDark -> 4.dp
                            else -> 6.dp
                        },
                        horizontal = if (isFullScreenDark) 6.dp else 14.dp
                    ),
                contentAlignment = if (isFullScreenDark) Alignment.CenterStart else Alignment.Center
            ) {
                val activeShadow = if (!isFullScreenDark && !isCrimson && isActive && myplayerState.highQualityBloom) {
                    Shadow(
                        color = MyPlayerAccentGreen.copy(alpha = 0.72f),
                        offset = Offset.Zero,
                        blurRadius = 26f
                    )
                } else if (isFullScreenDark && isActive) {
                    Shadow(
                        color = Color.White.copy(alpha = 0.22f),
                        offset = Offset.Zero,
                        blurRadius = 18f
                    )
                } else null

                val textStyle = when {
                    isFullScreenDark -> MaterialTheme.typography.headlineSmall.copy(
                        color = color,
                        fontSize = fullScreenFontSizeSp.sp,
                        lineHeight = (fullScreenFontSizeSp * 1.28f).sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                        shadow = activeShadow
                    )
                    isCrimson && isActive -> MaterialTheme.typography.bodyLarge.copy(
                        color = contrastInkFor(CrimsonGold),
                        fontSize = 23.sp,
                        lineHeight = 31.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    !isCrimson && isActive && myplayerState.lyricsShader -> MaterialTheme.typography.bodyLarge.copy(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                baseColor,
                                MyPlayerAccentGreen,
                                Color(0xFF38BDF8),
                                baseColor
                            ),
                            start = Offset(shaderShift, 0f),
                            end = Offset(shaderShift + 240f, 60f)
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        lineHeight = 26.sp,
                        shadow = activeShadow
                    )
                    else -> MaterialTheme.typography.bodyLarge.copy(
                        color = color,
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Normal,
                        fontSize = 16.sp,
                        lineHeight = 26.sp,
                        shadow = activeShadow
                    )
                }

                Text(
                    text = lyricLine.ifBlank { "\u2022" },
                    style = textStyle,
                    textAlign = if (isFullScreenDark) TextAlign.Start else TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
                            pivotFractionX = if (isFullScreenDark) 0f else 0.5f,
                            pivotFractionY = 0.5f
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun PlainLyricsView(
    text: String,
    isFullScreenDark: Boolean = false,
    fullScreenFontSizeSp: Float = 26f
) {
    val isCrimson = ThemeState.isCrimsonTheme && !isFullScreenDark
    val isDark = ThemeState.effectiveDarkMode || isFullScreenDark
    val textColor = if (isFullScreenDark) Color.White.copy(alpha = 0.86f) else if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary
    val fadeModifier = if (isFullScreenDark) {
        Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.06f to Color.Black,
                        0.82f to Color.Black,
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    } else Modifier

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(fadeModifier),
        contentPadding = if (isFullScreenDark) {
            PaddingValues(start = 12.dp, end = 16.dp, top = 36.dp, bottom = 72.dp)
        } else {
            PaddingValues(horizontal = 24.dp, vertical = 24.dp)
        },
        verticalArrangement = Arrangement.spacedBy(if (isFullScreenDark) 12.dp else 4.dp)
    ) {
        val linesOfText = text.lines()
        items(linesOfText.size, key = { "plain_$it" }) { i ->
            Text(
                text = linesOfText[i],
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isFullScreenDark) (fullScreenFontSizeSp * 0.78f).sp else 16.sp,
                    lineHeight = if (isFullScreenDark) (fullScreenFontSizeSp * 0.78f * 1.28f).sp else 26.sp,
                    fontWeight = if (isFullScreenDark) FontWeight.Medium else FontWeight.Normal
                ),
                color = textColor,
                textAlign = if (isFullScreenDark) TextAlign.Start else TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Dropdown button for selecting lyrics language (Original / English / Hinglish or Romanized / हिन्दी / اردو). */
@Composable
private fun LyricsScriptPicker(
    modifier: Modifier = Modifier,
    isFullScreenDark: Boolean = false,
    onMenuExpandedChange: (Boolean) -> Unit = {},
    viewModel: LyricsViewModel = hiltViewModel()
) {
    val detected by viewModel.detectedScript.collectAsStateWithLifecycle()
    val mode by viewModel.scriptMode.collectAsStateWithLifecycle()
    val converting by viewModel.converting.collectAsStateWithLifecycle()
    val isCrimson = ThemeState.isCrimsonTheme && !isFullScreenDark
    val isDark = ThemeState.effectiveDarkMode || isFullScreenDark
    val fg = if (isFullScreenDark) Color.White else if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary
    val chipShape = if (isFullScreenDark) RoundedCornerShape(50) else themeShape(50.dp)

    val options = when (detected) {
        DetectedScript.OTHER_NON_LATIN -> listOf(LyricsScript.ORIGINAL, LyricsScript.ENGLISH, LyricsScript.HINGLISH)
        DetectedScript.ENGLISH, DetectedScript.UNKNOWN -> listOf(LyricsScript.ORIGINAL, LyricsScript.ENGLISH)
        else -> LyricsScript.entries.toList()
    }
    val effectiveMode = if (mode in options) mode else LyricsScript.ORIGINAL
    fun labelFor(option: LyricsScript): String =
        if (detected == DetectedScript.OTHER_NON_LATIN && option == LyricsScript.HINGLISH) "Romanized" else option.label

    val translateIconBitmap: ImageBitmap? = remember {
        runCatching {
            object {}.javaClass.getResourceAsStream("/drawable/ic_lyrics_translate.png")?.use { stream ->
                ImageIO.read(stream)?.toComposeImageBitmap()
            }
        }.getOrNull()
    }

    var menuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(menuExpanded) { onMenuExpandedChange(menuExpanded) }
    val isTranslated = effectiveMode != LyricsScript.ORIGINAL

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .brutalistShadow(offsetX = 2.dp, offsetY = 2.dp)
                    .clip(chipShape)
                    .background(
                        when {
                            isCrimson && isTranslated -> CrimsonGold
                            isCrimson -> PureWhite
                            isTranslated -> fg.copy(alpha = 0.20f)
                            else -> fg.copy(alpha = 0.11f)
                        }
                    )
                    .then(
                        if (isCrimson || isTranslated) {
                            Modifier.border(
                                BorderStroke(if (isCrimson) 2.dp else 1.dp, if (isCrimson) CrimsonDayInk else fg.copy(alpha = 0.40f)),
                                chipShape
                            )
                        } else Modifier
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { menuExpanded = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                if (translateIconBitmap != null) {
                    Image(
                        bitmap = translateIconBitmap,
                        contentDescription = "Select lyrics language",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = "Select lyrics language",
                        tint = if (isCrimson) CrimsonDayInk else fg,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (isTranslated) {
                    Text(
                        text = labelFor(effectiveMode),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCrimson) CrimsonDayInk else fg
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Open language menu",
                    tint = if (isCrimson) CrimsonDayInk else fg.copy(alpha = 0.78f),
                    modifier = Modifier.size(16.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = when {
                    isCrimson -> PureWhite
                    isDark -> Color(0xFF1F1F23)
                    else -> PureWhite
                }
            ) {
                options.forEach { option ->
                    val selected = option == effectiveMode
                    val itemColor = if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = labelFor(option),
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = itemColor
                            )
                        },
                        trailingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = if (isCrimson) CrimsonDayInk else MyPlayerAccentGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            viewModel.setScriptMode(option)
                            menuExpanded = false
                        }
                    )
                }
            }
        }

        if (converting) {
            CircularProgressIndicator(color = fg, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        }
    }
}

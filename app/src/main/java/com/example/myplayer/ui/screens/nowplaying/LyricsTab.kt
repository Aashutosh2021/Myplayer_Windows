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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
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
import javax.imageio.ImageIO

/**
 * Lyrics tab for NowPlayingScreen.
 * Displays synced lyrics with real-time line highlighting, Lyrics Shader gradient,
 * High Quality Bloom glow, Lyrics Translation / Script dropdown, and PNG Lyric Card share.
 */
@Composable
fun LyricsTab(
    lyricsState: LyricsUiState,
    positionMs: State<Long>,
    onSeek: (Long) -> Unit = {},
    onAddCustomLyrics: () -> Unit = {},
    onRetryLyrics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val isDark = ThemeState.effectiveDarkMode
    val textColor = when {
        isCrimson -> CrimsonDayInk
        isDark -> Color.White
        else -> CharcoalPrimary
    }
    val textMuted = when {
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
            .background(Color.Transparent),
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
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LyricsScriptPicker(modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (lyricsState.syncedLines.isNotEmpty()) {
                            SyncedLyricsView(
                                lines = lyricsState.syncedLines,
                                positionMs = positionMs,
                                onSeek = onSeek
                            )
                        } else {
                            PlainLyricsView(text = lyricsState.result.plainLyrics ?: "")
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
    onSeek: (Long) -> Unit
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val isDark = ThemeState.effectiveDarkMode
    val baseColor = if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary
    val myplayerState = rememberMyPlayerUiStateHolder()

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
            val pos = positionMs.value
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

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        itemsIndexed(lines, key = { index, _ -> "synced_$index" }) { index, (timestampMs, lyricLine) ->
            val isActive = index == activeIndex
            val isPast = index < activeIndex

            val scale by animateFloatAsState(
                targetValue = if (isActive) 1.15f else 1f,
                animationSpec = if (myplayerState.smoothAnimations) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                } else {
                    snap()
                },
                label = "lyricScale"
            )
            val color by animateColorAsState(
                targetValue = when {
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
                            !isCrimson && isActive && myplayerState.highQualityBloom -> Modifier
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
                            else -> Modifier.clip(themeShape(14.dp))
                        }
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onSeek(timestampMs) }
                    .padding(vertical = if (isCrimson && isActive) 10.dp else 6.dp, horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val activeShadow = if (!isCrimson && isActive && myplayerState.highQualityBloom) {
                    Shadow(
                        color = MyPlayerAccentGreen.copy(alpha = 0.72f),
                        offset = Offset.Zero,
                        blurRadius = 26f
                    )
                } else null

                val textStyle = if (isCrimson && isActive) {
                    MaterialTheme.typography.bodyLarge.copy(
                        color = contrastInkFor(CrimsonGold),
                        fontSize = 23.sp,
                        lineHeight = 31.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                } else if (!isCrimson && isActive && myplayerState.lyricsShader) {
                    MaterialTheme.typography.bodyLarge.copy(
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
                } else {
                    MaterialTheme.typography.bodyLarge.copy(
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
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                )
            }
        }
    }
}

@Composable
private fun PlainLyricsView(text: String) {
    val isCrimson = ThemeState.isCrimsonTheme
    val isDark = ThemeState.effectiveDarkMode
    val textColor = if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val linesOfText = text.lines()
        items(linesOfText.size, key = { "plain_$it" }) { i ->
            Text(
                text = linesOfText[i],
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp, lineHeight = 26.sp),
                color = textColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Dropdown button for selecting lyrics language (Original / English / Hinglish or Romanized / हिन्दी / اردو). */
@Composable
private fun LyricsScriptPicker(modifier: Modifier = Modifier, viewModel: LyricsViewModel = hiltViewModel()) {
    val detected by viewModel.detectedScript.collectAsStateWithLifecycle()
    val mode by viewModel.scriptMode.collectAsStateWithLifecycle()
    val converting by viewModel.converting.collectAsStateWithLifecycle()
    val isCrimson = ThemeState.isCrimsonTheme
    val isDark = ThemeState.effectiveDarkMode
    val fg = if (isCrimson) CrimsonDayInk else if (isDark) Color.White else CharcoalPrimary
    val chipShape = themeShape(50.dp)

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

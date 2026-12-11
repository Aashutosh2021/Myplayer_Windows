package com.example.myplayer.ui.screens.main

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import androidx.media3.common.Player
import com.example.myplayer.di.AppContainer
import com.example.myplayer.playback.MusicController
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonHeroRed
import com.example.myplayer.ui.theme.CrimsonMiniPlayerBg
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.contrastInkFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.GraphicsEnvironment

enum class DesktopFloatingWidgetStyle(val key: String, val label: String, val widthDp: Dp, val heightDp: Dp) {
    PILL_4X1("pill", "Pill 4×1", 448.dp, 82.dp),
    SQUARE_2X2("square", "Square 2×2", 260.dp, 260.dp),
    WIDE_4X2("wide", "Wide 4×2", 448.dp, 180.dp);

    fun next(): DesktopFloatingWidgetStyle = when (this) {
        PILL_4X1 -> SQUARE_2X2
        SQUARE_2X2 -> WIDE_4X2
        WIDE_4X2 -> PILL_4X1
    }

    companion object {
        fun fromKey(key: String?): DesktopFloatingWidgetStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: WIDE_4X2
    }
}

private const val POPUP_TOP_MARGIN_DP = 14f

private fun computeTopCenterWindowPosition(popupWidthDp: Float, topMarginDp: Float): WindowPosition {
    return try {
        val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice
            .defaultConfiguration
            .bounds
        val x = bounds.x + ((bounds.width - popupWidthDp) / 2f).coerceAtLeast(0f)
        val y = bounds.y + topMarginDp
        WindowPosition(x = x.dp, y = y.dp)
    } catch (_: Throwable) {
        WindowPosition(Alignment.TopCenter)
    }
}

/**
 * Floating Desktop Widget supporting Android's 3 widget styles (`Pill 4×1`, `Square 2×2`, `Wide 4×2`)
 * with album-art-adaptive frosted gradients, dynamic pastel accents, circular progress rings,
 * Shuffle/Repeat controls, drag-to-move, and Always-On-Screen Pin toggle.
 */
@Composable
fun FloatingMiniPlayerWindow(
    onRestoreMainWindow: () -> Unit,
    onDismissPopup: () -> Unit,
    isPinned: Boolean = false,
    onTogglePin: () -> Unit = {},
    widgetStyleKey: String = "wide",
    onCycleWidgetStyle: () -> Unit = {}
) {
    val musicController = remember { AppContainer.get(MusicController::class.java) } ?: return
    val currentSong by musicController.currentSong.collectAsState()
    val currentOnlineSong by musicController.currentOnlineSong.collectAsState()
    val isPlaying by musicController.isPlaying.collectAsState()
    val isShuffleOn by musicController.isShuffleOn.collectAsState()
    val repeatMode by musicController.repeatMode.collectAsState()
    val positionMs by musicController.currentPosition.collectAsState()
    val durationMs by musicController.currentDuration.collectAsState()

    val style = DesktopFloatingWidgetStyle.fromKey(widgetStyleKey)
    val displayTitle = currentSong?.title?.takeIf { it.isNotBlank() }
        ?: currentOnlineSong?.title?.takeIf { it.isNotBlank() }
        ?: "MyPlayer"
    val displayArtist = currentSong?.artist?.takeIf { it.isNotBlank() }
        ?: currentOnlineSong?.artist?.takeIf { it.isNotBlank() }
        ?: "Click to open player"
    val displayArt = currentSong?.albumArt?.takeIf { it.isNotBlank() }
        ?: currentOnlineSong?.thumbnailUrl?.takeIf { it.isNotBlank() }

    val effectiveDuration = durationMs.takeIf { it > 0L }
        ?: currentSong?.duration?.takeIf { it > 0L }
        ?: currentOnlineSong?.durationMs?.takeIf { it > 0L }
        ?: 0L
    val progress = if (effectiveDuration > 0L) {
        (positionMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    var palette by remember { mutableStateOf(DesktopWidgetPalette.Default) }
    LaunchedEffect(displayArt, displayTitle, displayArtist) {
        palette = withContext(Dispatchers.IO) {
            MyPlayerWidgetStyleRenderer.extractPalette(displayArt, displayTitle, displayArtist)
        }
    }

    val initialPos = remember {
        computeTopCenterWindowPosition(style.widthDp.value, POPUP_TOP_MARGIN_DP)
    }
    val popupWindowState = rememberWindowState(
        position = initialPos,
        size = DpSize(style.widthDp, style.heightDp)
    )

    LaunchedEffect(style) {
        popupWindowState.size = DpSize(style.widthDp, style.heightDp)
    }

    Window(
        onCloseRequest = onDismissPopup,
        state = popupWindowState,
        title = "MyPlayer Widget",
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
        focusable = false
    ) {
        LaunchedEffect(window) {
            runCatching {
                window.isAlwaysOnTop = true
                window.type = java.awt.Window.Type.UTILITY
            }
        }

        val isCrimson = ThemeState.isCrimsonTheme
        val isLiquidGlass = ThemeState.isLiquidGlassTheme
        val cardRadius = when (style) {
            DesktopFloatingWidgetStyle.PILL_4X1 -> 24.dp
            DesktopFloatingWidgetStyle.SQUARE_2X2 -> 28.dp
            DesktopFloatingWidgetStyle.WIDE_4X2 -> 26.dp
        }
        val cardShape = if (isCrimson) RectangleShape else RoundedCornerShape(cardRadius)
        val crimsonBg = CrimsonMiniPlayerBg
        val crimsonInk = contrastInkFor(crimsonBg)
        val titleColor = if (isCrimson) crimsonInk else palette.accent
        val artistColor = if (isCrimson) crimsonInk.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.82f)
        val controlBg = if (isCrimson) CrimsonHeroRed else palette.accent
        val controlIconTint = if (isCrimson) contrastInkFor(CrimsonHeroRed) else Color(0xFF141118)
        val secondaryBtnBg = if (isCrimson) Color.White.copy(alpha = 0.16f) else palette.accent.copy(alpha = 0.20f)

        val infiniteTransition = rememberInfiniteTransition(label = "miniPulse")
        val pulseAlpha by infiniteTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "miniPulseAlpha"
        )

        val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat
        val repeatTint = if (repeatMode != Player.REPEAT_MODE_OFF) titleColor else titleColor.copy(alpha = 0.45f)
        val shuffleTint = if (isShuffleOn) titleColor else titleColor.copy(alpha = 0.45f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
                .shadow(elevation = 16.dp, shape = cardShape, spotColor = Color.Black)
                .clip(cardShape)
                .then(
                    when {
                        isCrimson -> Modifier.background(crimsonBg, cardShape)
                        isLiquidGlass -> Modifier.background(
                            Brush.linearGradient(
                                colors = listOf(
                                    palette.cardStart.copy(alpha = 0.84f),
                                    Color(0xFF0A1410).copy(alpha = 0.88f),
                                    palette.cardEnd.copy(alpha = 0.90f)
                                )
                            )
                        )
                        else -> Modifier.background(
                            Brush.linearGradient(colors = listOf(palette.cardStart, palette.cardEnd))
                        )
                    }
                )
                .border(
                    width = if (isCrimson) 2.dp else 1.dp,
                    color = if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.16f),
                    shape = cardShape
                )
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val loc = window.location
                        window.setLocation(
                            (loc.x + dragAmount.x.toInt()),
                            (loc.y + dragAmount.y.toInt())
                        )
                    }
                }
        ) {
            when (style) {
                DesktopFloatingWidgetStyle.PILL_4X1 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WidgetArtBox(
                                artUri = displayArt,
                                title = displayTitle,
                                artist = displayArtist,
                                isPlaying = isPlaying,
                                pulseAlpha = pulseAlpha,
                                size = 44.dp,
                                corner = 22.dp,
                                accentColor = titleColor,
                                onClick = onRestoreMainWindow
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable(onClick = onRestoreMainWindow)
                            ) {
                                Text(displayTitle, color = titleColor, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(displayArtist, color = artistColor, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FloatingMiniCircleButton(Icons.Filled.SkipPrevious, "Previous", 30.dp, 18.dp, secondaryBtnBg, titleColor) { musicController.skipToPrevious() }
                                FloatingMiniCircleButton(
                                    if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    if (isPlaying) "Pause" else "Play",
                                    36.dp, 20.dp, controlBg, controlIconTint
                                ) { musicController.playPause() }
                                FloatingMiniCircleButton(Icons.Filled.SkipNext, "Next", 30.dp, 18.dp, secondaryBtnBg, titleColor) { musicController.skipToNext() }
                            }
                            Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.14f)))
                            WidgetChromeActions(
                                isPinned = isPinned,
                                styleLabel = style.label,
                                tint = artistColor,
                                accent = titleColor,
                                onTogglePin = onTogglePin,
                                onCycleStyle = onCycleWidgetStyle,
                                onRestore = onRestoreMainWindow,
                                onDismiss = onDismissPopup
                            )
                        }
                        WidgetLinearProgressBar(progress = progress, accent = titleColor)
                    }
                }

                DesktopFloatingWidgetStyle.SQUARE_2X2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            WidgetArtBox(
                                artUri = displayArt,
                                title = displayTitle,
                                artist = displayArtist,
                                isPlaying = isPlaying,
                                pulseAlpha = pulseAlpha,
                                size = 54.dp,
                                corner = 14.dp,
                                accentColor = titleColor,
                                onClick = onRestoreMainWindow
                            )
                            WidgetChromeActions(
                                isPinned = isPinned,
                                styleLabel = style.label,
                                tint = artistColor,
                                accent = titleColor,
                                onTogglePin = onTogglePin,
                                onCycleStyle = onCycleWidgetStyle,
                                onRestore = onRestoreMainWindow,
                                onDismiss = onDismissPopup
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = onRestoreMainWindow)
                        ) {
                            Text(displayTitle, color = titleColor, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(displayArtist, color = artistColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FloatingMiniIconButton(Icons.Filled.Shuffle, "Shuffle", 26.dp, 16.dp, shuffleTint) {
                                    musicController.setShuffleEnabled(!isShuffleOn)
                                }
                                FloatingMiniCircleButton(Icons.Filled.SkipPrevious, "Previous", 32.dp, 19.dp, secondaryBtnBg, titleColor) {
                                    musicController.skipToPrevious()
                                }
                                Box(contentAlignment = Alignment.Center) {
                                    Canvas(modifier = Modifier.size(50.dp)) {
                                        drawCircle(color = titleColor.copy(alpha = 0.25f), style = Stroke(width = 3.dp.toPx()))
                                        if (progress > 0f) {
                                            drawArc(
                                                color = titleColor,
                                                startAngle = -90f,
                                                sweepAngle = progress * 360f,
                                                useCenter = false,
                                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                        }
                                    }
                                    FloatingMiniCircleButton(
                                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        if (isPlaying) "Pause" else "Play",
                                        40.dp, 22.dp, controlBg, controlIconTint
                                    ) { musicController.playPause() }
                                }
                                FloatingMiniCircleButton(Icons.Filled.SkipNext, "Next", 32.dp, 19.dp, secondaryBtnBg, titleColor) {
                                    musicController.skipToNext()
                                }
                                FloatingMiniIconButton(repeatIcon, "Repeat", 26.dp, 16.dp, repeatTint) {
                                    musicController.cycleRepeatMode()
                                }
                            }
                            WidgetLinearProgressBar(progress = progress, accent = titleColor, rounded = true)
                        }
                    }
                }

                DesktopFloatingWidgetStyle.WIDE_4X2 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Circular Art surrounded by dynamic progress arc (matches Android Wide 4x2 widget)
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = onRestoreMainWindow),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val stroke = 4.dp.toPx()
                                val inset = stroke / 2f
                                drawArc(
                                    color = Color.White.copy(alpha = 0.16f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = Size(size.width - stroke, size.height - stroke),
                                    style = Stroke(width = stroke)
                                )
                                if (progress > 0f) {
                                    drawArc(
                                        color = titleColor,
                                        startAngle = -90f,
                                        sweepAngle = progress * 360f,
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = Size(size.width - stroke, size.height - stroke),
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            AlbumArtImage(
                                uri = displayArt,
                                title = displayTitle,
                                artist = displayArtist,
                                size = 98.dp,
                                shape = CircleShape,
                                iconSize = 28.dp
                            )
                        }

                        Spacer(Modifier.width(14.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(onClick = onRestoreMainWindow)
                                ) {
                                    Text(
                                        text = displayTitle,
                                        color = titleColor,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = displayArtist,
                                        color = artistColor,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                WidgetChromeActions(
                                    isPinned = isPinned,
                                    styleLabel = style.label,
                                    tint = artistColor,
                                    accent = titleColor,
                                    onTogglePin = onTogglePin,
                                    onCycleStyle = onCycleWidgetStyle,
                                    onRestore = onRestoreMainWindow,
                                    onDismiss = onDismissPopup
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FloatingMiniIconButton(Icons.Filled.Shuffle, "Shuffle", 28.dp, 17.dp, shuffleTint) {
                                    musicController.setShuffleEnabled(!isShuffleOn)
                                }
                                FloatingMiniCircleButton(Icons.Filled.SkipPrevious, "Previous", 34.dp, 20.dp, secondaryBtnBg, titleColor) {
                                    musicController.skipToPrevious()
                                }
                                FloatingMiniCircleButton(
                                    if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    if (isPlaying) "Pause" else "Play",
                                    44.dp, 24.dp, controlBg, controlIconTint
                                ) { musicController.playPause() }
                                FloatingMiniCircleButton(Icons.Filled.SkipNext, "Next", 34.dp, 20.dp, secondaryBtnBg, titleColor) {
                                    musicController.skipToNext()
                                }
                                FloatingMiniIconButton(repeatIcon, "Repeat", 28.dp, 17.dp, repeatTint) {
                                    musicController.cycleRepeatMode()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetArtBox(
    artUri: String?,
    title: String,
    artist: String,
    isPlaying: Boolean,
    pulseAlpha: Float,
    size: Dp,
    corner: Dp,
    accentColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Color(0xFF232630))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(corner))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AlbumArtImage(
            uri = artUri,
            title = title,
            artist = artist,
            size = size,
            shape = RoundedCornerShape(corner),
            iconSize = 18.dp
        )
        if (isPlaying) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(7.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }
    }
}

@Composable
private fun WidgetChromeActions(
    isPinned: Boolean,
    styleLabel: String,
    tint: Color,
    accent: Color,
    onTogglePin: () -> Unit,
    onCycleStyle: () -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        FloatingMiniIconButton(
            icon = Icons.Filled.Style,
            contentDescription = "Switch Widget Style ($styleLabel)",
            buttonSize = 24.dp,
            iconSize = 14.dp,
            tint = accent,
            onClick = onCycleStyle
        )
        FloatingMiniIconButton(
            icon = Icons.Filled.PushPin,
            contentDescription = if (isPinned) "Unpin Widget" else "Pin Widget on Desktop",
            buttonSize = 24.dp,
            iconSize = 13.dp,
            tint = if (isPinned) accent else tint.copy(alpha = 0.7f),
            onClick = onTogglePin
        )
        FloatingMiniIconButton(
            icon = Icons.Filled.OpenInFull,
            contentDescription = "Restore MyPlayer",
            buttonSize = 24.dp,
            iconSize = 13.dp,
            tint = tint,
            onClick = onRestore
        )
        FloatingMiniIconButton(
            icon = Icons.Filled.Close,
            contentDescription = "Hide Widget",
            buttonSize = 24.dp,
            iconSize = 14.dp,
            tint = tint.copy(alpha = 0.75f),
            onClick = onDismiss
        )
    }
}

@Composable
private fun WidgetLinearProgressBar(
    progress: Float,
    accent: Color,
    rounded: Boolean = false
) {
    val shape = if (rounded) RoundedCornerShape(3.dp) else RectangleShape
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.14f))
    ) {
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(accent)
            )
        }
    }
}

@Composable
private fun FloatingMiniCircleButton(
    icon: ImageVector,
    contentDescription: String,
    buttonSize: Dp,
    iconSize: Dp,
    bgColor: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(bgColor)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun FloatingMiniIconButton(
    icon: ImageVector,
    contentDescription: String,
    buttonSize: Dp,
    iconSize: Dp,
    tint: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(if (hovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

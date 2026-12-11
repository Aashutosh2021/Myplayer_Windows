package com.example.myplayer.ui.screens.main

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.graphics.RectangleShape
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.CrimsonHeroRed
import com.example.myplayer.ui.theme.CrimsonMiniPlayerBg
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.contrastInkFor
import com.example.myplayer.di.AppContainer
import com.example.myplayer.playback.MusicController
import com.example.myplayer.ui.common.AlbumArtImage
import java.awt.GraphicsEnvironment

private val PopupWidth = 436.dp
private val PopupHeight = 76.dp
private val PopupTopMargin = 14.dp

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
 * Sleek top-center floating Mini-Player overlay displayed automatically whenever
 * the user minimizes the main MyPlayer Windows window.
 */
@Composable
fun FloatingMiniPlayerWindow(
    onRestoreMainWindow: () -> Unit,
    onDismissPopup: () -> Unit
) {
    val musicController = remember { AppContainer.get(MusicController::class.java) } ?: return
    val currentSong by musicController.currentSong.collectAsState()
    val currentOnlineSong by musicController.currentOnlineSong.collectAsState()
    val isPlaying by musicController.isPlaying.collectAsState()
    val positionMs by musicController.currentPosition.collectAsState()
    val durationMs by musicController.currentDuration.collectAsState()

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

    val initialPos = remember {
        computeTopCenterWindowPosition(PopupWidth.value, PopupTopMargin.value)
    }
    val popupWindowState = rememberWindowState(
        position = initialPos,
        size = DpSize(PopupWidth, PopupHeight)
    )

    Window(
        onCloseRequest = onDismissPopup,
        state = popupWindowState,
        title = "MyPlayer Mini",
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
        val pillShape = if (isCrimson) RectangleShape else RoundedCornerShape(22.dp)
        val crimsonBg = CrimsonMiniPlayerBg
        val crimsonInk = contrastInkFor(crimsonBg)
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .shadow(elevation = 14.dp, shape = pillShape, spotColor = Color.Black)
                .clip(pillShape)
                .then(
                    if (isCrimson) Modifier.background(crimsonBg, pillShape)
                    else Modifier.background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF2121318),
                                Color(0xF2181A22),
                                Color(0xF2121318)
                            )
                        )
                    )
                )
                .border(if (isCrimson) 2.dp else 1.dp, if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.14f), pillShape)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Album Art + Live Playing Dot (Click to restore main window)
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF232630))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRestoreMainWindow
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AlbumArtImage(
                            uri = displayArt,
                            title = displayTitle,
                            artist = displayArtist,
                            size = 46.dp,
                            shape = RoundedCornerShape(12.dp),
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
                                    .background(Color(0xFF4ADE80))
                            )
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    // Track Title & Artist (Click to restore main window)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRestoreMainWindow
                            ),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = displayTitle,
                            color = if (isCrimson) crimsonInk else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = displayArtist,
                            color = if (isCrimson) crimsonInk.copy(alpha = 0.78f) else Color(0xFFA1A6B2),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    // Transport Controls: Previous | Play/Pause | Next
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        FloatingMiniIconButton(
                            icon = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous",
                            buttonSize = 30.dp,
                            iconSize = 19.dp,
                            tint = Color.White.copy(alpha = 0.9f),
                            onClick = { musicController.skipToPrevious() }
                        )

                        val playInteraction = remember { MutableInteractionSource() }
                        val playHovered by playInteraction.collectIsHoveredAsState()
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (isCrimson) CrimsonHeroRed else if (playHovered) Color(0xFFE5E7EB) else Color.White)
                                .then(if (isCrimson) Modifier.border(2.dp, CrimsonDayInk, CircleShape) else Modifier)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(
                                    interactionSource = playInteraction,
                                    indication = null,
                                    onClick = { musicController.playPause() }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = if (isCrimson) contrastInkFor(CrimsonHeroRed) else Color(0xFF111318),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        FloatingMiniIconButton(
                            icon = Icons.Filled.SkipNext,
                            contentDescription = "Next",
                            buttonSize = 30.dp,
                            iconSize = 19.dp,
                            tint = Color.White.copy(alpha = 0.9f),
                            onClick = { musicController.skipToNext() }
                        )
                    }

                    // Divider
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .width(1.dp)
                            .height(24.dp)
                            .background(Color.White.copy(alpha = 0.14f))
                    )

                    // Restore Window & Dismiss Popup buttons
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        FloatingMiniIconButton(
                            icon = Icons.Filled.OpenInFull,
                            contentDescription = "Restore MyPlayer",
                            buttonSize = 26.dp,
                            iconSize = 14.dp,
                            tint = Color(0xFFD1D5DB),
                            onClick = onRestoreMainWindow
                        )
                        FloatingMiniIconButton(
                            icon = Icons.Filled.Close,
                            contentDescription = "Hide Mini-Player",
                            buttonSize = 26.dp,
                            iconSize = 15.dp,
                            tint = Color(0xFF9CA3AF),
                            onClick = onDismissPopup
                        )
                    }
                }

                // Subtle bottom progress bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    if (progress > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899))
                                    )
                                )
                        )
                    }
                }
            }
        }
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
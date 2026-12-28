package com.example.myplayer.ui.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myplayer.ui.common.AlbumArtImage
import com.example.myplayer.ui.theme.BitChordPlayingIndicator
import com.example.myplayer.ui.screens.nowplaying.LyricsTab
import com.example.myplayer.ui.screens.nowplaying.LyricsViewModel
import com.example.myplayer.ui.screens.nowplaying.SideTrackItem
import com.example.myplayer.ui.theme.BitChordDividerDark
import com.example.myplayer.ui.theme.BitChordDividerLight
import com.example.myplayer.ui.theme.BitChordKeyColorDark
import com.example.myplayer.ui.theme.BitChordKeyColorLight
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.bitChordArtworkStroke

enum class BitChordSidePanelMode {
    NONE,
    LYRICS,
    UP_NEXT
}

/**
 * Exact BitChord-PC 300.dp right-edge frosted glass docked SidePanel
 * supporting synchronized Lyrics and Up Next queue browsing.
 */
@Composable
fun BitChordSidePanel(
    mode: BitChordSidePanelMode,
    sideTracks: List<SideTrackItem>,
    contextTitle: String,
    positionState: State<Long>,
    isPlaying: Boolean,
    onSideTrackClick: (SideTrackItem) -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCustomLyrics: () -> Unit = {},
    lyricsViewModel: LyricsViewModel = hiltViewModel()
) {
    val isDark = ThemeState.isDarkMode
    val panelBg = if (isDark) Color(0xD9262628) else Color(0xD9F5F5F7)
    val dividerColor = if (isDark) BitChordDividerDark else BitChordDividerLight
    val keyColor = if (isDark) BitChordKeyColorDark else BitChordKeyColorLight
    val textPrimary = if (isDark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.88f)
    val textSecondary = if (isDark) Color.White.copy(alpha = 0.64f) else Color.Black.copy(alpha = 0.56f)
    val hoverBg = textPrimary.copy(alpha = 0.06f)
    val activeBg = textPrimary.copy(alpha = 0.08f)
    val shadowColor = if (isDark) Color.Black.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.14f)

    Column(
        modifier = modifier
            .width(300.dp)
            .fillMaxHeight()
            .shadow(
                elevation = 18.dp,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor
            )
            .background(panelBg)
            .drawBehind {
                val strokePx = 0.5.dp.toPx()
                drawLine(
                    color = dividerColor,
                    start = Offset(strokePx / 2f, 0f),
                    end = Offset(strokePx / 2f, size.height),
                    strokeWidth = strokePx
                )
            }
    ) {
        // Keep header clear of top-right 44.dp frameless WindowControls
        Spacer(Modifier.height(44.dp))

        // Header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = if (mode == BitChordSidePanelMode.LYRICS) "Lyrics" else "Up Next",
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (mode == BitChordSidePanelMode.UP_NEXT) {
                    Text(
                        text = contextTitle.ifBlank { "Playing Queue" },
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Normal,
                        color = textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val closeInteraction = remember { MutableInteractionSource() }
            val isCloseHovered by closeInteraction.collectIsHoveredAsState()
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isCloseHovered) hoverBg else Color.Transparent)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = closeInteraction,
                        indication = null,
                        onClick = onClose
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close Panel",
                    tint = if (isCloseHovered) textPrimary else textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(dividerColor)
        )

        when (mode) {
            BitChordSidePanelMode.LYRICS -> {
                val lyricsState by lyricsViewModel.lyricsState.collectAsStateWithLifecycle()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = 84.dp)
                ) {
                    LyricsTab(
                        lyricsState = lyricsState,
                        positionMs = positionState,
                        onSeek = onSeek,
                        onAddCustomLyrics = onOpenCustomLyrics,
                        onRetryLyrics = { lyricsViewModel.retryLyrics() },
                        isFullScreenDark = isDark,
                        isPlaying = isPlaying,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            BitChordSidePanelMode.UP_NEXT -> {
                if (sideTracks.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = textSecondary.copy(alpha = 0.6f),
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Nothing queued yet",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = textSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = 8.dp,
                            bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(
                            items = sideTracks,
                            key = { index, item -> "${item.id}_$index" }
                        ) { _, track ->
                            SidePanelQueueRow(
                                track = track,
                                isAudioPlaying = isPlaying,
                                isDark = isDark,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                keyColor = keyColor,
                                hoverBg = hoverBg,
                                activeBg = activeBg,
                                onClick = { onSideTrackClick(track) }
                            )
                        }
                    }
                }
            }

            BitChordSidePanelMode.NONE -> Unit
        }
    }
}

@Composable
private fun SidePanelQueueRow(
    track: SideTrackItem,
    isAudioPlaying: Boolean,
    isDark: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    keyColor: Color,
    hoverBg: Color,
    activeBg: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val artPlaceholder = if (isDark) Color(0xFF3A3A3C) else Color(0xFFEBEBEB)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    track.isPlaying -> activeBg
                    isHovered -> hoverBg
                    else -> Color.Transparent
                }
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(artPlaceholder)
                .bitChordArtworkStroke(borderRadius = 5.dp, darkMode = isDark),
            contentAlignment = Alignment.Center
        ) {
            AlbumArtImage(
                uri = track.albumArt,
                title = track.title,
                artist = track.artist,
                size = 40.dp,
                shape = RoundedCornerShape(5.dp),
                iconSize = 18.dp
            )
            if (track.isPlaying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    BitChordPlayingIndicator(
                        isPlaying = isAudioPlaying,
                        plated = true
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = track.title.ifBlank { "Unknown Track" },
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (track.isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                color = if (track.isPlaying) keyColor else textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist.ifBlank { "Unknown Artist" },
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Normal,
                color = textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (track.durationMs > 0L) {
            Text(
                text = formatSidePanelDuration(track.durationMs),
                fontSize = 12.sp,
                color = textSecondary,
                maxLines = 1
            )
        }
    }
}

private fun formatSidePanelDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

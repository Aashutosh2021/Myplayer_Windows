package com.example.myplayer.stems.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.myplayer.stems.model.StemMixPreset
import com.example.myplayer.stems.model.StemMixState
import com.example.myplayer.stems.model.StemModelTier
import com.example.myplayer.stems.model.StemSeparationState
import com.example.myplayer.stems.model.StemType
import com.example.myplayer.ui.myplayer.MyPlayerAccentGreen
import com.example.myplayer.ui.myplayer.MyPlayerCardBorder
import com.example.myplayer.ui.myplayer.MyPlayerSurface
import com.example.myplayer.ui.myplayer.MyPlayerSurfaceHigh
import com.example.myplayer.ui.myplayer.MyPlayerTextPrimary
import com.example.myplayer.ui.myplayer.MyPlayerTextSecondary
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.contrastInkFor
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import kotlin.math.roundToInt

/**
 * Local 4-Stem Mixer Card (Vocals, Drums, Bass, Music & BG) for Windows Desktop.
 * Fully supports both Original UI (Light/Dark) and Crimson Poster UI.
 */
@Composable
fun StemMixerBottomSheet(
    trackId: String,
    trackTitle: String,
    trackArtist: String,
    sourceUri: String,
    onPauseMainPlayer: () -> Unit,
    onDismiss: () -> Unit,
    viewModel: StemViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.separationState.collectAsState()
    val mixState by viewModel.mixState.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val positionMs by viewModel.positionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()
    val selectedTier by viewModel.selectedTier.collectAsState()
    val downloadedTiers by viewModel.downloadedTiers.collectAsState()
    val isCrimson = ThemeState.isCrimsonTheme
    val recommended = viewModel.recommendedTier()
    val ramGb = (viewModel.deviceRamMb() / 1024f).roundToInt().coerceAtLeast(4)

    LaunchedEffect(trackId) {
        viewModel.syncSelectedTrack(trackId)
    }

    LaunchedEffect(state) {
        if (state is StemSeparationState.Ready) {
            onPauseMainPlayer()
            viewModel.onTrackReady()
        }
    }

    Surface(
        shape = themeShape(24.dp),
        color = MyPlayerSurface,
        border = BorderStroke(if (isCrimson) 2.dp else 1.dp, if (isCrimson) CrimsonDayInk else MyPlayerCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(themeCircleOrSquare())
                            .background(MyPlayerAccentGreen.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MyPlayerAccentGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "AI 4-Stem Studio (On-Device)",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = MyPlayerTextPrimary
                        )
                        Text(
                            text = "$trackTitle • $trackArtist",
                            fontSize = 12.sp,
                            color = MyPlayerTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = MyPlayerTextPrimary)
                }
            }

            when (val s = state) {
                is StemSeparationState.Idle, is StemSeparationState.Error -> {
                    if (s is StemSeparationState.Error) {
                        Surface(
                            shape = themeShape(14.dp),
                            color = Color(0xFFD32F2F).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(0xFFD32F2F)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = s.message,
                                color = Color(0xFFFF6B6B),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // RAM Guidance Banner
                    Surface(
                        shape = themeShape(14.dp),
                        color = MyPlayerAccentGreen.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, MyPlayerAccentGreen.copy(alpha = 0.40f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Memory,
                                contentDescription = null,
                                tint = MyPlayerAccentGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Your PC RAM: ~${ramGb} GB • Recommended: ${recommended.title}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MyPlayerTextPrimary
                                )
                                Text(
                                    text = "Choose a model based on your PC's RAM. It downloads once inside the app for 100% offline use.",
                                    fontSize = 11.sp,
                                    color = MyPlayerTextSecondary
                                )
                            }
                        }
                    }

                    // 3 RAM-Based Model Options
                    StemModelTier.entries.forEach { tier ->
                        val isSelected = selectedTier == tier
                        val isDownloaded = tier in downloadedTiers
                        val isRecommended = tier == recommended
                        Surface(
                            shape = themeShape(16.dp),
                            color = if (isSelected) MyPlayerAccentGreen.copy(alpha = 0.14f) else MyPlayerSurfaceHigh,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MyPlayerAccentGreen else MyPlayerCardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectTier(tier) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = tier.title,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp,
                                            color = MyPlayerTextPrimary
                                        )
                                        Surface(
                                            shape = themeShape(6.dp),
                                            color = if (isRecommended) MyPlayerAccentGreen else MyPlayerSurface,
                                            border = BorderStroke(1.dp, if (isRecommended) MyPlayerAccentGreen else MyPlayerCardBorder)
                                        ) {
                                            Text(
                                                text = if (isRecommended) "${tier.ramBadge} ★" else tier.ramBadge,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isRecommended) contrastInkFor(MyPlayerAccentGreen) else MyPlayerTextSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = tier.subtitle,
                                        fontSize = 11.sp,
                                        color = MyPlayerTextSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (isDownloaded) "READY" else "${tier.approxSizeMb} MB",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isDownloaded) MyPlayerAccentGreen else MyPlayerTextSecondary
                                    )
                                    if (isDownloaded) {
                                        IconButton(
                                            onClick = { viewModel.deleteModel(tier) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = "Delete Model",
                                                tint = MyPlayerTextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val selectedDownloaded = selectedTier in downloadedTiers
                    if (!selectedDownloaded) {
                        Button(
                            onClick = { viewModel.downloadSelectedModel(selectedTier) },
                            shape = themeShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MyPlayerAccentGreen,
                                contentColor = contrastInkFor(MyPlayerAccentGreen)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Download ${selectedTier.title} (${selectedTier.approxSizeMb} MB)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                viewModel.checkCachedOrStart(
                                    context = context,
                                    trackId = trackId,
                                    title = trackTitle,
                                    artist = trackArtist,
                                    sourceUri = sourceUri
                                )
                            },
                            shape = themeShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MyPlayerAccentGreen,
                                contentColor = contrastInkFor(MyPlayerAccentGreen)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text(
                                text = "Separate 4 Stems (Vocals • Drums • Bass • Music)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                is StemSeparationState.DownloadingModel -> {
                    StemProgressCard(
                        headline = "Downloading ${s.tier.title}...",
                        detail = "${(s.progress * 100).toInt()}% • ~${s.tier.approxSizeMb} MB (Saved offline)",
                        progress = s.progress,
                        onCancel = { viewModel.cancelSeparation(context) }
                    )
                }

                is StemSeparationState.Decoding -> {
                    StemProgressCard(
                        headline = "Decoding audio stream...",
                        detail = "${(s.progress * 100).toInt()}% • Preparing 44.1 kHz stereo PCM",
                        progress = s.progress,
                        onCancel = { viewModel.cancelSeparation(context) }
                    )
                }

                is StemSeparationState.Separating -> {
                    val detailText = when {
                        s.totalChunks <= 0 -> "Initializing AI stem engine..."
                        s.completedChunks == 0 -> "Processing Chunk 1 / ${s.totalChunks} (0%)"
                        else -> "Chunk ${s.completedChunks} / ${s.totalChunks} (${(s.progress * 100).toInt()}%)"
                    }
                    StemProgressCard(
                        headline = "Isolating 4 Stems On-Device...",
                        detail = detailText,
                        progress = s.progress,
                        onCancel = { viewModel.cancelSeparation(context) }
                    )
                }

                is StemSeparationState.SavingStems -> {
                    StemProgressCard(
                        headline = "Caching isolated stems...",
                        detail = "${(s.progress * 100).toInt()}% • Zero-drift WAV sync ready",
                        progress = s.progress,
                        onCancel = { viewModel.cancelSeparation(context) }
                    )
                }

                is StemSeparationState.Ready -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StemMixPreset.entries) { preset ->
                            val active = mixState.activePreset == preset
                            Surface(
                                shape = themeShape(18.dp),
                                color = if (active) MyPlayerAccentGreen else MyPlayerSurfaceHigh,
                                border = BorderStroke(1.dp, if (active) MyPlayerAccentGreen else MyPlayerCardBorder),
                                modifier = Modifier.clickable { viewModel.applyPreset(preset) }
                            ) {
                                Text(
                                    text = preset.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) contrastInkFor(MyPlayerAccentGreen) else MyPlayerTextPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    StemType.ORDERED.forEach { stem ->
                        StemFaderRow(
                            stem = stem,
                            mixState = mixState,
                            onGainChange = { viewModel.setStemGain(stem, it) },
                            onToggleMute = { viewModel.toggleMute(stem) },
                            onToggleSolo = { viewModel.toggleSolo(stem) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            onClick = { viewModel.togglePlayPause() },
                            shape = themeCircleOrSquare(),
                            color = MyPlayerAccentGreen,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "Play or Pause Stems",
                                    tint = contrastInkFor(MyPlayerAccentGreen),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val safeDuration = durationMs.coerceAtLeast(1L)
                            Slider(
                                value = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { frac -> viewModel.seekTo((frac * safeDuration).toLong()) },
                                colors = SliderDefaults.colors(
                                    thumbColor = MyPlayerAccentGreen,
                                    activeTrackColor = MyPlayerAccentGreen
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatTimeMs(positionMs), fontSize = 11.sp, color = MyPlayerTextSecondary)
                                Text(formatTimeMs(durationMs), fontSize = 11.sp, color = MyPlayerTextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StemProgressCard(
    headline: String,
    detail: String,
    progress: Float,
    onCancel: () -> Unit
) {
    Surface(
        shape = themeShape(16.dp),
        color = MyPlayerSurfaceHigh,
        border = BorderStroke(1.dp, MyPlayerCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(headline, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = MyPlayerTextPrimary)
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                color = MyPlayerAccentGreen,
                trackColor = MyPlayerCardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(themeShape(4.dp))
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = detail,
                    fontSize = 12.sp,
                    color = MyPlayerTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onCancel,
                    shape = themeShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Cancel",
                        fontSize = 12.sp,
                        color = MyPlayerTextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun StemFaderRow(
    stem: StemType,
    mixState: StemMixState,
    onGainChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit
) {
    val accent = Color(stem.accentHex)
    val gain = mixState.gains[stem] ?: 1f
    val isMuted = stem in mixState.muted
    val isSoloed = stem in mixState.soloed

    Surface(
        shape = themeShape(14.dp),
        color = MyPlayerSurfaceHigh,
        border = BorderStroke(1.dp, if (isSoloed) accent else MyPlayerCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(themeCircleOrSquare())
                            .background(accent)
                    )
                    Text(stem.label, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = MyPlayerTextPrimary)
                    Text(
                        text = "${(mixState.effectiveGain(stem) * 100).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StemToggleChip(
                        label = "M",
                        active = isMuted,
                        activeColor = Color(0xFFE53935),
                        onClick = onToggleMute
                    )
                    StemToggleChip(
                        label = "S",
                        active = isSoloed,
                        activeColor = accent,
                        onClick = onToggleSolo
                    )
                }
            }
            Slider(
                value = gain,
                onValueChange = onGainChange,
                valueRange = 0f..1.5f,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent
                )
            )
        }
    }
}

@Composable
private fun StemToggleChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = themeShape(8.dp),
        color = if (active) activeColor else MyPlayerSurface,
        border = BorderStroke(1.dp, if (active) activeColor else MyPlayerCardBorder),
        modifier = Modifier
            .size(width = 32.dp, height = 26.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (active) contrastInkFor(activeColor) else MyPlayerTextSecondary
            )
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

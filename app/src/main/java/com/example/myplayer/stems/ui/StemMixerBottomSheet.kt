package com.example.myplayer.stems.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.myplayer.stems.model.StemDragAxisMode
import com.example.myplayer.stems.model.StemGestureLoopMode
import com.example.myplayer.stems.model.StemGesturePreset
import com.example.myplayer.stems.model.StemManualMotionStyle
import com.example.myplayer.stems.model.StemManualPath
import com.example.myplayer.stems.model.StemMixPreset
import com.example.myplayer.stems.model.StemMixState
import com.example.myplayer.stems.model.StemModelTier
import com.example.myplayer.stems.model.StemPathKeyframe
import com.example.myplayer.stems.model.StemRecordedGesture
import com.example.myplayer.stems.model.StemSeparationState
import com.example.myplayer.stems.model.StemSpatial8dConfig
import com.example.myplayer.stems.model.StemSpatialAnchor
import com.example.myplayer.stems.model.StemSpatialMotionMode
import com.example.myplayer.stems.model.StemSpatialPoint
import com.example.myplayer.stems.model.StemSpatialTelemetry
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
import java.awt.Desktop
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local 4-Stem Mixer Card (Vocals, Drums, Bass, Music & BG) for Windows Desktop
 * with integrated 3D / 8D Binaural Spatial Audio controls and WAV Export.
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
    val spatialConfig by viewModel.spatial8dConfig.collectAsState()
    val spatialTelemetry by viewModel.spatialTelemetry.collectAsState()
    val gesturePresets by viewModel.gesturePresets.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val positionMs by viewModel.positionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()
    val selectedTier by viewModel.selectedTier.collectAsState()
    val downloadedTiers by viewModel.downloadedTiers.collectAsState()
    val isCrimson = ThemeState.isCrimsonTheme
    val recommended = viewModel.recommendedTier()
    val ramGb = (viewModel.deviceRamMb() / 1024f).roundToInt().coerceAtLeast(4)
    var exportStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(trackId, trackTitle, trackArtist) {
        viewModel.syncSelectedTrack(trackId, trackTitle, trackArtist)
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
                            text = "$trackTitle \u2022 $trackArtist",
                            fontSize = 12.sp,
                            color = MyPlayerTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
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
                                    text = "Your PC RAM: ~${ramGb} GB \u2022 Recommended: ${recommended.title}",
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
                                .pointerHoverIcon(PointerIcon.Hand)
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
                                                text = if (isRecommended) "${tier.ramBadge} \u2605" else tier.ramBadge,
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
                                            modifier = Modifier
                                                .size(32.dp)
                                                .pointerHoverIcon(PointerIcon.Hand)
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
                                .pointerHoverIcon(PointerIcon.Hand)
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
                                .pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Text(
                                text = "Separate 4 Stems (Vocals \u2022 Drums \u2022 Bass \u2022 Music)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                is StemSeparationState.DownloadingModel -> {
                    StemProgressCard(
                        headline = "Downloading ${s.tier.title}...",
                        detail = "${(s.progress * 100).toInt()}% \u2022 ~${s.tier.approxSizeMb} MB (Saved offline)",
                        progress = s.progress,
                        onCancel = { viewModel.cancelSeparation(context) }
                    )
                }

                is StemSeparationState.Decoding -> {
                    StemProgressCard(
                        headline = "Decoding audio stream...",
                        detail = "${(s.progress * 100).toInt()}% \u2022 Preparing 44.1 kHz stereo PCM",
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
                        detail = "${(s.progress * 100).toInt()}% \u2022 Zero-drift WAV sync ready",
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
                                modifier = Modifier
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { viewModel.applyPreset(preset) }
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
                            onToggleSolo = { viewModel.toggleSolo(stem) },
                            onExport = {
                                viewModel.exportStemToMusic(s.track.trackId, s.track.title, stem) { res ->
                                    res.onSuccess { savedPath ->
                                        exportStatus = true to savedPath
                                    }.onFailure { err ->
                                        exportStatus = false to (err.message ?: "Export failed")
                                    }
                                }
                            }
                        )
                    }

                    exportStatus?.let { (ok, message) ->
                        Surface(
                            shape = themeShape(12.dp),
                            color = if (ok) MyPlayerAccentGreen.copy(alpha = 0.12f) else Color(0xFFD32F2F).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, if (ok) MyPlayerAccentGreen.copy(alpha = 0.5f) else Color(0xFFD32F2F)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (ok) "Saved WAV: $message" else "Export failed: $message",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (ok) MyPlayerTextPrimary else Color(0xFFFF6B6B),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (ok) {
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                val folder = File(message).parentFile
                                                if (folder != null && folder.exists() && Desktop.isDesktopSupported()) {
                                                    Desktop.getDesktop().open(folder)
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.FolderOpen,
                                            contentDescription = "Open Export Folder",
                                            tint = MyPlayerAccentGreen,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Open", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MyPlayerAccentGreen)
                                    }
                                }
                            }
                        }
                    }

                    // 3D / 8D Binaural Spatial Audio Card (3D Sims Interactive Stage + Auto 8D Modes)
                    StemSpatial8dCard(
                        config = spatialConfig,
                        telemetry = spatialTelemetry,
                        mixState = mixState,
                        onToggleEnabled = { viewModel.setSpatial8dEnabled(it) },
                        onSelectMode = { viewModel.setSpatial8dMode(it) },
                        onSpeedChange = { viewModel.setSpatial8dSpeed(it) },
                        onDepthChange = { viewModel.setSpatial8dDepth(it) },
                        onRoomChange = { viewModel.setSpatial8dRoomAmbience(it) },
                        onMoveStem = { stem, point -> viewModel.captureAndMoveStem(stem, point) },
                        onResetManualPositions = { viewModel.resetManualSpatialPositions() },
                        onSaveRecordedGesture = { stem, gesture -> viewModel.setStemRecordedGesture(stem, gesture) },
                        onUpdateGestureSettings = { stem, loopMode, speed ->
                            viewModel.updateStemGestureSettings(stem, loopMode, speed)
                        },
                        onClearRecordedGesture = { stem -> viewModel.clearStemRecordedGesture(stem) },
                        gesturePresets = gesturePresets,
                        onSaveGesturePreset = { name -> viewModel.saveCurrentAsGesturePreset(name) },
                        onApplyGesturePreset = { preset -> viewModel.applyGesturePreset(preset) },
                        onDeleteGesturePreset = { presetId -> viewModel.deleteGesturePreset(presetId) },
                        onUpdateManualPath = { stem, path -> viewModel.setStemManualPath(stem, path) },
                        onResetManualPaths = { viewModel.resetManualSpatialPaths() },
                        onToggleSwapLeftRight = { viewModel.setSpatial8dSwapLeftRight(it) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            onClick = { viewModel.togglePlayPause() },
                            shape = themeCircleOrSquare(),
                            color = MyPlayerAccentGreen,
                            modifier = Modifier
                                .size(46.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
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
private fun StemSpatial8dCard(
    config: StemSpatial8dConfig,
    telemetry: StemSpatialTelemetry,
    mixState: StemMixState,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectMode: (StemSpatialMotionMode) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onDepthChange: (Float) -> Unit,
    onRoomChange: (Float) -> Unit,
    onMoveStem: (StemType, StemSpatialPoint) -> Unit,
    onResetManualPositions: () -> Unit,
    onSaveRecordedGesture: (StemType, StemRecordedGesture) -> Unit,
    onUpdateGestureSettings: (StemType, StemGestureLoopMode?, Float?) -> Unit,
    onClearRecordedGesture: (StemType) -> Unit,
    gesturePresets: List<StemGesturePreset>,
    onSaveGesturePreset: (String) -> Unit,
    onApplyGesturePreset: (StemGesturePreset) -> Unit,
    onDeleteGesturePreset: (String) -> Unit,
    onUpdateManualPath: (StemType, StemManualPath) -> Unit,
    onResetManualPaths: () -> Unit,
    onToggleSwapLeftRight: (Boolean) -> Unit
) {
    var selectedStem by remember { mutableStateOf(StemType.VOCALS) }
    var isRecordingPath by remember { mutableStateOf(false) }
    var dragAxisMode by remember { mutableStateOf(StemDragAxisMode.FLAT_XZ) }
    var liveRecordingBuffer by remember { mutableStateOf<List<StemPathKeyframe>>(emptyList()) }

    Surface(
        shape = themeShape(16.dp),
        color = if (config.enabled) MyPlayerAccentGreen.copy(alpha = 0.10f) else MyPlayerSurfaceHigh,
        border = BorderStroke(
            width = if (config.enabled) 1.5.dp else 1.dp,
            color = if (config.enabled) MyPlayerAccentGreen else MyPlayerCardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                            .size(34.dp)
                            .clip(themeCircleOrSquare())
                            .background(
                                if (config.enabled) MyPlayerAccentGreen.copy(alpha = 0.24f)
                                else MyPlayerSurface
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = "3D / 8D Spatial Audio",
                            tint = if (config.enabled) MyPlayerAccentGreen else MyPlayerTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "3D / 8D Spatial Stage",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = MyPlayerTextPrimary
                            )
                            if (config.enabled) {
                                Surface(
                                    shape = themeShape(6.dp),
                                    color = MyPlayerAccentGreen
                                ) {
                                    Text(
                                        text = telemetry.directionLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = contrastInkFor(MyPlayerAccentGreen),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Drag Vocals, Drums, Bass & Music in 3D \u2022 Best on IEMs/Earbuds",
                            fontSize = 11.sp,
                            color = MyPlayerTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = contrastInkFor(MyPlayerAccentGreen),
                        checkedTrackColor = MyPlayerAccentGreen,
                        uncheckedThumbColor = MyPlayerTextSecondary,
                        uncheckedTrackColor = MyPlayerSurface
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                )
            }

            if (config.enabled) {
                if (config.mode == StemSpatialMotionMode.MANUAL_CUSTOM) {
                    // Classic 2D Head-Stage Radar with dashed From -> To path preview for Manual 8D
                    StemSpatialRadarView(
                        config = config,
                        telemetry = telemetry,
                        mixState = mixState
                    )
                } else {
                    // Interactive 3D Sims-style Stage Room — drag or teach custom 3D paths with pointer
                    StemSpatial3dRoom(
                        config = config,
                        telemetry = telemetry,
                        mixState = mixState,
                        selectedStem = selectedStem,
                        onSelectStem = { selectedStem = it },
                        onMoveStem = onMoveStem,
                        onResetAll = {
                            isRecordingPath = false
                            liveRecordingBuffer = emptyList()
                            onResetManualPositions()
                        },
                        isRecordingPath = isRecordingPath && config.mode == StemSpatialMotionMode.MANUAL_3D,
                        dragAxisMode = dragAxisMode,
                        liveRecordingPoints = liveRecordingBuffer.map { StemSpatialPoint(it.x, it.y, it.z) },
                        onGestureStrokeStart = { stem ->
                            selectedStem = stem
                            liveRecordingBuffer = emptyList()
                        },
                        onGestureStrokePoint = { _, pt ->
                            val now = System.nanoTime() / 1_000_000L
                            val last = liveRecordingBuffer.lastOrNull()
                            if (last == null || now - last.timeMs >= 16L) {
                                liveRecordingBuffer = liveRecordingBuffer + StemPathKeyframe(
                                    timeMs = now,
                                    x = pt.x,
                                    y = pt.y,
                                    z = pt.z
                                )
                            }
                        },
                        onGestureStrokeEnd = { stem ->
                            val existing = config.recordedGestureFor(stem)
                            val recorded = StemRecordedGesture.fromRawSamples(
                                raw = liveRecordingBuffer,
                                loopMode = existing?.loopMode ?: StemGestureLoopMode.PING_PONG,
                                speedMultiplier = existing?.speedMultiplier ?: 1.0f
                            )
                            if (recorded != null) {
                                onSaveRecordedGesture(stem, recorded)
                            }
                            isRecordingPath = false
                            liveRecordingBuffer = emptyList()
                        }
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StemSpatialMotionMode.entries) { mode ->
                        val selected = config.mode == mode
                        Surface(
                            shape = themeShape(14.dp),
                            color = if (selected) MyPlayerAccentGreen else MyPlayerSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MyPlayerAccentGreen else MyPlayerCardBorder
                            ),
                            modifier = Modifier
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { onSelectMode(mode) }
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) contrastInkFor(MyPlayerAccentGreen) else MyPlayerTextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Text(
                    text = config.mode.description,
                    fontSize = 11.sp,
                    color = MyPlayerTextSecondary
                )

                // Manual 3D Per-Stem Controls + Teach Gesture Path + Saved Presets
                if (config.mode == StemSpatialMotionMode.MANUAL_3D) {
                    StemManual3dControlPanel(
                        config = config,
                        selectedStem = selectedStem,
                        isRecordingPath = isRecordingPath,
                        dragAxisMode = dragAxisMode,
                        gesturePresets = gesturePresets,
                        onSelectStem = { stem ->
                            selectedStem = stem
                            if (isRecordingPath) {
                                liveRecordingBuffer = emptyList()
                            }
                        },
                        onToggleRecordPath = {
                            isRecordingPath = !isRecordingPath
                            liveRecordingBuffer = emptyList()
                        },
                        onSelectDragAxisMode = { dragAxisMode = it },
                        onUpdateGestureSettings = onUpdateGestureSettings,
                        onClearRecordedGesture = { stem ->
                            isRecordingPath = false
                            liveRecordingBuffer = emptyList()
                            onClearRecordedGesture(stem)
                        },
                        onSaveGesturePreset = onSaveGesturePreset,
                        onApplyGesturePreset = { preset ->
                            isRecordingPath = false
                            liveRecordingBuffer = emptyList()
                            onApplyGesturePreset(preset)
                        },
                        onDeleteGesturePreset = onDeleteGesturePreset,
                        onMoveStem = onMoveStem,
                        onResetAll = {
                            isRecordingPath = false
                            liveRecordingBuffer = emptyList()
                            onResetManualPositions()
                        },
                        onToggleSwapLeftRight = onToggleSwapLeftRight
                    )
                }

                // Classic Manual 8D Per-Stem Path Designer (From -> To, Fixed, Orbit, Height & Speed)
                if (config.mode == StemSpatialMotionMode.MANUAL_CUSTOM) {
                    StemManualSpatialEditor(
                        config = config,
                        onUpdateManualPath = onUpdateManualPath,
                        onResetManualPaths = onResetManualPaths,
                        onToggleSwapLeftRight = onToggleSwapLeftRight
                    )
                }

                // Orbit Speed Slider (only needed when stems move automatically or along Manual 8D paths)
                if (config.mode != StemSpatialMotionMode.MANUAL_3D) {
                    SpatialSliderRow(
                        label = "Orbit Speed",
                        valueLabel = String.format("%.2f Hz", config.speedHz),
                        value = config.speedHz,
                        valueRange = 0.04f..0.45f,
                        onValueChange = onSpeedChange
                    )
                }

                SpatialSliderRow(
                    label = "3D Depth (L/R \u2022 F/B \u2022 Overhead)",
                    valueLabel = "${(config.depth * 100).roundToInt()}%",
                    value = config.depth,
                    valueRange = 0.10f..1.0f,
                    onValueChange = onDepthChange
                )

                SpatialSliderRow(
                    label = "IEM Room Space",
                    valueLabel = "${(config.roomAmbience * 100).roundToInt()}%",
                    value = config.roomAmbience,
                    valueRange = 0f..1.0f,
                    onValueChange = onRoomChange
                )
            }
        }
    }
}

@Composable
private fun StemManualSpatialEditor(
    config: StemSpatial8dConfig,
    onUpdateManualPath: (StemType, StemManualPath) -> Unit,
    onResetManualPaths: () -> Unit,
    onToggleSwapLeftRight: (Boolean) -> Unit
) {
    var selectedStem by remember { mutableStateOf(StemType.DRUMS) }
    val activePath = config.manualPathFor(selectedStem)
    val stemAccent = Color(selectedStem.accentHex)
    val needsToAnchor = activePath.style == StemManualMotionStyle.PING_PONG ||
        activePath.style == StemManualMotionStyle.OVERHEAD_SWEEP

    Surface(
        shape = themeShape(14.dp),
        color = MyPlayerSurface,
        border = BorderStroke(1.dp, MyPlayerCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Swap L/R + Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Manual Per-Stem Routing",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = themeShape(8.dp),
                        color = if (config.swapLeftRight) MyPlayerAccentGreen else MyPlayerSurfaceHigh,
                        border = BorderStroke(
                            1.dp,
                            if (config.swapLeftRight) MyPlayerAccentGreen else MyPlayerCardBorder
                        ),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onToggleSwapLeftRight(!config.swapLeftRight) }
                    ) {
                        Text(
                            text = if (config.swapLeftRight) "L\u21C4R Swapped" else "Swap L/R",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (config.swapLeftRight) contrastInkFor(MyPlayerAccentGreen) else MyPlayerTextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = themeShape(8.dp),
                        color = MyPlayerSurfaceHigh,
                        border = BorderStroke(1.dp, MyPlayerCardBorder),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onResetManualPaths() }
                    ) {
                        Text(
                            text = "Reset",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MyPlayerTextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 4 Stem Selector Tabs with live route badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StemType.ORDERED.forEach { stem ->
                    val isSelected = stem == selectedStem
                    val accent = Color(stem.accentHex)
                    val pathSummary = config.manualPathFor(stem).summaryBadge()
                    Surface(
                        shape = themeShape(10.dp),
                        color = if (isSelected) accent.copy(alpha = 0.22f) else MyPlayerSurfaceHigh,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) accent else MyPlayerCardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { selectedStem = stem }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(themeCircleOrSquare())
                                        .background(accent)
                                )
                                Text(
                                    text = stem.shortLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isSelected) accent else MyPlayerTextPrimary,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = pathSummary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MyPlayerTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Motion Style chips for selected stem
            Text(
                text = "${selectedStem.label} Motion",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = stemAccent
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(StemManualMotionStyle.entries) { style ->
                    val selected = activePath.style == style
                    Surface(
                        shape = themeShape(10.dp),
                        color = if (selected) stemAccent else MyPlayerSurfaceHigh,
                        border = BorderStroke(1.dp, if (selected) stemAccent else MyPlayerCardBorder),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                onUpdateManualPath(selectedStem, activePath.copy(style = style))
                            }
                    ) {
                        Text(
                            text = style.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) contrastInkFor(stemAccent) else MyPlayerTextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // From (Start / Spot) Anchor selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (activePath.style) {
                        StemManualMotionStyle.FIXED -> "Position (Fixed)"
                        StemManualMotionStyle.ORBIT_CW, StemManualMotionStyle.ORBIT_CCW -> "Start Position"
                        else -> "From: ${activePath.fromAnchor.label}"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MyPlayerTextSecondary
                )
                if (needsToAnchor) {
                    Surface(
                        shape = themeShape(8.dp),
                        color = stemAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, stemAccent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                onUpdateManualPath(
                                    selectedStem,
                                    activePath.copy(
                                        fromAnchor = activePath.toAnchor,
                                        toAnchor = activePath.fromAnchor
                                    )
                                )
                            }
                    ) {
                        Text(
                            text = "Swap \u21C4",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = stemAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(StemSpatialAnchor.entries) { anchor ->
                    val selected = activePath.fromAnchor == anchor
                    Surface(
                        shape = themeShape(10.dp),
                        color = if (selected) stemAccent else MyPlayerSurfaceHigh,
                        border = BorderStroke(1.dp, if (selected) stemAccent else MyPlayerCardBorder),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                onUpdateManualPath(selectedStem, activePath.copy(fromAnchor = anchor))
                            }
                    ) {
                        Text(
                            text = anchor.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) contrastInkFor(stemAccent) else MyPlayerTextPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // To (End) Anchor selector (for From <-> To and Overhead Arc)
            if (needsToAnchor) {
                Text(
                    text = "To: ${activePath.toAnchor.label}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MyPlayerTextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(StemSpatialAnchor.entries) { anchor ->
                        val selected = activePath.toAnchor == anchor
                        Surface(
                            shape = themeShape(10.dp),
                            color = if (selected) stemAccent else MyPlayerSurfaceHigh,
                            border = BorderStroke(1.dp, if (selected) stemAccent else MyPlayerCardBorder),
                            modifier = Modifier
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable {
                                    onUpdateManualPath(selectedStem, activePath.copy(toAnchor = anchor))
                                }
                        ) {
                            Text(
                                text = anchor.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) contrastInkFor(stemAccent) else MyPlayerTextPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Per-stem Overhead Height slider
            SpatialSliderRow(
                label = "${selectedStem.label} Height (Overhead)",
                valueLabel = "${(activePath.elevation * 100).roundToInt()}%",
                value = activePath.elevation,
                valueRange = 0f..1.0f,
                onValueChange = { elev ->
                    onUpdateManualPath(selectedStem, activePath.copy(elevation = elev))
                }
            )

            // Per-stem Speed multiplier slider (hidden when Fixed)
            if (activePath.style != StemManualMotionStyle.FIXED) {
                SpatialSliderRow(
                    label = "${selectedStem.label} Speed",
                    valueLabel = String.format("%.2fx", activePath.speedMultiplier),
                    value = activePath.speedMultiplier,
                    valueRange = 0.25f..2.5f,
                    onValueChange = { mult ->
                        onUpdateManualPath(selectedStem, activePath.copy(speedMultiplier = mult))
                    }
                )
            }
        }
    }
}

@Composable
private fun StemSpatialRadarView(
    config: StemSpatial8dConfig,
    telemetry: StemSpatialTelemetry,
    mixState: StemMixState
) {
    val ringColor = MyPlayerCardBorder
    val accentColor = MyPlayerAccentGreen
    val headColor = MyPlayerTextPrimary

    Surface(
        shape = themeShape(14.dp),
        color = MyPlayerSurface,
        border = BorderStroke(1.dp, MyPlayerCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val maxR = min(size.width, size.height) * 0.42f

                    drawCircle(
                        color = ringColor.copy(alpha = 0.65f),
                        radius = maxR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.5f)
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.30f),
                        radius = maxR * 0.52f,
                        center = Offset(cx, cy),
                        style = Stroke(
                            width = 1.2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    )
                    drawLine(
                        color = ringColor.copy(alpha = 0.35f),
                        start = Offset(cx - maxR, cy),
                        end = Offset(cx + maxR, cy),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = ringColor.copy(alpha = 0.35f),
                        start = Offset(cx, cy - maxR),
                        end = Offset(cx, cy + maxR),
                        strokeWidth = 1f
                    )

                    drawCircle(
                        color = headColor.copy(alpha = 0.22f),
                        radius = 11f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = headColor.copy(alpha = 0.85f),
                        radius = 11f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.8f)
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 3.2f,
                        center = Offset(cx, cy - 13f)
                    )

                    // In Manual 8D mode, draw dashed From -> To path lines for each active stem
                    if (config.mode == StemSpatialMotionMode.MANUAL_CUSTOM) {
                        for (stem in StemType.ORDERED) {
                            if (mixState.effectiveGain(stem) <= 0.01f) continue
                            val path = config.manualPathFor(stem)
                            if (path.style == StemManualMotionStyle.PING_PONG ||
                                path.style == StemManualMotionStyle.OVERHEAD_SWEEP
                            ) {
                                val p1 = path.fromAnchor.point
                                val p2 = path.toAnchor.point
                                val startOff = Offset(cx + p1.x * maxR * 0.92f, cy - p1.z * maxR * 0.92f)
                                val endOff = Offset(cx + p2.x * maxR * 0.92f, cy - p2.z * maxR * 0.92f)
                                val stemColor = Color(stem.accentHex)
                                drawLine(
                                    color = stemColor.copy(alpha = 0.45f),
                                    start = startOff,
                                    end = endOff,
                                    strokeWidth = 2.0f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                                )
                                drawCircle(
                                    color = stemColor.copy(alpha = 0.55f),
                                    radius = 3.2f,
                                    center = startOff
                                )
                                drawCircle(
                                    color = stemColor.copy(alpha = 0.55f),
                                    radius = 3.2f,
                                    center = endOff
                                )
                            }
                        }
                    }

                    for (stem in StemType.ORDERED) {
                        if (mixState.effectiveGain(stem) <= 0.01f) continue
                        val pt = telemetry.positions[stem] ?: continue
                        val px = cx + pt.x * maxR * 0.92f
                        val py = cy - pt.z * maxR * 0.92f
                        val stemColor = Color(stem.accentHex)
                        val elevBoost = pt.y.coerceIn(0f, 1f)
                        val orbRadius = 6.5f + elevBoost * 4.5f

                        drawCircle(
                            color = stemColor.copy(alpha = 0.22f + elevBoost * 0.28f),
                            radius = orbRadius + 5f + elevBoost * 5f,
                            center = Offset(px, py)
                        )
                        drawCircle(
                            color = stemColor,
                            radius = orbRadius,
                            center = Offset(px, py)
                        )
                        if (elevBoost > 0.35f) {
                            drawCircle(
                                color = Color.White.copy(alpha = elevBoost * 0.85f),
                                radius = orbRadius + 2.5f,
                                center = Offset(px, py),
                                style = Stroke(width = 1.4f)
                            )
                        }
                    }
                }

                Text(
                    text = "FRONT",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MyPlayerTextSecondary,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                Text(
                    text = "BACK",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MyPlayerTextSecondary,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
                Text(
                    text = "L",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextSecondary,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 6.dp)
                )
                Text(
                    text = "R",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextSecondary,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StemType.ORDERED.forEach { stem ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(themeCircleOrSquare())
                                    .background(Color(stem.accentHex))
                            )
                            Text(
                                text = stem.shortLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MyPlayerTextSecondary
                            )
                        }
                    }
                }
                Text(
                    text = "Glow = Overhead",
                    fontSize = 10.sp,
                    color = MyPlayerTextSecondary
                )
            }
        }
    }
}

@Composable
private fun StemManual3dControlPanel(
    config: StemSpatial8dConfig,
    selectedStem: StemType,
    isRecordingPath: Boolean,
    dragAxisMode: StemDragAxisMode,
    gesturePresets: List<StemGesturePreset>,
    onSelectStem: (StemType) -> Unit,
    onToggleRecordPath: () -> Unit,
    onSelectDragAxisMode: (StemDragAxisMode) -> Unit,
    onUpdateGestureSettings: (StemType, StemGestureLoopMode?, Float?) -> Unit,
    onClearRecordedGesture: (StemType) -> Unit,
    onSaveGesturePreset: (String) -> Unit,
    onApplyGesturePreset: (StemGesturePreset) -> Unit,
    onDeleteGesturePreset: (String) -> Unit,
    onMoveStem: (StemType, StemSpatialPoint) -> Unit,
    onResetAll: () -> Unit,
    onToggleSwapLeftRight: (Boolean) -> Unit
) {
    val activePoint = config.manualPositionFor(selectedStem)
    val activeGesture = config.recordedGestureFor(selectedStem)
    val stemAccent = Color(selectedStem.accentHex)
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetNameDraft by remember { mutableStateOf("") }

    val quickSpots = remember {
        listOf(
            "Front" to StemSpatialPoint(0f, 0.20f, 0.85f),
            "Left" to StemSpatialPoint(-0.90f, 0.15f, 0f),
            "Right" to StemSpatialPoint(0.90f, 0.15f, 0f),
            "Back" to StemSpatialPoint(0f, 0.15f, -0.85f),
            "Overhead" to StemSpatialPoint(0f, 0.95f, 0.05f),
            "Center" to StemSpatialPoint(0f, 0.10f, 0.15f)
        )
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = MyPlayerSurfaceHigh,
            title = {
                Text(
                    text = "Save Custom 3D Preset",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Saves all 4 stems' static spots and recorded gesture loops so you can replay them on any track.",
                        fontSize = 12.sp,
                        color = MyPlayerTextSecondary
                    )
                    OutlinedTextField(
                        value = presetNameDraft,
                        onValueChange = { presetNameDraft = it.take(32) },
                        singleLine = true,
                        placeholder = { Text("e.g. Vocal L-R + Drum Bounce", fontSize = 12.sp) }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveGesturePreset(presetNameDraft.ifBlank { "Custom 3D" })
                        presetNameDraft = ""
                        showSavePresetDialog = false
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Text("Save", color = MyPlayerAccentGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSavePresetDialog = false },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Text("Cancel", color = MyPlayerTextSecondary)
                }
            }
        )
    }

    Surface(
        shape = themeShape(14.dp),
        color = MyPlayerSurface,
        border = BorderStroke(1.dp, MyPlayerCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Manual 3D Position & Motion",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = themeShape(8.dp),
                        color = if (config.swapLeftRight) MyPlayerAccentGreen else MyPlayerSurfaceHigh,
                        border = BorderStroke(
                            1.dp,
                            if (config.swapLeftRight) MyPlayerAccentGreen else MyPlayerCardBorder
                        ),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onToggleSwapLeftRight(!config.swapLeftRight) }
                    ) {
                        Text(
                            text = if (config.swapLeftRight) "L\u21C4R Swapped" else "Swap L/R",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (config.swapLeftRight) contrastInkFor(MyPlayerAccentGreen) else MyPlayerTextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = themeShape(8.dp),
                        color = MyPlayerSurfaceHigh,
                        border = BorderStroke(1.dp, MyPlayerCardBorder),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onResetAll() }
                    ) {
                        Text(
                            text = "Reset",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MyPlayerTextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 4 Stem Selector Pills showing live direction or recorded loop badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StemType.ORDERED.forEach { stem ->
                    val isSelected = stem == selectedStem
                    val accent = Color(stem.accentHex)
                    val gesture = config.recordedGestureFor(stem)
                    val spotBadge = gesture?.summaryBadge() ?: config.manualPositionFor(stem).shortDirectionBadge()
                    Surface(
                        shape = themeShape(10.dp),
                        color = if (isSelected) accent.copy(alpha = 0.22f) else MyPlayerSurfaceHigh,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) accent else MyPlayerCardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onSelectStem(stem) }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(themeCircleOrSquare())
                                        .background(accent)
                                )
                                Text(
                                    text = stem.shortLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isSelected) accent else MyPlayerTextPrimary,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = spotBadge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (gesture != null) MyPlayerAccentGreen else MyPlayerTextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Teach / Record Gesture Path Controls
            Surface(
                shape = themeShape(12.dp),
                color = MyPlayerSurfaceHigh,
                border = BorderStroke(
                    1.dp,
                    if (isRecordingPath) Color(0xFFEF4444) else MyPlayerCardBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Teach ${selectedStem.label} Path",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = stemAccent
                        )
                        // 1-Finger Drag Axis Toggle (Flat L-R/F-B vs Up-Down)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            StemDragAxisMode.entries.forEach { axis ->
                                val active = dragAxisMode == axis
                                Surface(
                                    shape = themeShape(8.dp),
                                    color = if (active) MyPlayerAccentGreen else MyPlayerSurface,
                                    border = BorderStroke(1.dp, if (active) MyPlayerAccentGreen else MyPlayerCardBorder),
                                    modifier = Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onSelectDragAxisMode(axis) }
                                ) {
                                    Text(
                                        text = if (axis == StemDragAxisMode.FLAT_XZ) "Flat L-R" else "Up \u2195 Down",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) contrastInkFor(MyPlayerAccentGreen) else MyPlayerTextSecondary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Record / Cancel button
                        Surface(
                            shape = themeShape(10.dp),
                            color = if (isRecordingPath) Color(0xFFEF4444) else stemAccent.copy(alpha = 0.20f),
                            border = BorderStroke(
                                1.dp,
                                if (isRecordingPath) Color(0xFFEF4444) else stemAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { onToggleRecordPath() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(themeCircleOrSquare())
                                        .background(if (isRecordingPath) Color.White else Color(0xFFEF4444))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isRecordingPath) "Drawing... (Click Cancel)" else if (activeGesture != null) "Re-Record Path" else "Record Path",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isRecordingPath) Color.White else MyPlayerTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (activeGesture != null) {
                            Surface(
                                shape = themeShape(10.dp),
                                color = MyPlayerSurface,
                                border = BorderStroke(1.dp, MyPlayerCardBorder),
                                modifier = Modifier
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { onClearRecordedGesture(selectedStem) }
                            ) {
                                Text(
                                    text = "Clear",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MyPlayerTextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    if (activeGesture != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val secText = String.format("%.1fs path", activeGesture.durationMs / 1000f)
                            Text(
                                text = "Looping \u2022 $secText",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MyPlayerAccentGreen
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                StemGestureLoopMode.entries.forEach { loopMode ->
                                    val selected = activeGesture.loopMode == loopMode
                                    Surface(
                                        shape = themeShape(8.dp),
                                        color = if (selected) stemAccent else MyPlayerSurface,
                                        border = BorderStroke(1.dp, if (selected) stemAccent else MyPlayerCardBorder),
                                        modifier = Modifier
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable {
                                                onUpdateGestureSettings(selectedStem, loopMode, null)
                                            }
                                    ) {
                                        Text(
                                            text = loopMode.label,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) contrastInkFor(stemAccent) else MyPlayerTextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        SpatialSliderRow(
                            label = "${selectedStem.label} Path Speed",
                            valueLabel = String.format("%.2fx", activeGesture.speedMultiplier),
                            value = activeGesture.speedMultiplier,
                            valueRange = 0.25f..2.5f,
                            onValueChange = { speed ->
                                onUpdateGestureSettings(selectedStem, null, speed)
                            }
                        )
                    }
                }
            }

            // Height (Overhead) Slider for the selected stem
            SpatialSliderRow(
                label = "${selectedStem.label} Height (Overhead)",
                valueLabel = "${(activePoint.y * 100).roundToInt()}%",
                value = activePoint.y,
                valueRange = 0f..1.0f,
                onValueChange = { elev ->
                    onMoveStem(selectedStem, activePoint.copy(y = elev))
                }
            )

            // Quick Snap Spot chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(quickSpots) { (label, targetPoint) ->
                    Surface(
                        shape = themeShape(10.dp),
                        color = MyPlayerSurfaceHigh,
                        border = BorderStroke(1.dp, stemAccent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onMoveStem(selectedStem, targetPoint) }
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MyPlayerTextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Saved Custom 3D Gesture Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved 3D Presets",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MyPlayerTextSecondary
                )
                Surface(
                    shape = themeShape(8.dp),
                    color = MyPlayerAccentGreen.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MyPlayerAccentGreen.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { showSavePresetDialog = true }
                ) {
                    Text(
                        text = "+ Save Preset",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MyPlayerAccentGreen,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            if (gesturePresets.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(gesturePresets, key = { it.id }) { preset ->
                        Surface(
                            shape = themeShape(10.dp),
                            color = MyPlayerSurfaceHigh,
                            border = BorderStroke(1.dp, MyPlayerCardBorder),
                            modifier = Modifier
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { onApplyGesturePreset(preset) }
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = preset.name,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MyPlayerTextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = "\u00D7",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MyPlayerTextSecondary,
                                    modifier = Modifier
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onDeleteGesturePreset(preset.id) }
                                        .padding(horizontal = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MyPlayerTextPrimary
            )
            Text(
                text = valueLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MyPlayerAccentGreen
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MyPlayerAccentGreen,
                activeTrackColor = MyPlayerAccentGreen
            )
        )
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
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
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
    onToggleSolo: () -> Unit,
    onExport: () -> Unit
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = themeShape(8.dp),
                        color = MyPlayerSurface,
                        border = BorderStroke(1.dp, MyPlayerCardBorder),
                        modifier = Modifier
                            .size(width = 28.dp, height = 26.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(onClick = onExport)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Export ${stem.label} WAV",
                                tint = MyPlayerTextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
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
            .pointerHoverIcon(PointerIcon.Hand)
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

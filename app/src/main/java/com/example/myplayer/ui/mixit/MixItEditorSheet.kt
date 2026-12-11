package com.example.myplayer.ui.mixit

import com.example.myplayer.ui.theme.*
import com.example.myplayer.ui.theme.themeShape
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.brutalistShadow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.data.local.entity.PlaylistTransitionEntity
import com.example.myplayer.data.repository.PlayableSong
import com.example.myplayer.mixit.MixItBeatMatchMode
import com.example.myplayer.mixit.MixItEffect
import com.example.myplayer.mixit.MixItLimits
import com.example.myplayer.mixit.MixItPlanner
import com.example.myplayer.mixit.MixItPreset
import com.example.myplayer.playback.automix.TrackAnalysis
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val MixGold = Color(0xFFFFC145)
private val MixCyan = Color(0xFF43D8EE)
private val SheetBg = Color(0xFF121319)
private val DeckBg = Color(0xFF1A1C25)

/** Status banner displayed on a playlist when Mix It mode is active. */
@Composable
fun MixItActiveBanner(
    customCount: Int,
    onToggleEditMode: () -> Unit,
    isEditingTransitions: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = themeShape(14.dp),
        color = MixGold.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, MixGold.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleEditMode)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Icon(Icons.Filled.Tune, contentDescription = null, tint = MixGold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isEditingTransitions) "Mix It Editor Active" else "Mix It DJ Mode On",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MixGold
                )
                Text(
                    text = if (customCount > 0) "$customCount custom transition(s) • AutoMix fills others"
                    else "Click any song connector to craft custom cue points & FX",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = if (isEditingTransitions) "Done" else "Edit Pairs",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MixGold
            )
        }
    }
}

/** Inline connector row shown between consecutive tracks in Mix It edit mode. */
@Composable
fun MixItTransitionConnectorRow(
    transition: PlaylistTransitionEntity?,
    outBpm: Int?,
    inBpm: Int?,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCustom = transition != null
    val label = remember(transition) {
        if (transition != null) MixItPlanner.displayLabel(transition) else "AutoMix Pro"
    }
    val cueSummary = remember(transition) {
        transition?.let { "${formatClock(it.outStartMs)} → ${formatClock(it.inStartMs)}" }
    }
    val bpmSummary = remember(outBpm, inBpm) {
        when {
            outBpm != null && inBpm != null -> "$outBpm → $inBpm BPM"
            outBpm != null -> "$outBpm BPM"
            inBpm != null -> "$inBpm BPM"
            else -> null
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 6.dp, top = 2.dp, bottom = 6.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    Modifier
                        .size(if (isCustom) 7.dp else 5.dp)
                        .clip(themeCircleOrSquare())
                        .background(if (isCustom) MixGold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isCustom) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCustom) MixGold else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                cueSummary?.let {
                    Text(
                        text = it,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
                bpmSummary?.let {
                    Text(
                        text = it,
                        fontSize = 10.sp,
                        color = MixCyan.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(end = 10.dp)
                    .height(1.dp)
                    .background(
                        if (isCustom) MixGold.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(28.dp)
                .clip(themeCircleOrSquare())
                .background(if (isCustom) MixGold.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    width = 1.dp,
                    color = if (isCustom) MixGold.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
                    shape = themeCircleOrSquare()
                )
                .clickable(onClick = onEditClick)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = if (isCustom) "Edit" else "Mix Pair",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCustom) MixGold else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

/**
 * Interactive Modal Bottom Sheet for hand-crafting a per-pair DJ transition on Desktop:
 * - Live dual 32 Hz bar waveforms + custom fade envelope curves
 * - Cue out / cue in / duration / beat-nudge controls
 * - Quick presets, per-deck FX (Echo, Reverb, HPF, LPF, Spinback, TapeStop, LoopRoll, Orbit...)
 * - Beat-match modes, Bass Swap toggle, and Voice / Bass / Instrument stem isolation sliders
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixItEditorSheet(
    playlistId: Long,
    outSong: PlayableSong,
    inSong: PlayableSong,
    existing: PlaylistTransitionEntity?,
    outAnalysis: TrackAnalysis?,
    inAnalysis: TrackAnalysis?,
    isAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onSave: (PlaylistTransitionEntity) -> Unit,
    onReset: () -> Unit,
) {
    val outDurationMs = (outSong.durationMs.takeIf { it > 0L } ?: outAnalysis?.analyzedMs ?: 180_000L).coerceAtLeast(15_000L)
    val inDurationMs = (inSong.durationMs.takeIf { it > 0L } ?: inAnalysis?.analyzedMs ?: 180_000L).coerceAtLeast(15_000L)

    var draft by remember(existing, outAnalysis, inAnalysis) {
        mutableStateOf(
            existing ?: MixItPlanner.defaultDraft(
                playlistId = playlistId,
                fromSongId = outSong.id,
                toSongId = inSong.id,
                outDurationMs = outDurationMs,
                inDurationMs = inDurationMs,
                outAnalysis = outAnalysis,
                inAnalysis = inAnalysis,
            )
        )
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Presets&FX, 1=Curves&Stems, 2=Beat&Timing

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SheetBg,
        contentColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MIX IT TRANSITION", fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, color = MixGold)
                    Text(
                        "${outSong.title}  →  ${inSong.title}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (existing != null) {
                    TextButton(onClick = { onReset(); onDismiss() }) {
                        Text("Reset", color = Color(0xFFFF7B7B))
                    }
                }
                Button(
                    onClick = { onSave(draft.copy(updatedAt = System.currentTimeMillis())); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = MixGold, contentColor = Color.Black),
                    shape = themeShape(20.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }

            if (isAnalyzing) {
                LinearProgressIndicator(
                    color = MixGold,
                    trackColor = Color.White.copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }

            // Dual 32 Hz Waveform & Visual Curve Canvas
            MixItWaveformCanvas(
                draft = draft,
                outDurationMs = outDurationMs,
                inDurationMs = inDurationMs,
                outAnalysis = outAnalysis,
                inAnalysis = inAnalysis,
            )

            // Cue Points & Transition Length Sliders
            Surface(
                shape = themeShape(14.dp),
                color = DeckBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CueSliderRow(
                        label = "Song 1 Out Cue",
                        valueText = formatClock(draft.outStartMs),
                        value = draft.outStartMs.toFloat(),
                        range = 0f..(outDurationMs - MixItLimits.MinDurationMs).coerceAtLeast(1_000L).toFloat(),
                        tint = MixGold,
                        onValueChange = { raw ->
                            val snapped = if (draft.snapToBeat) {
                                MixItPlanner.snapToNearestBeat(raw.toLong(), outAnalysis)
                            } else raw.toLong()
                            draft = draft.copy(outStartMs = snapped.coerceIn(0L, (outDurationMs - MixItLimits.MinDurationMs).coerceAtLeast(0L)))
                        }
                    )
                    CueSliderRow(
                        label = "Song 2 Entry Cue",
                        valueText = formatClock(draft.inStartMs),
                        value = draft.inStartMs.toFloat(),
                        range = 0f..(inDurationMs - MixItLimits.MinDurationMs).coerceAtLeast(1_000L).toFloat(),
                        tint = MixCyan,
                        onValueChange = { raw ->
                            val snapped = if (draft.snapToBeat) {
                                MixItPlanner.snapToNearestBeat(raw.toLong(), inAnalysis)
                            } else raw.toLong()
                            draft = draft.copy(inStartMs = snapped.coerceIn(0L, (inDurationMs - MixItLimits.MinDurationMs).coerceAtLeast(0L)))
                        }
                    )
                    CueSliderRow(
                        label = "Blend Length",
                        valueText = String.format(java.util.Locale.US, "%.1fs", draft.durationMs / 1000f),
                        value = draft.durationMs.toFloat(),
                        range = MixItLimits.MinDurationMs.toFloat()..MixItLimits.MaxDurationMs.toFloat(),
                        tint = Color.White,
                        onValueChange = { raw ->
                            draft = draft.copy(durationMs = raw.toLong().coerceIn(MixItLimits.MinDurationMs, MixItLimits.MaxDurationMs))
                        }
                    )
                }
            }

            // Tabs: Presets & FX | Curves & Stems | Beat Match
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Presets & FX", "Curves & Stems", "Beat & Timing").forEachIndexed { idx, title ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(title, fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    Text("Quick DJ Presets", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.78f))
                    val beatMs = outAnalysis?.beatMs?.toDouble() ?: 500.0
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MixItPreset.entries) { preset ->
                            val isSelected = draft.presetName == preset.title
                            FilterChip(
                                selected = isSelected,
                                onClick = { draft = preset.applyTo(draft, beatMs) },
                                label = { Text(preset.title, fontSize = 12.sp) }
                            )
                        }
                    }

                    Text("Outgoing Effect (Song 1)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MixGold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MixItEffect.outgoingOptions) { fx ->
                            FilterChip(
                                selected = draft.outEffect == fx.name,
                                onClick = { draft = draft.copy(outEffect = fx.name, presetName = null) },
                                label = { Text(fx.shortLabel, fontSize = 12.sp) }
                            )
                        }
                    }

                    Text("Incoming Effect (Song 2)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MixCyan)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MixItEffect.incomingOptions) { fx ->
                            FilterChip(
                                selected = draft.inEffect == fx.name,
                                onClick = { draft = draft.copy(inEffect = fx.name, presetName = null) },
                                label = { Text(fx.shortLabel, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                1 -> {
                    Surface(shape = themeShape(14.dp), color = DeckBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Bass Swap at ${(draft.swapFrac * 100).roundToInt()}%", modifier = Modifier.weight(1f), fontSize = 13.sp)
                                Switch(checked = draft.bassSwap, onCheckedChange = { draft = draft.copy(bassSwap = it) })
                            }
                            if (draft.bassSwap) {
                                Slider(
                                    value = draft.swapFrac,
                                    onValueChange = { draft = draft.copy(swapFrac = it.coerceIn(0.15f, 0.9f)) },
                                    valueRange = 0.15f..0.9f
                                )
                            }
                            Text("Song 1 Stems (Voice / Bass / Inst)", fontSize = 12.sp, color = MixGold, fontWeight = FontWeight.SemiBold)
                            StemRow("Voice", draft.outVoiceLevel, MixGold) { draft = draft.copy(outVoiceLevel = it) }
                            StemRow("Bass", draft.outBassLevel, MixGold) { draft = draft.copy(outBassLevel = it) }
                            StemRow("Inst", draft.outInstrumentLevel, MixGold) { draft = draft.copy(outInstrumentLevel = it) }

                            Text("Song 2 Stems (Voice / Bass / Inst)", fontSize = 12.sp, color = MixCyan, fontWeight = FontWeight.SemiBold)
                            StemRow("Voice", draft.inVoiceLevel, MixCyan) { draft = draft.copy(inVoiceLevel = it) }
                            StemRow("Bass", draft.inBassLevel, MixCyan) { draft = draft.copy(inBassLevel = it) }
                            StemRow("Inst", draft.inInstrumentLevel, MixCyan) { draft = draft.copy(inInstrumentLevel = it) }
                        }
                    }
                }

                2 -> {
                    val tempoMatch = MixItPlanner.describeTempoMatch(outAnalysis, inAnalysis, MixItBeatMatchMode.fromName(draft.beatMatchMode))
                    Surface(shape = themeShape(14.dp), color = DeckBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tempoMatch.detail, fontSize = 12.sp, color = MixCyan)
                            MixItBeatMatchMode.entries.forEach { mode ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(themeShape(10.dp))
                                        .clickable { draft = draft.copy(beatMatchMode = mode.name) }
                                        .padding(vertical = 6.dp, horizontal = 4.dp)
                                ) {
                                    RadioButton(selected = draft.beatMatchMode == mode.name, onClick = { draft = draft.copy(beatMatchMode = mode.name) })
                                    Column {
                                        Text(mode.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(mode.subtitle, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Snap cues to detected beats", modifier = Modifier.weight(1f), fontSize = 13.sp)
                                Switch(checked = draft.snapToBeat, onCheckedChange = { draft = draft.copy(snapToBeat = it) })
                            }
                            CueSliderRow(
                                label = "Phase Nudge",
                                valueText = "${if (draft.beatNudgeMs >= 0) "+" else ""}${draft.beatNudgeMs} ms",
                                value = draft.beatNudgeMs.toFloat(),
                                range = -MixItLimits.MaxNudgeMs.toFloat()..MixItLimits.MaxNudgeMs.toFloat(),
                                tint = MixCyan,
                                onValueChange = { draft = draft.copy(beatNudgeMs = it.roundToInt()) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MixItWaveformCanvas(
    draft: PlaylistTransitionEntity,
    outDurationMs: Long,
    inDurationMs: Long,
    outAnalysis: TrackAnalysis?,
    inAnalysis: TrackAnalysis?,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(themeShape(16.dp))
            .background(DeckBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val midY = size.height / 2f
            drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())

            // Draw real 32 Hz bars across the transition window + lead context
            val bars = 64
            val step = size.width / bars
            val barW = (step * 0.64f).coerceAtLeast(1.5f)
            val winOutStart = draft.outStartMs
            val winInStart = draft.inStartMs

            for (i in 0 until bars) {
                val frac = i / bars.toFloat()
                val outSampleMs = (winOutStart + frac * draft.durationMs).toLong().coerceIn(0L, outDurationMs)
                val inSampleMs = (winInStart + frac * draft.durationMs).toLong().coerceIn(0L, inDurationMs)

                val outAmp = outAnalysis?.waveformAt(outSampleMs)?.coerceIn(0.08f, 1f)
                    ?: (0.28f + 0.5f * abs(sin(i * 0.35f)))
                val inAmp = inAnalysis?.waveformAt(inSampleMs)?.coerceIn(0.08f, 1f)
                    ?: (0.28f + 0.5f * abs(sin(i * 0.45f + 1.2f)))

                val outH = outAmp * (midY - 8f)
                val inH = inAmp * (midY - 8f)
                val x = i * step

                drawRoundRect(MixGold.copy(alpha = 0.45f), Offset(x, midY - outH), Size(barW, outH))
                drawRoundRect(MixCyan.copy(alpha = 0.45f), Offset(x, midY), Size(barW, inH))
            }

            // Draw fade envelope curves from draft.outFadeStart/End and inFadeStart/End
            val outCurve = Path()
            val inCurve = Path()
            for (s in 0..40) {
                val p = s / 40f
                val x = p * size.width
                val outEnv = if (p <= draft.outFadeStart) 1f else if (p >= draft.outFadeEnd) 0f
                else 1f - ((p - draft.outFadeStart) / (draft.outFadeEnd - draft.outFadeStart).coerceAtLeast(0.01f))
                val inEnv = if (p <= draft.inFadeStart) 0f else if (p >= draft.inFadeEnd) 1f
                else ((p - draft.inFadeStart) / (draft.inFadeEnd - draft.inFadeStart).coerceAtLeast(0.01f))

                val yOut = midY - outEnv * (midY - 8f)
                val yIn = midY + inEnv * (midY - 8f)
                if (s == 0) { outCurve.moveTo(x, yOut); inCurve.moveTo(x, yIn) }
                else { outCurve.lineTo(x, yOut); inCurve.lineTo(x, yIn) }
            }
            drawPath(outCurve, MixGold, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
            drawPath(inCurve, MixCyan, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))

            // Bass swap marker
            if (draft.bassSwap) {
                val sx = draft.swapFrac * size.width
                drawLine(Color.White.copy(alpha = 0.7f), Offset(sx, 0f), Offset(sx, size.height), 1.5.dp.toPx())
            }
        }
    }
}

@Composable
private fun CueSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tint: Color,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
            Text(valueText, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tint)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint)
        )
    }
}

@Composable
private fun StemRow(label: String, value: Float, tint: Color, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.width(42.dp))
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint),
            modifier = Modifier.weight(1f)
        )
        Text("${(value * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(36.dp))
    }
}

private fun formatClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "${totalSec / 60}:${"%02d".format(totalSec % 60)}"
}

package com.example.myplayer.ui.screens.nowplaying

import com.example.myplayer.ui.theme.*

import androidx.compose.ui.graphics.RectangleShape
import com.example.myplayer.ui.theme.CrimsonDayBg
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDayMuted
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.CrimsonDaySurfaceHigh
import com.example.myplayer.ui.theme.CrimsonDaySurfaceLow
import com.example.myplayer.ui.theme.CrimsonGold
import com.example.myplayer.ui.theme.CrimsonHeroRed
import com.example.myplayer.ui.theme.CrimsonRoyalBlue
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.brutalistShadow
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.myplayer.playback.automix.AutoMixCamelotClassifier
import com.example.myplayer.playback.automix.AutoMixPhase
import com.example.myplayer.playback.automix.AutoMixTelemetry
import com.example.myplayer.playback.automix.HarmonicCompatibilityTier
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val StudioSurface: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDaySurface else Color(0xF00D0D0D)
private val StudioPlot: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDaySurfaceLow else Color(0xD91E1E1E)
private val OutgoingAmber = Color(0xFFF5A623)
private val IncomingCyan = Color(0xFF3FD5EB)
private val BitChordMixFrameBlue = Color(0xFF3A9BDC)
private val BitChordMixFaderGold = Color(0xFFF2C230)
private val BitChordMixCardBg = Color(0xF00D0D0D)
private val BitChordMixWindowBg = Color(0xD91E1E1E)
private val BitChordMixChipBg = Color(0xFF2A2A2A)
private val BitChordCamelotHues = floatArrayOf(165f, 135f, 100f, 55f, 30f, 10f, 345f, 310f, 280f, 245f, 215f, 190f)
private const val MIX_VIEW_CONTEXT = 0.24f
private const val MIX_BOX_START = MIX_VIEW_CONTEXT / (1f + 2f * MIX_VIEW_CONTEXT)
private const val MIX_BOX_END = 1f - MIX_BOX_START
private val PlayheadMint: Color get() = com.example.myplayer.ui.theme.Primary

/**
 * Morphing Now Playing pill that transitions smoothly between the normal Audio Quality badge
 * and live Pro DJ AutoMix / MixIt telemetry (BPM + Camelot key + Mix complete).
 */
@Composable
fun AudioQualityMixBadge(
    telemetry: AutoMixTelemetry,
    onOpenAutoMix: () -> Unit,
    onOpenQualityDetails: () -> Unit,
    modifier: Modifier = Modifier,
    standardBadge: @Composable () -> Unit,
) {
    val active = telemetry.phase == AutoMixPhase.ARMED ||
        telemetry.phase == AutoMixPhase.BLENDING ||
        telemetry.phase == AutoMixPhase.MIX_COMPLETED

    AnimatedContent(
        targetState = telemetry.phase,
        transitionSpec = {
            fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) togetherWith
                fadeOut(animationSpec = tween(220, easing = FastOutSlowInEasing))
        },
        label = "AudioQualityMixBadgeMorph",
        modifier = modifier.clickable {
            if (active) onOpenAutoMix() else onOpenQualityDetails()
        }
    ) { phase ->
        when (phase) {
            AutoMixPhase.ARMED, AutoMixPhase.BLENDING -> {
                val bpmPart = telemetry.syncedBpm?.let { " · ${it.roundToInt()} BPM" }.orEmpty()
                val keyPart = telemetry.keyPairLabel?.let { " · $it" }.orEmpty()
                val prefix = if (telemetry.isCustomMixIt) "MixIt" else if (phase == AutoMixPhase.BLENDING) "Mixing" else "AutoMix"
                val isCrimson = ThemeState.isCrimsonTheme
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(if (isCrimson) themeShape(12.dp) else RoundedCornerShape(50))
                        .background(
                            if (isCrimson) {
                                Brush.horizontalGradient(listOf(CrimsonGold, CrimsonGold))
                            } else {
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xE6222226),
                                        Color(0xE618222C),
                                    )
                                )
                            }
                        )
                        .border(
                            width = if (isCrimson) 1.5.dp else 0.5.dp,
                            color = if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.16f),
                            shape = if (isCrimson) themeShape(12.dp) else RoundedCornerShape(50)
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    if (phase == AutoMixPhase.BLENDING) {
                        AnimatedMixBars()
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = if (isCrimson) CrimsonDayInk else BitChordMixFaderGold,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = "$prefix$bpmPart$keyPart",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.92f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AutoMixPhase.MIX_COMPLETED -> {
                val bpmPart = telemetry.syncedBpm?.let { " · ${it.roundToInt()} BPM" }.orEmpty()
                val isCrimson = ThemeState.isCrimsonTheme
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(if (isCrimson) themeShape(12.dp) else RoundedCornerShape(50))
                        .background(if (isCrimson) CrimsonGold else Color(0xE616261E))
                        .border(
                            width = if (isCrimson) 1.5.dp else 0.5.dp,
                            color = if (isCrimson) CrimsonDayInk else Color(0xFF32D74B).copy(alpha = 0.35f),
                            shape = if (isCrimson) themeShape(12.dp) else RoundedCornerShape(50)
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Mixed ✓$bpmPart",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCrimson) CrimsonDayInk else Color(0xFF6EE7B7),
                        ),
                        maxLines = 1,
                    )
                }
            }

            else -> standardBadge()
        }
    }
}

@Composable
private fun AnimatedMixBars() {
    val transition = rememberInfiniteTransition(label = "mixBars")
    val h1 by transition.animateFloat(
        initialValue = 3f,
        targetValue = 11f,
        animationSpec = infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val h2 by transition.animateFloat(
        initialValue = 11f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(320, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val h3 by transition.animateFloat(
        initialValue = 5f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(12.dp)
    ) {
        listOf(h1, h2, h3).forEachIndexed { idx, h ->
            Box(
                Modifier
                    .width(2.dp)
                    .height(h.dp)
                    .clip(themeShape(1.dp))
                    .background(if (idx == 0) OutgoingAmber else IncomingCyan)
            )
        }
    }
}

/**
 * Live Dual-Deck AutoMix Studio Popup displayed from Now Playing when tapping the active
 * AutoMix / MixIt badge. Shows harmonic Camelot key lock, vocal protection, BPM alignment,
 * and dual 32 Hz waveform envelopes with an animated playhead.
 */
@Composable
fun AutoMixPopupDialog(
    telemetry: AutoMixTelemetry,
    onDismiss: () -> Unit,
) {
    if (ThemeState.isCrimsonTheme) {
        CrimsonAutoMixPopupDialog(telemetry = telemetry, onDismiss = onDismiss)
        return
    }
    BitChordAutomixOverviewDialog(telemetry = telemetry, onDismiss = onDismiss)
}

/**
 * Exact BitChord-PC `AutomixOverviewDialog` port for Original UI:
 * 480.dp dark frosted card (`#0D0D0D` @ 94%, `24.dp` radius, `1.dp` white 10% ring, `24.dp` shadow),
 * dual deck headers (`46.dp` art, BPM + Camelot color badge, mm:ss duration),
 * central `#1E1E1E` transition window with `#3A9BDC` DJ deck brackets, `#F2C230` equal-power fader curves,
 * live playhead, and `#2A2A2A` bars/style pill chip.
 */
@Composable
private fun BitChordAutomixOverviewDialog(
    telemetry: AutoMixTelemetry,
    onDismiss: () -> Unit,
) {
    val pairParts = telemetry.keyPairLabel
        ?.split("→", "->")
        ?.map { it.trim() }
        ?.takeIf { it.size == 2 }
    val outgoingKeyCode = pairParts?.getOrNull(0)?.takeIf { it != "?" }
    val incomingKeyCode = pairParts?.getOrNull(1)?.takeIf { it != "?" }

    val barsChipLabel = when {
        telemetry.bars != null && telemetry.bars > 0 -> {
            if (telemetry.bars == 1) "1 Bar" else "${telemetry.bars} Bars"
        }
        telemetry.transitionDurationMs > 0L -> "${(telemetry.transitionDurationMs / 1000.0).roundToInt().coerceAtLeast(1)} sec"
        telemetry.styleLabel.isNotBlank() -> telemetry.styleLabel
        else -> "AutoMix"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.60f))
                .clickable(onClick = onDismiss)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = BitChordMixCardBg,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .shadow(
                        elevation = 24.dp,
                        shape = RoundedCornerShape(24.dp),
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
                    .clickable(enabled = false, onClick = {})
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BitChordDeckHeader(
                        title = telemetry.outgoingTitle,
                        artist = telemetry.outgoingArtist,
                        artUri = telemetry.outgoingArtUri,
                        bpm = telemetry.outgoingBpm ?: telemetry.syncedBpm,
                        camelotRaw = outgoingKeyCode,
                        durationMs = telemetry.outgoingDurationMs
                    )

                    // Central dual-deck transition window (matches AutomixOverviewDialog.tsx MixDecks)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(288.dp)
                    ) {
                        val isLive = telemetry.phase == AutoMixPhase.BLENDING
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val boxLeft = w * MIX_BOX_START
                            val boxRight = w * MIX_BOX_END
                            val boxWidth = boxRight - boxLeft
                            val deckHeight = 110.dp.toPx().coerceAtMost(h * 0.40f)
                            val deckTop = 16.dp.toPx()
                            val bottomInset = 34.dp.toPx()
                            val bottomDeckTop = h - bottomInset - deckHeight

                            // Transition window frame (#1E1E1E @ 85%, 14.dp radius)
                            drawRoundRect(
                                color = BitChordMixWindowBg,
                                topLeft = Offset(boxLeft, 0f),
                                size = Size(boxWidth, (h - 20.dp.toPx()).coerceAtLeast(0f)),
                                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                            )

                            // Draw outgoing (top) and incoming (bottom) decks
                            drawBitChordMixDeck(
                                telemetry = telemetry,
                                outgoing = true,
                                top = deckTop,
                                deckHeight = deckHeight,
                                boxLeft = boxLeft,
                                boxRight = boxRight,
                                boxWidth = boxWidth,
                                lowColor = OutgoingAmber,
                                midColor = Color(0xFFE08B35),
                                highColor = Color(0xFFF1DDC4)
                            )
                            drawBitChordMixDeck(
                                telemetry = telemetry,
                                outgoing = false,
                                top = bottomDeckTop,
                                deckHeight = deckHeight,
                                boxLeft = boxLeft,
                                boxRight = boxRight,
                                boxWidth = boxWidth,
                                lowColor = Color(0xFF2889C8),
                                midColor = IncomingCyan,
                                highColor = Color(0xFFD0F4FB)
                            )

                            // Live vertical playhead line
                            if (isLive || telemetry.phase == AutoMixPhase.MIX_COMPLETED) {
                                val headX = boxLeft + boxWidth * telemetry.clampedProgress
                                drawLine(
                                    color = Color.White.copy(alpha = 0.90f),
                                    start = Offset(headX, (deckTop - 6.dp.toPx()).coerceAtLeast(0f)),
                                    end = Offset(headX, (bottomDeckTop + deckHeight + 6.dp.toPx()).coerceAtMost(h)),
                                    strokeWidth = 1.5.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }

                        // Bottom centered Bars / Style pill chip (#2A2A2A)
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .clip(RoundedCornerShape(14.dp))
                                .background(BitChordMixChipBg)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (telemetry.styleLabel.isNotBlank() && telemetry.bars != null) {
                                    "$barsChipLabel · ${telemetry.styleLabel}"
                                } else {
                                    barsChipLabel
                                },
                                color = Color.White,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            if (telemetry.isVocalProtected) {
                                Icon(
                                    imageVector = Icons.Filled.RecordVoiceOver,
                                    contentDescription = "Vocal Guard",
                                    tint = IncomingCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }

                    BitChordDeckHeader(
                        title = telemetry.incomingTitle,
                        artist = telemetry.incomingArtist,
                        artUri = telemetry.incomingArtUri,
                        bpm = telemetry.incomingBpm ?: telemetry.syncedBpm,
                        camelotRaw = incomingKeyCode,
                        durationMs = telemetry.incomingDurationMs
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBitChordMixDeck(
    telemetry: AutoMixTelemetry,
    outgoing: Boolean,
    top: Float,
    deckHeight: Float,
    boxLeft: Float,
    boxRight: Float,
    boxWidth: Float,
    lowColor: Color,
    midColor: Color,
    highColor: Color,
) {
    val centre = top + deckHeight / 2f
    val floor = top + deckHeight
    val half = (deckHeight / 2f) * 0.86f
    val waveform = if (outgoing) telemetry.outgoingWaveform else telemetry.incomingWaveform

    // Beat grid lines clipped inside transition frame
    val beats = (telemetry.bars?.coerceIn(1, 16) ?: 4) * 4
    clipRect(left = boxLeft, top = top, right = boxRight, bottom = floor) {
        for (i in 0..beats) {
            val x = boxLeft + boxWidth * (i.toFloat() / beats.toFloat())
            drawLine(
                color = if (i % 4 == 0) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
                start = Offset(x, top),
                end = Offset(x, floor),
                strokeWidth = 1.dp.toPx()
            )
        }
    }

    // Full-width waveform bars with silent outer region dimmed at 0.32 alpha
    val barCount = 112
    val stepW = size.width / barCount
    val barW = (stepW * 0.72f).coerceAtLeast(1.5f)
    for (i in 0 until barCount) {
        val x = i * stepW
        val mid = x + stepW * 0.5f
        val inBlend = mid in boxLeft..boxRight
        val blendT = ((mid - boxLeft) / boxWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val env = if (outgoing) cos(blendT * Math.PI / 2.0).toFloat() else sin(blendT * Math.PI / 2.0).toFloat()
        val silent = if (outgoing) mid > boxRight else mid < boxLeft
        val alpha = when {
            silent -> 0.32f
            inBlend -> 0.55f + 0.45f * env
            else -> 1f
        }
        val sample = if (waveform.isNotEmpty()) {
            val idx = (i.toFloat() / barCount * waveform.size).toInt().coerceIn(0, waveform.lastIndex)
            waveform[idx].coerceIn(0.08f, 1f)
        } else {
            0.22f + 0.56f * abs(sin((i + if (outgoing) 0 else 7) * 0.37f) * cos(i * 0.113f))
        }
        val lowExt = sample * half * 0.92f
        val midExt = sample * half * 0.62f
        val highExt = sample * half * 0.28f
        if (lowExt > 0.5f) {
            drawRect(color = lowColor.copy(alpha = alpha * 0.68f), topLeft = Offset(x, centre - lowExt), size = Size(barW, lowExt * 2f))
        }
        if (midExt > 0.5f) {
            drawRect(color = midColor.copy(alpha = alpha * 0.80f), topLeft = Offset(x, centre - midExt), size = Size(barW, midExt * 2f))
        }
        if (highExt > 0.5f) {
            drawRect(color = highColor.copy(alpha = alpha * 0.55f), topLeft = Offset(x, centre - highExt), size = Size(barW, highExt * 2f))
        }
    }

    // Blue DJ deck bracket frame (#3A9BDC, 2.dp)
    val frameStroke = 2.dp.toPx()
    val framePath = Path().apply {
        if (outgoing) {
            moveTo(boxLeft, top)
            lineTo(boxRight, top)
            lineTo(boxRight, floor)
        } else {
            moveTo(boxLeft, floor)
            lineTo(boxLeft, top)
            lineTo(boxRight, top)
        }
    }
    drawPath(
        path = framePath,
        color = BitChordMixFrameBlue,
        style = Stroke(width = frameStroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Golden equal-power fader curve (#F2C230, 2.dp)
    val faderPath = Path()
    val steps = 48
    for (i in 0..steps) {
        val t = i.toFloat() / steps.toFloat()
        val level = if (outgoing) cos(t * Math.PI / 2.0).toFloat() else sin(t * Math.PI / 2.0).toFloat()
        val x = boxLeft + boxWidth * t
        val y = floor - (floor - centre) * level
        if (i == 0) faderPath.moveTo(x, y) else faderPath.lineTo(x, y)
    }
    drawPath(
        path = faderPath,
        color = BitChordMixFaderGold,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

@Composable
private fun BitChordDeckHeader(
    title: String,
    artist: String,
    artUri: String?,
    bpm: Double?,
    camelotRaw: String?,
    durationMs: Long,
) {
    val camelot = camelotRaw?.let { AutoMixCamelotClassifier.parseToCamelotKey(it) }?.takeIf { it.isValid }
    val durationText = formatDeckDuration(durationMs)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            if (!artUri.isNullOrBlank()) {
                AsyncImage(
                    model = artUri,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.42f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title.ifBlank { "Track" },
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (artist.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artist,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            if (bpm != null && bpm > 0.0) {
                Text(
                    text = "${bpm.roundToInt()} bpm",
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                )
            }
            if (camelot != null || durationText.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (camelot != null) {
                        val hue = BitChordCamelotHues[(camelot.number - 1).coerceIn(0, 11)]
                        val isMinor = camelot.letter == 'A'
                        val pillColor = Color.hsv(
                            hue = hue,
                            saturation = if (isMinor) 0.32f else 0.62f,
                            value = if (isMinor) 0.93f else 0.90f
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(pillColor)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = camelot.code,
                                color = Color(0xFF151515),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (durationText.isNotEmpty()) {
                        Text(
                            text = durationText,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }
}

private fun formatDeckDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSec = durationMs / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

/** Preserved Crimson UI Neo-Brutalist AutoMix Studio Popup. */
@Composable
private fun CrimsonAutoMixPopupDialog(
    telemetry: AutoMixTelemetry,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = themeShape(24.dp),
            color = if (false) Color.Transparent else StudioSurface,
            border = if (false) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier
                .fillMaxWidth()
                
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (telemetry.isCustomMixIt) "MIX IT STUDIO" else "AUTOMIX PRO",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.4.sp,
                            color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White),
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White).copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Deck A & Deck B header
                DeckRow(
                    label = "OUTGOING",
                    accent = OutgoingAmber,
                    title = telemetry.outgoingTitle,
                    artist = telemetry.outgoingArtist,
                    artUri = telemetry.outgoingArtUri,
                    bpm = telemetry.outgoingBpm,
                )

                // Dual Waveform & Equal-Power Playhead Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(themeShape(16.dp))
                        .background(StudioPlot)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp)) {
                        val midY = size.height / 2f
                        drawLine(
                            color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White).copy(alpha = 0.12f),
                            start = Offset(0f, midY),
                            end = Offset(size.width, midY),
                            strokeWidth = 1.dp.toPx()
                        )

                        // Outgoing top half waveform
                        drawDeckWave(
                            waveform = telemetry.outgoingWaveform,
                            top = true,
                            midY = midY,
                            halfHeight = midY - 6f,
                            color = OutgoingAmber
                        )
                        // Incoming bottom half waveform
                        drawDeckWave(
                            waveform = telemetry.incomingWaveform,
                            top = false,
                            midY = midY,
                            halfHeight = midY - 6f,
                            color = IncomingCyan
                        )

                        // Envelope curves
                        val outPath = Path()
                        val inPath = Path()
                        val steps = 40
                        for (i in 0..steps) {
                            val t = i / steps.toFloat()
                            val x = t * size.width
                            val outEnv = kotlin.math.cos(t * Math.PI / 2.0).toFloat()
                            val inEnv = kotlin.math.sin(t * Math.PI / 2.0).toFloat()
                            val yOut = midY - outEnv * (midY - 8f)
                            val yIn = midY + inEnv * (midY - 8f)
                            if (i == 0) {
                                outPath.moveTo(x, yOut)
                                inPath.moveTo(x, yIn)
                            } else {
                                outPath.lineTo(x, yOut)
                                inPath.lineTo(x, yIn)
                            }
                        }
                        drawPath(outPath, OutgoingAmber.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                        drawPath(inPath, IncomingCyan.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

                        // Live playhead
                        val headX = telemetry.clampedProgress * size.width
                        drawLine(
                            color = PlayheadMint,
                            start = Offset(headX, 0f),
                            end = Offset(headX, size.height),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                DeckRow(
                    label = "INCOMING",
                    accent = IncomingCyan,
                    title = telemetry.incomingTitle,
                    artist = telemetry.incomingArtist,
                    artUri = telemetry.incomingArtUri,
                    bpm = telemetry.incomingBpm,
                )

                // Metadata pills: Style, Camelot Harmonic Key, Vocal Protection
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (telemetry.styleLabel.isNotBlank()) {
                        StudioTag(
                            icon = Icons.Filled.GraphicEq,
                            text = telemetry.styleLabel,
                            tint = OutgoingAmber,
                        )
                    }
                    telemetry.keyPairLabel?.let { pair ->
                        val color = when (telemetry.harmonicTier) {
                            HarmonicCompatibilityTier.PERFECT_LOCK -> PlayheadMint
                            HarmonicCompatibilityTier.ENERGY_OR_MODAL -> IncomingCyan
                            else -> Color(0xFFFF8A65)
                        }
                        StudioTag(
                            icon = Icons.Filled.MusicNote,
                            text = pair,
                            tint = color,
                        )
                    }
                    if (telemetry.isVocalProtected) {
                        StudioTag(
                            icon = Icons.Filled.RecordVoiceOver,
                            text = "Vocal Guard",
                            tint = IncomingCyan,
                        )
                    }
                }

                val secText = if (telemetry.transitionDurationMs > 0L) {
                    "${(telemetry.transitionDurationMs / 1000.0).roundToInt()}s"
                } else ""
                val barsText = telemetry.bars?.let { "$it bars • " }.orEmpty()
                Text(
                    text = when (telemetry.phase) {
                        AutoMixPhase.BLENDING -> "Live Blend • $barsText$secText"
                        AutoMixPhase.MIX_COMPLETED -> "Transition Complete • $barsText$secText"
                        else -> "Queued Next • $barsText$secText"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White).copy(alpha = 0.65f)
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDeckWave(
    waveform: FloatArray,
    top: Boolean,
    midY: Float,
    halfHeight: Float,
    color: Color,
) {
    val barCount = 56
    val stepW = size.width / barCount
    val barW = (stepW * 0.65f).coerceAtLeast(1.5f)
    for (i in 0 until barCount) {
        val sample = if (waveform.isNotEmpty()) {
            val idx = (i.toFloat() / barCount * waveform.size).toInt().coerceIn(0, waveform.lastIndex)
            waveform[idx].coerceIn(0.08f, 1f)
        } else {
            val synth = 0.25f + 0.55f * kotlin.math.abs(kotlin.math.sin((i + (if (top) 0 else 4)) * 0.42f))
            synth
        }
        val h = sample * halfHeight * 0.85f
        val x = i * stepW
        val y = if (top) midY - h else midY
        drawRoundRect(
            color = color.copy(alpha = 0.42f),
            topLeft = Offset(x, y),
            size = Size(barW, h),
        )
    }
}

@Composable
private fun DeckRow(
    label: String,
    accent: Color,
    title: String,
    artist: String,
    artUri: String?,
    bpm: Double?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        AsyncImage(
            model = artUri,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(themeShape(10.dp))
                .background(Color.White.copy(alpha = 0.08f))
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).clip(themeCircleOrSquare()).background(accent))
                Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = accent)
                bpm?.let {
                    Text("${it.roundToInt()} BPM", fontSize = 10.sp, color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White).copy(alpha = 0.6f))
                }
            }
            Text(
                text = title.ifBlank { "Track" },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.isNotBlank()) {
                Text(
                    text = artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White).copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StudioTag(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(themeShape(10.dp))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
    }
}

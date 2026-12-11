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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.myplayer.playback.automix.AutoMixPhase
import com.example.myplayer.playback.automix.AutoMixTelemetry
import com.example.myplayer.playback.automix.HarmonicCompatibilityTier
import kotlin.math.roundToInt

private val StudioSurface: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDaySurface else Color(0xFF121319)
private val StudioPlot: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDaySurfaceLow else Color(0xFF1B1D26)
private val OutgoingAmber = Color(0xFFF5A623)
private val IncomingCyan = Color(0xFF3FD5EB)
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
                val bpmPart = telemetry.syncedBpm?.let { " • ${it.roundToInt()} BPM" }.orEmpty()
                val keyPart = telemetry.keyPairLabel?.let { " • $it" }.orEmpty()
                val prefix = if (telemetry.isCustomMixIt) "MixIt" else "AutoMix"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        
                        .clip(themeShape(12.dp))
                        .background(
                            if (false) Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            else Brush.horizontalGradient(
                                listOf(
                                    Color(0xFF282012).copy(alpha = 0.92f),
                                    Color(0xFF152932).copy(alpha = 0.92f),
                                )
                            )
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    if (phase == AutoMixPhase.BLENDING) {
                        AnimatedMixBars()
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = OutgoingAmber,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = "$prefix$bpmPart$keyPart",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = (if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AutoMixPhase.MIX_COMPLETED -> {
                val bpmPart = telemetry.syncedBpm?.let { " • ${it.roundToInt()} BPM" }.orEmpty()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        
                        .clip(themeShape(12.dp))
                        .background(if (false) Color.Transparent else Color(0xFF142D22).copy(alpha = 0.92f))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Mixed ✓$bpmPart",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = PlayheadMint,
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

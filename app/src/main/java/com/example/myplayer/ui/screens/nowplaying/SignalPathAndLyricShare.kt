package com.example.myplayer.ui.screens.nowplaying
import com.example.myplayer.ui.theme.themeShape
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.brutalistShadow

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.myplayer.playback.AudioQualityInfo
import java.awt.Desktop
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * 1. BitChord-styled Frosted Glass Audiophile Signal Path Inspector Dialog for MyPlayer Windows.
 * Displays 5 vertical stages connected by an animated signal bus with a traveling photon dot
 * and reports honest Bit-Perfect vs Shared-Mode PCM output status.
 */
@Composable
fun SignalPathInspectorDialog(
    qualityInfo: AudioQualityInfo,
    eqEnabled: Boolean = false,
    spatialEnabled: Boolean = false,
    autoEqModel: String? = null,
    bitPerfectActive: Boolean = com.example.myplayer.playback.DesktopAudioBackend.bitPerfectActive,
    activeSampleRateHz: Int = com.example.myplayer.playback.DesktopAudioBackend.activeSampleRateHz,
    outputDeviceName: String = "Windows JavaSound SourceDataLine (WASAPI / DirectSound)",
    onDismiss: () -> Unit
) {
    val sourceRateHz = qualityInfo.sampleRateHz?.takeIf { it > 0 } ?: activeSampleRateHz.takeIf { it > 0 } ?: 48000
    val outputRateHz = activeSampleRateHz.takeIf { it > 0 } ?: sourceRateHz
    val bitrateText = qualityInfo.bitrateKbps?.let { " • $it kbps" }.orEmpty()
    val bitDepth = qualityInfo.bitDepth ?: 16
    val bitDepthText = "$bitDepth-bit"
    val sourceRateText = formatSampleRateKhz(sourceRateHz)
    val outputRateText = formatSampleRateKhz(outputRateHz)
    val rateMatched = sourceRateHz == outputRateHz

    val isLosslessBitPerfect = bitPerfectActive && !eqEnabled && !spatialEnabled && autoEqModel.isNullOrBlank()
    val accentColor = when {
        isLosslessBitPerfect -> Color(0xFF34D399) // emerald bit-perfect
        qualityInfo.isLossless -> Color(0xFF38BDF8) // cyan lossless
        else -> Color(0xFFF59E0B) // amber standard / shared PCM
    }
    val statusBadgeText = if (isLosslessBitPerfect) "Bit-Perfect" else "Shared-Mode PCM"

    val dspSummary = if (isLosslessBitPerfect) {
        "Direct Bypass (0 dB Bit-Transparent)"
    } else {
        val active = buildList {
            if (eqEnabled) add("15-Band EQ")
            if (!autoEqModel.isNullOrBlank()) add("AutoEq ($autoEqModel)")
            if (spatialEnabled) add("3D Spatial Audio")
        }
        if (active.isEmpty()) "Unity Gain • Limiter Ready" else active.joinToString(" + ")
    }

    val infiniteTransition = rememberInfiniteTransition(label = "signalBusPhoton")
    val photonProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "photonDot"
    )

    val stages = listOf(
        SignalStage(
            icon = Icons.Default.MusicNote,
            label = "Source Track",
            title = "${qualityInfo.format.ifBlank { "AUTO" }.uppercase()}$bitrateText",
            subtitle = if (qualityInfo.isLossless) {
                "Verified Lossless • ${qualityInfo.sourceName}"
            } else {
                "${qualityInfo.sourceName} • ${qualityInfo.displayBadge}"
            },
            badge = bitDepthText
        ),
        SignalStage(
            icon = Icons.Default.Memory,
            label = "Decoder",
            title = "VLCJ / LibVLC Audio Decoder",
            subtitle = "$bitDepthText Stereo PCM • $sourceRateText",
            badge = null
        ),
        SignalStage(
            icon = Icons.Default.Speed,
            label = "Sample Rate",
            title = if (rateMatched) {
                "$outputRateText (Rate Matched)"
            } else {
                "$sourceRateText → $outputRateText (Resampled)"
            },
            subtitle = "Source: $sourceRateHz Hz • Pipeline: $outputRateHz Hz",
            badge = if (rateMatched) "1:1" else "SRC"
        ),
        SignalStage(
            icon = Icons.Default.Tune,
            label = "DSP & Mixer",
            title = dspSummary,
            subtitle = if (isLosslessBitPerfect) {
                "EQ, Spatial, ReplayGain & Crossfade bypassed"
            } else {
                "64-bit DesktopMyPlayerDspPipeline • Soft-Clip Limiter"
            },
            badge = if (isLosslessBitPerfect) "BYPASS" else "DSP"
        ),
        SignalStage(
            icon = Icons.Default.Speaker,
            label = "Output Device",
            title = outputDeviceName,
            subtitle = if (isLosslessBitPerfect) {
                "Direct SourceDataLine • $bitDepthText / $outputRateText bit-exact"
            } else {
                "Shared-Mode SourceDataLine • $bitDepthText / $outputRateText (150ms buffer)"
            },
            badge = statusBadgeText
        )
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xE018181C),
            tonalElevation = 0.dp,
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.12f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.18f)
                            )
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.18f))
                            .border(0.5.dp, accentColor.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Signal Path",
                            color = Color.White.copy(alpha = 0.94f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                            Text(
                                text = "$statusBadgeText • $bitDepthText / $outputRateText",
                                color = accentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // 5-Stage vertical signal bus with animated traveling photon dot
                Box(modifier = Modifier.fillMaxWidth()) {
                    Canvas(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(start = 17.dp, top = 26.dp, bottom = 26.dp)
                    ) {
                        val lineX = 0f
                        val h = size.height
                        // Base bus rail
                        drawLine(
                            color = Color.White.copy(alpha = 0.16f),
                            start = Offset(lineX, 0f),
                            end = Offset(lineX, h),
                            strokeWidth = 2.dp.toPx()
                        )
                        // Active energy trail
                        val photonY = photonProgress * h
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    accentColor.copy(alpha = 0.85f),
                                    Color.Transparent
                                ),
                                startY = (photonY - 46.dp.toPx()).coerceAtLeast(0f),
                                endY = (photonY + 46.dp.toPx()).coerceAtMost(h)
                            ),
                            start = Offset(lineX, (photonY - 46.dp.toPx()).coerceAtLeast(0f)),
                            end = Offset(lineX, (photonY + 46.dp.toPx()).coerceAtMost(h)),
                            strokeWidth = 3.dp.toPx()
                        )
                        // Traveling photon dot glow + core
                        drawCircle(
                            color = accentColor.copy(alpha = 0.35f),
                            radius = 9.dp.toPx(),
                            center = Offset(lineX, photonY)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 3.5.dp.toPx(),
                            center = Offset(lineX, photonY)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        stages.forEachIndexed { idx, stage ->
                            val isEndpoint = idx == 0 || idx == stages.lastIndex
                            SignalNodeRow(
                                stage = stage,
                                accentColor = accentColor,
                                highlight = isEndpoint
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Footer honest summary
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isLosslessBitPerfect) {
                                "Hardware receives unmodified source samples"
                            } else {
                                "Output passes through Windows shared mixer"
                            },
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.5.sp
                        )
                        Text(
                            text = "$outputRateHz Hz",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

private data class SignalStage(
    val icon: ImageVector,
    val label: String,
    val title: String,
    val subtitle: String,
    val badge: String?
)

private fun formatSampleRateKhz(hz: Int): String {
    val khz = hz / 1000.0
    return if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else "${"%.1f".format(khz)} kHz"
}

@Composable
private fun SignalNodeRow(
    stage: SignalStage,
    accentColor: Color,
    highlight: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (highlight) accentColor.copy(alpha = 0.22f) else Color(0xFF232329))
                .border(
                    width = 0.8.dp,
                    color = if (highlight) accentColor.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.18f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = stage.icon,
                contentDescription = null,
                tint = if (highlight) accentColor else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stage.label.uppercase(),
                    color = Color.White.copy(alpha = 0.48f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                )
                if (stage.badge != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = accentColor.copy(alpha = 0.18f),
                        border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.40f))
                    ) {
                        Text(
                            text = stage.badge,
                            color = accentColor,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = stage.title,
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stage.subtitle,
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 11.5.sp
            )
        }
    }
}

/**
 * 2. Desktop Shareable PNG Lyric Card Generator using Java2D (`BufferedImage` + `ImageIO`).
 * Saves to `~/Pictures/MyPlayer_Lyrics/` and opens the exported PNG in Windows Photos.
 */
object LyricCardExporter {
    fun shareLyricCardPng(
        context: Context,
        songTitle: String,
        artistName: String,
        selectedLines: List<String>
    ): File? {
        return runCatching {
            val width = 1080
            val height = 1350
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

            // Gradient background
            g.paint = GradientPaint(0f, 0f, java.awt.Color(0x0F, 0x17, 0x2A), width.toFloat(), height.toFloat(), java.awt.Color(0x06, 0x4E, 0x3B))
            g.fillRect(0, 0, width, height)

            // Frosted card
            g.color = java.awt.Color(255, 255, 255, 34)
            g.fill(RoundRectangle2D.Float(72f, 120f, width - 144f, height - 240f, 56f, 56f))

            // Title & artist
            g.color = java.awt.Color.WHITE
            g.font = Font("SansSerif", Font.BOLD, 46)
            g.drawString(songTitle.take(32), 130, 230)

            g.color = java.awt.Color(255, 255, 255, 180)
            g.font = Font("SansSerif", Font.PLAIN, 32)
            g.drawString(artistName.take(40), 130, 285)

            // Lyrics
            g.color = java.awt.Color.WHITE
            g.font = Font("SansSerif", Font.BOLD, 50)
            val fm = g.fontMetrics
            var y = 440
            for (line in selectedLines.take(5)) {
                val words = line.split(" ")
                var currentLine = StringBuilder()
                for (w in words) {
                    val test = if (currentLine.isEmpty()) w else "$currentLine $w"
                    if (fm.stringWidth(test) > (width - 260)) {
                        g.drawString(currentLine.toString(), 130, y)
                        y += 72
                        currentLine = StringBuilder(w)
                    } else {
                        currentLine = StringBuilder(test)
                    }
                }
                if (currentLine.isNotEmpty()) {
                    g.drawString(currentLine.toString(), 130, y)
                    y += 90
                }
            }

            // Footer
            g.color = java.awt.Color(0x00, 0xE6, 0x76)
            g.font = Font("SansSerif", Font.BOLD, 30)
            g.drawString("♪ Shared via MyPlayer Desktop", 130, height - 180)
            g.dispose()

            val userHome = System.getProperty("user.home").orEmpty()
            val outDir = File(File(userHome, "Pictures"), "MyPlayer_Lyrics").takeIf {
                userHome.isNotBlank()
            } ?: File(context.cacheDir, "shared_lyrics")
            outDir.mkdirs()

            val safeName = songTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(32).ifBlank { "lyric_card" }
            val outFile = File(outDir, "${safeName}_${System.currentTimeMillis()}.png")
            ImageIO.write(image, "png", outFile)

            runCatching {
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(outFile)
            }
            outFile
        }.getOrNull()
    }
}

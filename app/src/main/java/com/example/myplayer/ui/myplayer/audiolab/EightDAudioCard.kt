package com.example.myplayer.ui.myplayer.audiolab

import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDayMuted
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.CrimsonGold
import com.example.myplayer.ui.theme.CrimsonHeroRed
import com.example.myplayer.ui.theme.ThemeState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.EightDSettings
import kotlinx.coroutines.flow.first
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun EightDAudioCard(
    enabled: Boolean,
    rotationSpeedHz: Float,
    depth: Float,
    reverbLevel: Float,
    onUpdate: (enabled: Boolean, rotationSpeedHz: Float, depth: Float, reverbLevel: Float) -> Unit,
) {
    val space = when {
        reverbLevel < 0.4f -> "Small"
        reverbLevel < 0.75f -> "Medium"
        else -> "Large"
    }

    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = LabColors.Chip,
        labelColor = LabColors.Primary,
        selectedContainerColor = if (ThemeState.isCrimsonTheme) CrimsonHeroRed else Color.White,
        selectedLabelColor = if (ThemeState.isCrimsonTheme) Color.White else Color.Black,
    )

    LabCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "8D Audio",
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = LabColors.Primary,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Rotating spatial sound that moves around you",
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = LabColors.Secondary,
                )
            }
            IconButton(
                onClick = {
                    val defaults = EightDSettings()
                    onUpdate(defaults.enabled, defaults.rotationSpeedHz, defaults.depth, defaults.reverbLevel)
                },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset 8D Audio settings",
                    tint = LabColors.Secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            AppSwitch(
                checked = enabled,
                onCheckedChange = { on -> onUpdate(on, rotationSpeedHz, depth, reverbLevel) },
            )
        }

        Spacer(Modifier.height(12.dp))
        OrbitIndicator(enabled = enabled, rotationSpeedHz = rotationSpeedHz, depth = depth)
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val chillSelected = matchesPreset(enabled, rotationSpeedHz, depth, reverbLevel, Chill)
            FilterChip(
                selected = chillSelected,
                onClick = { onUpdate(Chill.enabled, Chill.rotationSpeedHz, Chill.depth, Chill.reverbLevel) },
                label = { Text("Chill", maxLines = 1) },
                colors = chipColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = chillSelected,
                    borderColor = LabColors.StageLine,
                    selectedBorderColor = if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White,
                ),
            )
            val balancedSelected = matchesPreset(enabled, rotationSpeedHz, depth, reverbLevel, Balanced)
            FilterChip(
                selected = balancedSelected,
                onClick = { onUpdate(Balanced.enabled, Balanced.rotationSpeedHz, Balanced.depth, Balanced.reverbLevel) },
                label = { Text("Balanced", maxLines = 1) },
                colors = chipColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = balancedSelected,
                    borderColor = LabColors.StageLine,
                    selectedBorderColor = if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White,
                ),
            )
            val extremeSelected = matchesPreset(enabled, rotationSpeedHz, depth, reverbLevel, Extreme)
            FilterChip(
                selected = extremeSelected,
                onClick = { onUpdate(Extreme.enabled, Extreme.rotationSpeedHz, Extreme.depth, Extreme.reverbLevel) },
                label = { Text("Extreme", maxLines = 1) },
                colors = chipColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = extremeSelected,
                    borderColor = LabColors.StageLine,
                    selectedBorderColor = if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color.White,
                ),
            )
        }
        Spacer(Modifier.height(4.dp))
        LabPanel {
            LabSlider(
                label = "Rotation speed",
                valueText = String.format(
                    Locale.US,
                    "%.2f Hz (~%.1fs/round)",
                    rotationSpeedHz,
                    1f / rotationSpeedHz.coerceAtLeast(0.01f),
                ),
                value = rotationSpeedHz,
                onValueChange = { value -> onUpdate(enabled, value, depth, reverbLevel) },
                valueRange = 0.05f..0.5f,
                enabled = enabled,
                steps = 8,
            )
            LabSlider(
                label = "Spatial depth",
                valueText = pct(depth),
                value = depth,
                onValueChange = { value -> onUpdate(enabled, rotationSpeedHz, value, reverbLevel) },
                valueRange = 0f..1f,
                enabled = enabled,
            )
            LabSlider(
                label = "Room reverb",
                valueText = "${pct(reverbLevel)} · $space",
                value = reverbLevel,
                onValueChange = { value -> onUpdate(enabled, rotationSpeedHz, depth, value) },
                valueRange = 0f..1f,
                enabled = enabled,
            )
        }
    }
}

@Composable
fun OrbitIndicator(
    settings: EightDSettings,
    modifier: Modifier = Modifier,
) = OrbitIndicator(
    enabled = settings.enabled,
    rotationSpeedHz = settings.rotationSpeedHz,
    depth = settings.depth,
    modifier = modifier,
)

@Composable
fun OrbitIndicator(
    enabled: Boolean,
    rotationSpeedHz: Float,
    depth: Float,
    modifier: Modifier = Modifier,
) {
    val angle = remember { mutableFloatStateOf(0f) }
    val onScreen = rememberOnScreen()
    val held = rememberPicturesHeld(onScreen)

    // turns at the real rotation speed, and holds still while scrolled out of view
    LaunchedEffect(enabled, rotationSpeedHz) {
        if (!enabled) {
            angle.floatValue = 0f
            return@LaunchedEffect
        }
        var last = 0L
        while (true) {
            if (held.value) {
                snapshotFlow { held.value }.first { !it }
                last = 0L
            }
            withFrameNanos { now ->
                if (last != 0L) {
                    angle.floatValue = (angle.floatValue + (now - last) / 1e9f * 360f * rotationSpeedHz) % 360f
                }
                last = now
            }
        }
    }

    // the angle is only read in draw, so the turning dot repaints this box and never recomposes the card
    Canvas(
        modifier
            .fillMaxWidth()
            .height(148.dp)
            .trackOnScreen(onScreen)
            .damageBoundary(),
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = minOf(size.width * 0.34f, size.height * 0.43f)
        val line = LabColors.StageLine
        repeat(3) { index ->
            drawCircle(
                color = line,
                radius = radius * (index + 1) / 3f,
                center = center,
                style = Stroke(1.dp.toPx()),
            )
        }
        drawLine(line, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 1.dp.toPx())
        drawLine(line, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 1.dp.toPx())

        val radians = (angle.floatValue - 90f) * PI.toFloat() / 180f
        val orbitRadius = radius * (0.25f + depth * 0.75f)
        val source = Offset(
            center.x + cos(radians) * orbitRadius,
            center.y + sin(radians) * orbitRadius,
        )
        drawLine(
            color = LabColors.Primary.copy(alpha = if (enabled) 0.45f else 0.18f),
            start = center,
            end = source,
            strokeWidth = 1.dp.toPx(),
        )
        drawCircle(
            color = (if (ThemeState.isCrimsonTheme) CrimsonHeroRed else Color.White).copy(alpha = if (enabled) 1f else 0.40f),
            radius = 5.dp.toPx(),
            center = source,
        )

        val headsetRadius = radius * 0.22f
        drawArc(
            color = LabColors.Primary,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(center.x - headsetRadius, center.y - headsetRadius),
            size = Size(headsetRadius * 2f, headsetRadius * 2f),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = LabColors.Primary,
            topLeft = Offset(center.x - headsetRadius, center.y - 2.dp.toPx()),
            size = Size(5.dp.toPx(), 13.dp.toPx()),
        )
        drawRoundRect(
            color = LabColors.Primary,
            topLeft = Offset(center.x + headsetRadius - 5.dp.toPx(), center.y - 2.dp.toPx()),
            size = Size(5.dp.toPx(), 13.dp.toPx()),
        )
    }
}

private fun matchesPreset(
    enabled: Boolean,
    rotationSpeedHz: Float,
    depth: Float,
    reverbLevel: Float,
    preset: EightDSettings,
): Boolean = enabled && rotationSpeedHz == preset.rotationSpeedHz && depth == preset.depth && reverbLevel == preset.reverbLevel

private val Chill = EightDSettings(enabled = true, rotationSpeedHz = 0.08f, depth = 0.45f, reverbLevel = 0.2f)
private val Balanced = EightDSettings(enabled = true, rotationSpeedHz = 0.15f, depth = 0.85f, reverbLevel = 0.4f)
private val Extreme = EightDSettings(enabled = true, rotationSpeedHz = 0.5f, depth = 1f, reverbLevel = 0.85f)

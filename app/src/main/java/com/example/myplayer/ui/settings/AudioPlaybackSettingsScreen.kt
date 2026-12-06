package com.example.myplayer.ui.settings

import androidx.compose.ui.graphics.RectangleShape
import com.example.myplayer.ui.theme.CrimsonDayBg
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDayMuted
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.CrimsonDaySurfaceHigh
import com.example.myplayer.ui.theme.CrimsonGold
import com.example.myplayer.ui.theme.CrimsonHeroRed
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.brutalistShadow
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myplayer.data.preferences.*

private val BgDarkOlive: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDayBg else Color(0xFF000000)
private val SurfaceOlive: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDaySurface else Color(0xFF141416)
private val BorderMonochrome = Color(0xFF26262A)
private val ChipMonochrome: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDaySurfaceHigh else Color(0xFF1E1E22)
private val AccentNeonLime = Color(0xFFFFFFFF)
private val TextPrimary: Color get() = if (ThemeState.isCrimsonTheme) CrimsonDayInk else Color(0xFFFFFFFF)
private val TextSecondaryMonochrome = Color(0xFF9E9EA4)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioPlaybackSettingsSection(
    config: AudioPlaybackConfig,
    onWifiQualityChange: (StreamQuality) -> Unit,
    onMobileQualityChange: (StreamQuality) -> Unit,
    onClarityChange: (ClarityPreset) -> Unit,
    onDolbyToggle: (Boolean, Float) -> Unit,
    onLoudnessToggle: (Boolean, Int) -> Unit,
    onSkipSilenceToggle: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgDarkOlive)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "AUDIO & PLAYBACK ENGINE",
            color = AccentNeonLime,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )

        // 1. Streaming Quality Card (Wi-Fi & Mobile Data)
        Card(
        modifier = Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceOlive),
            border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, BorderMonochrome),
            shape = themeShape(18.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Streaming Audio Quality (YouTube / NewPipe)", color = (TextPrimary), fontWeight = FontWeight.SemiBold)

                Text("Wi-Fi Streaming", color = TextSecondaryMonochrome, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StreamQuality.entries.forEach { quality ->
                        FilterChip(
                            selected = config.wifiQuality == quality,
                            onClick = { onWifiQualityChange(quality) },
                            label = { Text(quality.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipMonochrome,
                                labelColor = Color.White,
                                selectedContainerColor = AccentNeonLime,
                                selectedLabelColor = BgDarkOlive
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = config.wifiQuality == quality,
                                borderColor = BorderMonochrome,
                                selectedBorderColor = AccentNeonLime
                            )
                        )
                    }
                }

                Text("Mobile Data Streaming", color = TextSecondaryMonochrome, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StreamQuality.entries.forEach { quality ->
                        FilterChip(
                            selected = config.mobileQuality == quality,
                            onClick = { onMobileQualityChange(quality) },
                            label = { Text(quality.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipMonochrome,
                                labelColor = Color.White,
                                selectedContainerColor = AccentNeonLime,
                                selectedLabelColor = BgDarkOlive
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = config.mobileQuality == quality,
                                borderColor = BorderMonochrome,
                                selectedBorderColor = AccentNeonLime
                            )
                        )
                    }
                }
            }
        }

        // 2. LastWave Clarity Presets & True-Dolby Spatial Audio
        Card(
        modifier = Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceOlive),
            border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, BorderMonochrome),
            shape = themeShape(18.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Clarity & Spatial DSP", color = (TextPrimary), fontWeight = FontWeight.SemiBold)

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClarityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = config.clarityPreset == preset,
                            onClick = { onClarityChange(preset) },
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipMonochrome,
                                labelColor = Color.White,
                                selectedContainerColor = AccentNeonLime,
                                selectedLabelColor = BgDarkOlive
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = config.clarityPreset == preset,
                                borderColor = BorderMonochrome,
                                selectedBorderColor = AccentNeonLime
                            )
                        )
                    }
                }

                HorizontalDivider(color = (TextPrimary).copy(alpha = 0.08f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("True-Dolby Spatial Widening", color = (TextPrimary))
                        Text("3D Mid-Side soundstage expansion (Auto-pauses in Dual Bud Mode)", color = TextSecondaryMonochrome, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config.trueDolbySpatial,
                        onCheckedChange = { onDolbyToggle(it, config.spatialWidth) },
                        colors = SwitchDefaults.colors(checkedThumbColor = BgDarkOlive, checkedTrackColor = AccentNeonLime, uncheckedThumbColor = TextSecondaryMonochrome, uncheckedTrackColor = ChipMonochrome, uncheckedBorderColor = BorderMonochrome)
                    )
                }

                if (config.trueDolbySpatial) {
                    Text("Spatial Soundstage Width: ${(config.spatialWidth * 100).toInt()}%", color = AccentNeonLime, style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = config.spatialWidth.coerceIn(0.1f, 1.0f),
                        onValueChange = { onDolbyToggle(true, it) },
                        valueRange = 0.1f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = AccentNeonLime, activeTrackColor = AccentNeonLime, inactiveTrackColor = ChipMonochrome)
                    )
                }
            }
        }

        // 3. Loudness Normalization & Skip Silence
        Card(
        modifier = Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceOlive),
            border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, BorderMonochrome),
            shape = themeShape(18.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Loudness Normalization", color = (TextPrimary))
                        Text("Boost quiet tracks & balance volume (+${config.loudnessGainMb / 100} dB)", color = TextSecondaryMonochrome, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config.loudnessNormalize,
                        onCheckedChange = { onLoudnessToggle(it, config.loudnessGainMb) },
                        colors = SwitchDefaults.colors(checkedThumbColor = BgDarkOlive, checkedTrackColor = AccentNeonLime, uncheckedThumbColor = TextSecondaryMonochrome, uncheckedTrackColor = ChipMonochrome, uncheckedBorderColor = BorderMonochrome)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Skip Silence", color = (TextPrimary))
                        Text("Automatically trim dead air in tracks", color = TextSecondaryMonochrome, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config.skipSilence,
                        onCheckedChange = onSkipSilenceToggle,
                        colors = SwitchDefaults.colors(checkedThumbColor = BgDarkOlive, checkedTrackColor = AccentNeonLime, uncheckedThumbColor = TextSecondaryMonochrome, uncheckedTrackColor = ChipMonochrome, uncheckedBorderColor = BorderMonochrome)
                    )
                }
            }
        }
    }
}

/**
 * Modern modal dialog wrapper to present Audio & Playback settings.
 */
@Composable
fun AudioPlaybackSettingsDialog(
    config: AudioPlaybackConfig,
    onDismiss: () -> Unit,
    onWifiQualityChange: (StreamQuality) -> Unit,
    onMobileQualityChange: (StreamQuality) -> Unit,
    onClarityChange: (ClarityPreset) -> Unit,
    onDolbyToggle: (Boolean, Float) -> Unit,
    onLoudnessToggle: (Boolean, Int) -> Unit,
    onSkipSilenceToggle: (Boolean) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f)
                .clip(themeShape(24.dp)),
            color = BgDarkOlive,
            border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, BorderMonochrome)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Audio & Playback",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        ),
                        color = (TextPrimary)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = (TextPrimary)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    item {
                        AudioPlaybackSettingsSection(
                            config = config,
                            onWifiQualityChange = onWifiQualityChange,
                            onMobileQualityChange = onMobileQualityChange,
                            onClarityChange = onClarityChange,
                            onDolbyToggle = onDolbyToggle,
                            onLoudnessToggle = onLoudnessToggle,
                            onSkipSilenceToggle = onSkipSilenceToggle
                        )
                    }
                }
            }
        }
    }
}
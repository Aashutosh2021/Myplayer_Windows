package com.example.myplayer.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Tri-Mode UI Theme Picker allowing users to switch live between:
 * 1. Original UI (Smooth rounded monochrome & purple glass — Light & Dark)
 * 2. Crimson UI (Light-Mode-ONLY Neo-Brutalist multi-color poster — sharp square edges & hard black shadows)
 * 3. Liquid Glass (Optical Skiko glass refraction over animated Silk / Prism backdrops)
 */
@Composable
fun UiThemePickerSection(
    selectedTheme: AppUiTheme = ThemeState.uiTheme,
    isDarkMode: Boolean = ThemeState.isDarkMode,
    onSelectTheme: (AppUiTheme) -> Unit = { ThemeState.setUiTheme(it) },
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            UiThemePreviewCard(
                theme = AppUiTheme.ORIGINAL,
                selected = selectedTheme == AppUiTheme.ORIGINAL,
                isDarkMode = isDarkMode,
                onClick = { onSelectTheme(AppUiTheme.ORIGINAL) },
                modifier = Modifier.weight(1f)
            )
            UiThemePreviewCard(
                theme = AppUiTheme.CRIMSON_POSTER,
                selected = selectedTheme == AppUiTheme.CRIMSON_POSTER,
                isDarkMode = false, // Crimson UI is strictly Light Mode only
                onClick = { onSelectTheme(AppUiTheme.CRIMSON_POSTER) },
                modifier = Modifier.weight(1f)
            )
            if (ThemeState.LIQUID_GLASS_UI_ENABLED) {
                UiThemePreviewCard(
                    theme = AppUiTheme.LIQUID_GLASS,
                    selected = selectedTheme == AppUiTheme.LIQUID_GLASS,
                    isDarkMode = true,
                    onClick = { onSelectTheme(AppUiTheme.LIQUID_GLASS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (selectedTheme == AppUiTheme.ORIGINAL) {
            BitChordAppearanceControlsStrip()
        }

        if (ThemeState.LIQUID_GLASS_UI_ENABLED && selectedTheme == AppUiTheme.LIQUID_GLASS) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassBackdrop.entries.forEach { preset ->
                    val active = ThemeState.liquidGlassBackdrop == preset
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) preset.primaryAccent else Color(0x52121C16),
                        border = BorderStroke(
                            width = if (active) 1.5.dp else 1.dp,
                            color = if (active) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.22f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { ThemeState.setLiquidGlassBackdrop(preset) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(preset.swatchColors))
                                    .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                            )
                            Text(
                                text = preset.displayName,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UiThemePreviewCard(
    theme: AppUiTheme,
    selected: Boolean,
    isDarkMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCrimsonCard = theme == AppUiTheme.CRIMSON_POSTER
    val isLiquidCard = theme == AppUiTheme.LIQUID_GLASS
    val appIsCrimson = ThemeState.isCrimsonTheme
    val cardShape = if (isCrimsonCard || appIsCrimson) RectangleShape else RoundedCornerShape(20.dp)
    val previewShape = if (isCrimsonCard) RectangleShape else RoundedCornerShape(14.dp)

    val accentColor = when (theme) {
        AppUiTheme.ORIGINAL -> if (isDarkMode) Color(0xFF8B5CF6) else Color(0xFF17171C)
        AppUiTheme.CRIMSON_POSTER -> CrimsonHeroRed
        AppUiTheme.LIQUID_GLASS -> Color(0xFFFF6B2B)
    }

    val borderColor by animateColorAsState(
        targetValue = when {
            isCrimsonCard -> CrimsonDayInk
            selected -> accentColor
            appIsCrimson -> CrimsonDayInk
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(220),
        label = "uiThemeBorder"
    )

    val cardBg = when {
        isCrimsonCard && selected -> Color(0xFFFFF3C4)
        isCrimsonCard -> CrimsonDayBg
        selected -> accentColor.copy(alpha = if (isDarkMode) 0.14f else 0.08f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val mockCanvasBg = when (theme) {
        AppUiTheme.ORIGINAL -> if (isDarkMode) Color(0xFF070709) else Color(0xFFFFFFFF)
        AppUiTheme.CRIMSON_POSTER -> CrimsonDayBg
        AppUiTheme.LIQUID_GLASS -> Color(0xFF071C0B)
    }
    val mockCardBg = when (theme) {
        AppUiTheme.ORIGINAL -> if (isDarkMode) Color(0xFF141418) else Color(0xFFF3F5F8)
        AppUiTheme.CRIMSON_POSTER -> CrimsonDaySurface
        AppUiTheme.LIQUID_GLASS -> Color(0x4DFFFFFF)
    }
    val mockHeroBrush = when (theme) {
        AppUiTheme.ORIGINAL -> Brush.horizontalGradient(
            listOf(Color(0xFF5D218E), Color(0xFF831886), Color(0xFFA70F7B))
        )
        AppUiTheme.CRIMSON_POSTER -> Brush.horizontalGradient(
            listOf(CrimsonHeroRed, CrimsonHeroRed)
        )
        AppUiTheme.LIQUID_GLASS -> Brush.horizontalGradient(
            listOf(Color(0xFF13681B), Color(0xFF4AC43A), Color(0xFFFF6B2B))
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val effectiveBorderColor = if (isFocused) accentColor else borderColor
    val effectiveBorderWidth = if (isFocused) 3.dp else if (isCrimsonCard || selected || appIsCrimson) 2.dp else 1.dp

    Surface(
        shape = cardShape,
        color = cardBg,
        border = BorderStroke(effectiveBorderWidth, effectiveBorderColor),
        modifier = modifier
            .then(
                if (isCrimsonCard || appIsCrimson) {
                    Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp, shadowColor = CrimsonDayInk, enabled = true)
                } else Modifier
            )
            .clip(cardShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .semantics {
                this.selected = selected
                this.role = Role.RadioButton
            }
            .onKeyEvent {
                if (it.type == KeyEventType.KeyDown &&
                    (it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.Spacebar)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live Mini App Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .then(
                        if (isCrimsonCard) {
                            Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        } else Modifier
                    )
                    .clip(previewShape)
                    .background(mockCanvasBg)
                    .border(
                        width = if (isCrimsonCard) 2.dp else 1.dp,
                        color = if (isCrimsonCard) {
                            CrimsonDayInk
                        } else {
                            if (isDarkMode) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f)
                        },
                        shape = previewShape
                    )
                    .padding(if (isCrimsonCard) 0.dp else 8.dp)
            ) {
                if (isCrimsonCard) {
                    // Multi-color horizontal bands matching the Neo-Brutalist Light Poster screenshots
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Top Red Band with crisp white pill/square button + black shadow
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .background(CrimsonHeroRed)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .height(10.dp)
                                        .fillMaxWidth(0.45f)
                                        .brutalistShadow(2.dp, 2.dp, CrimsonDayInk, enabled = true)
                                        .background(Color.White)
                                        .border(1.dp, CrimsonDayInk)
                                )
                                Box(
                                    modifier = Modifier
                                        .background(CrimsonGold)
                                        .border(1.dp, CrimsonDayInk)
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "LIGHT",
                                        fontSize = 7.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CrimsonDayInk
                                    )
                                }
                            }
                        }
                        // Emerald Green Band
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .background(CrimsonEmerald)
                                .border(BorderStroke(1.dp, CrimsonDayInk))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(7.dp)
                                    .fillMaxWidth(0.62f)
                                    .background(Color.White)
                            )
                        }
                        // Cobalt Royal Blue Band
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .background(CrimsonRoyalBlue)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(7.dp)
                                    .fillMaxWidth(0.52f)
                                    .background(CrimsonGold)
                            )
                        }
                        // Sunburst Yellow Footer Band
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .background(CrimsonGold)
                                .border(BorderStroke(1.dp, CrimsonDayInk))
                        )
                    }
                } else if (isLiquidCard) {
                    // Optical emerald silk + refractive glass pill preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(66.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF051808), Color(0xFF1A7D22), Color(0xFF8CE04A), Color(0xFF0B2B10))
                                )
                            )
                            .padding(6.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x3DFFFFFF))
                                    .border(1.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF6B2B))
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x4D0D1A12))
                                    .border(
                                        1.dp,
                                        Brush.horizontalGradient(
                                            listOf(Color.White.copy(alpha = 0.75f), Color(0xAAFF7A2F), Color(0xAA9EFF7A))
                                        ),
                                        RoundedCornerShape(10.dp)
                                    )
                            )
                        }
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val mockDot1 = if (isDarkMode) Color(0xFFF5F5F7) else Color(0xFF17171C)
                        val mockDot2 = Color(0xFF8B5CF6)
                        val mockDot3 = Color(0xFFA70F7B)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(8.dp)
                                    .fillMaxWidth(0.42f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(mockDot1.copy(alpha = 0.9f))
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(mockDot1))
                                Box(Modifier.size(7.dp).clip(CircleShape).background(mockDot2))
                                Box(Modifier.size(7.dp).clip(CircleShape).background(mockDot3))
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(mockCardBg)
                        )

                        Spacer(Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(mockHeroBrush)
                                .padding(horizontal = 7.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }

            // Title + Active Checkmark
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = theme.displayName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isCrimsonCard) CrimsonDayInk else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = theme.tagline,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = if (isCrimsonCard) CrimsonDayMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val CrimsonPickerSwatches: List<Color> = listOf(
    Color(0xFFC81912), Color(0xFFE8302A), Color(0xFFFF5722), Color(0xFFD62828),
    Color(0xFFF7C61D), Color(0xFFFFD32A), Color(0xFFF4A261), Color(0xFFFF9F1C),
    Color(0xFF0E7A43), Color(0xFF00B894), Color(0xFF2A9D8F), Color(0xFF0D736B),
    Color(0xFF144BC6), Color(0xFF0984E3), Color(0xFF1D3557), Color(0xFF5C7AEA),
    Color(0xFFC01860), Color(0xFF8E44AD), Color(0xFF7B2CBF), Color(0xFFFF8FAB),
    Color(0xFFFBF7EE), Color(0xFFFFFFFF), Color(0xFFEAE2D0), Color(0xFF111111)
)

/**
 * Crimson UI custom color studio:
 * - Presets row for quick 1-tap palettes
 * - Navbar, active tab, MiniPlayer & canvas customization
 * - Multi-color poster band slots (Band 1..6)
 */
@Composable
fun CrimsonColorCustomizerSection(
    palette: CrimsonCustomPalette = ThemeState.crimsonPalette,
    onUpdateSlot: (CrimsonColorSlot, Color) -> Unit = { slot, color ->
        ThemeState.updateCrimsonColor(slot, color)
    },
    onApplyPreset: (CrimsonCustomPalette) -> Unit = { ThemeState.setCrimsonPalette(it) },
    onReset: () -> Unit = { ThemeState.resetCrimsonPalette() },
    modifier: Modifier = Modifier
) {
    var editingSlot by remember { mutableStateOf<CrimsonColorSlot?>(null) }
    var recentCustomColors by remember { mutableStateOf<List<Color>>(emptyList()) }
    val surfaceSlots = remember { CrimsonColorSlot.entries.filter { !it.isBand } }
    val bandSlots = remember { CrimsonColorSlot.entries.filter { it.isBand } }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Crimson Color Studio",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    color = CrimsonDayInk
                )
                Text(
                    text = "Presets + Unlimited Color Picker \u2022 Tap any box to pick any color",
                    fontSize = 11.sp,
                    color = CrimsonDayMuted
                )
            }
            if (palette != CrimsonCustomPalette.Default) {
                Surface(
                    shape = RectangleShape,
                    color = CrimsonGold,
                    border = BorderStroke(1.5.dp, CrimsonDayInk),
                    modifier = Modifier
                        .brutalistShadow(2.dp, 2.dp, CrimsonDayInk, enabled = true)
                        .clickable(onClick = onReset)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RestartAlt,
                            contentDescription = "Reset colors",
                            tint = CrimsonDayInk,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Reset",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = CrimsonDayInk
                        )
                    }
                }
            }
        }

        // Quick 1-Tap Palettes
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "QUICK PALETTES",
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp,
                color = CrimsonDayMuted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CrimsonPalettePresets.forEach { preset ->
                    val isSelected = palette == preset.palette
                    Surface(
                        shape = RectangleShape,
                        color = if (isSelected) CrimsonDaySurfaceHigh else Color.White,
                        border = BorderStroke(if (isSelected) 2.dp else 1.5.dp, CrimsonDayInk),
                        modifier = Modifier
                            .brutalistShadow(2.5.dp, 2.5.dp, CrimsonDayInk, enabled = true)
                            .clickable { onApplyPreset(preset.palette) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                listOf(
                                    preset.palette.band1,
                                    preset.palette.band2,
                                    preset.palette.band3,
                                    preset.palette.band4
                                ).forEach { swatch ->
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(swatch)
                                            .border(1.dp, CrimsonDayInk)
                                    )
                                }
                            }
                            Text(
                                text = preset.name,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                                color = CrimsonDayInk
                            )
                        }
                    }
                }
            }
        }

        // Navbar, MiniPlayer & Canvas
        CrimsonSlotGrid(
            title = "NAVBAR, MINIPLAYER & BACKGROUND",
            slots = surfaceSlots,
            palette = palette,
            onSlotClick = { editingSlot = it }
        )

        // Multi-color Poster Bands (1..6)
        CrimsonSlotGrid(
            title = "MULTI-COLOR POSTER BANDS (1–6)",
            slots = bandSlots,
            palette = palette,
            onSlotClick = { editingSlot = it }
        )
    }

    editingSlot?.let { slot ->
        CrimsonColorPickerDialog(
            slot = slot,
            initialColor = slot.read(palette),
            recentColors = recentCustomColors,
            onDismiss = { editingSlot = null },
            onResetSlot = {
                onUpdateSlot(slot, slot.defaultColor)
                editingSlot = null
            },
            onApply = { chosen ->
                onUpdateSlot(slot, chosen)
                recentCustomColors = (listOf(chosen) + recentCustomColors)
                    .distinctBy { colorToHex(it) }
                    .take(8)
                editingSlot = null
            }
        )
    }
}

@Composable
private fun CrimsonSlotGrid(
    title: String,
    slots: List<CrimsonColorSlot>,
    palette: CrimsonCustomPalette,
    onSlotClick: (CrimsonColorSlot) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp,
            color = CrimsonDayMuted
        )
        slots.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { slot ->
                    CrimsonColorSlotCard(
                        slot = slot,
                        color = slot.read(palette),
                        onClick = { onSlotClick(slot) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CrimsonColorSlotCard(
    slot: CrimsonColorSlot,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RectangleShape,
        color = Color.White,
        border = BorderStroke(1.5.dp, CrimsonDayInk),
        modifier = modifier
            .brutalistShadow(2.5.dp, 2.5.dp, CrimsonDayInk, enabled = true)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(color)
                    .border(1.5.dp, CrimsonDayInk)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slot.label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = CrimsonDayInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = colorToHex(color),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = CrimsonDayMuted
                )
            }
            // Rainbow Color Picker trigger badge for every individual box
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                Color(0xFFFF1E56),
                                Color(0xFFFFD32A),
                                Color(0xFF00B894),
                                Color(0xFF0984E3),
                                Color(0xFF8E44AD),
                                Color(0xFFFF1E56)
                            )
                        )
                    )
                    .border(1.5.dp, CrimsonDayInk),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(Color.White.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Colorize,
                        contentDescription = "Pick custom color for ${slot.label}",
                        tint = CrimsonDayInk,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

private enum class CrimsonPickerTab(val label: String) {
    SPECTRUM("Spectrum"),
    RGB("RGB"),
    PRESETS("Presets")
}

@Composable
private fun CrimsonColorPickerDialog(
    slot: CrimsonColorSlot,
    initialColor: Color,
    recentColors: List<Color> = emptyList(),
    onDismiss: () -> Unit,
    onResetSlot: () -> Unit,
    onApply: (Color) -> Unit
) {
    val initHsv = remember(initialColor) { colorToHsv(initialColor) }
    var hue by remember { mutableFloatStateOf(initHsv.first) }
    var sat by remember { mutableFloatStateOf(initHsv.second) }
    var brightness by remember { mutableFloatStateOf(initHsv.third) }
    var selectedColor by remember { mutableStateOf(initialColor) }
    var hexInput by remember { mutableStateOf(colorToHex(initialColor)) }
    var activeTab by remember { mutableStateOf(CrimsonPickerTab.SPECTRUM) }

    var redVal by remember { mutableIntStateOf((initialColor.red * 255f).roundToInt().coerceIn(0, 255)) }
    var greenVal by remember { mutableIntStateOf((initialColor.green * 255f).roundToInt().coerceIn(0, 255)) }
    var blueVal by remember { mutableIntStateOf((initialColor.blue * 255f).roundToInt().coerceIn(0, 255)) }

    fun syncFromColor(color: Color) {
        selectedColor = color
        val hsv = colorToHsv(color)
        hue = hsv.first
        sat = hsv.second
        brightness = hsv.third
        redVal = (color.red * 255f).roundToInt().coerceIn(0, 255)
        greenVal = (color.green * 255f).roundToInt().coerceIn(0, 255)
        blueVal = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        hexInput = colorToHex(color)
    }

    fun syncFromHsv(nextHue: Float = hue, nextSat: Float = sat, nextBrightness: Float = brightness) {
        hue = nextHue.coerceIn(0f, 360f)
        sat = nextSat.coerceIn(0f, 1f)
        brightness = nextBrightness.coerceIn(0f, 1f)
        val next = Color.hsv(hue, sat, brightness)
        selectedColor = next
        redVal = (next.red * 255f).roundToInt().coerceIn(0, 255)
        greenVal = (next.green * 255f).roundToInt().coerceIn(0, 255)
        blueVal = (next.blue * 255f).roundToInt().coerceIn(0, 255)
        hexInput = colorToHex(next)
    }

    fun syncFromRgb(r: Int = redVal, g: Int = greenVal, b: Int = blueVal) {
        redVal = r.coerceIn(0, 255)
        greenVal = g.coerceIn(0, 255)
        blueVal = b.coerceIn(0, 255)
        val next = Color(redVal, greenVal, blueVal)
        selectedColor = next
        val hsv = colorToHsv(next)
        hue = hsv.first
        sat = hsv.second
        brightness = hsv.third
        hexInput = colorToHex(next)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RectangleShape,
            color = CrimsonDayBg,
            border = BorderStroke(2.5.dp, CrimsonDayInk),
            modifier = Modifier
                .fillMaxWidth()
                .brutalistShadow(6.dp, 6.dp, CrimsonDayInk, enabled = true)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live Before -> After Split Neo-Brutalist Preview Header
                val previewInk = contrastInkFor(selectedColor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, CrimsonDayInk)
                ) {
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(60.dp)
                            .background(initialColor)
                            .clickable { syncFromColor(initialColor) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "OLD",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = contrastInkFor(initialColor)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(60.dp)
                            .background(selectedColor)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = slot.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = previewInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${colorToHex(selectedColor)} \u2022 RGB($redVal, $greenVal, $blueVal)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = previewInk.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RectangleShape,
                                color = Color.White,
                                border = BorderStroke(1.5.dp, CrimsonDayInk),
                                modifier = Modifier.clickable {
                                    syncFromHsv(
                                        nextHue = Random.nextFloat() * 360f,
                                        nextSat = 0.45f + Random.nextFloat() * 0.55f,
                                        nextBrightness = 0.45f + Random.nextFloat() * 0.55f
                                    )
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shuffle,
                                    contentDescription = "Random color",
                                    tint = CrimsonDayInk,
                                    modifier = Modifier
                                        .padding(5.dp)
                                        .size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Mode Selector: Unlimited Spectrum | Exact RGB | Quick Presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CrimsonPickerTab.entries.forEach { tab ->
                        val isSelected = tab == activeTab
                        Surface(
                            shape = RectangleShape,
                            color = if (isSelected) CrimsonDayInk else Color.White,
                            border = BorderStroke(1.5.dp, CrimsonDayInk),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { activeTab = tab }
                        ) {
                            Text(
                                text = tab.label.uppercase(),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isSelected) Color.White else CrimsonDayInk,
                                modifier = Modifier
                                    .padding(vertical = 7.dp)
                                    .fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                when (activeTab) {
                    CrimsonPickerTab.SPECTRUM -> {
                        // 2D Unlimited Saturation x Brightness Spectrum Pad
                        Text(
                            text = "UNLIMITED COLOR SPECTRUM (DRAG ANYWHERE)",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp,
                            color = CrimsonDayMuted
                        )
                        CrimsonSaturationBrightnessPad(
                            hue = hue,
                            saturation = sat,
                            brightness = brightness,
                            onChanged = { newSat, newBri ->
                                syncFromHsv(nextSat = newSat, nextBrightness = newBri)
                            }
                        )

                        // Full 360-degree Rainbow Hue Bar
                        Text(
                            text = "HUE SPECTRUM (${hue.roundToInt()}\u00B0)",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp,
                            color = CrimsonDayMuted
                        )
                        CrimsonRainbowHueBar(
                            hue = hue,
                            onHueChanged = { newHue ->
                                syncFromHsv(nextHue = newHue)
                            }
                        )
                    }

                    CrimsonPickerTab.RGB -> {
                        CrimsonChannelSlider(
                            label = "Red (R)",
                            value = redVal,
                            accent = Color(0xFFE8302A),
                            onValueChange = { syncFromRgb(r = it) }
                        )
                        CrimsonChannelSlider(
                            label = "Green (G)",
                            value = greenVal,
                            accent = Color(0xFF0E7A43),
                            onValueChange = { syncFromRgb(g = it) }
                        )
                        CrimsonChannelSlider(
                            label = "Blue (B)",
                            value = blueVal,
                            accent = Color(0xFF144BC6),
                            onValueChange = { syncFromRgb(b = it) }
                        )
                    }

                    CrimsonPickerTab.PRESETS -> {
                        if (recentColors.isNotEmpty()) {
                            Text(
                                text = "RECENT CUSTOM COLORS",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp,
                                color = CrimsonDayMuted
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                recentColors.forEach { rc ->
                                    val isMatch = colorToHex(rc) == colorToHex(selectedColor)
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .background(rc)
                                            .border(if (isMatch) 2.5.dp else 1.5.dp, CrimsonDayInk)
                                            .clickable { syncFromColor(rc) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isMatch) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Selected",
                                                tint = contrastInkFor(rc),
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 24 Quick Swatches (6 x 4)
                        Text(
                            text = "QUICK SWATCHES",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp,
                            color = CrimsonDayMuted
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CrimsonPickerSwatches.chunked(6).forEach { rowColors ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowColors.forEach { swatch ->
                                        val isMatch = colorToHex(swatch) == colorToHex(selectedColor)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(30.dp)
                                                .background(swatch)
                                                .border(if (isMatch) 2.5.dp else 1.5.dp, CrimsonDayInk)
                                                .clickable { syncFromColor(swatch) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isMatch) {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = "Selected",
                                                    tint = contrastInkFor(swatch),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Hex Input (Always accessible for exact #RRGGBB colors)
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { typed ->
                        val cleaned = typed.uppercase().take(7)
                        hexInput = cleaned
                        parseHexColorOrNull(cleaned)?.let { parsed ->
                            syncFromColor(parsed)
                        }
                    },
                    label = { Text("Hex Code (#RRGGBB)") },
                    singleLine = true,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth()
                )

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onResetSlot) {
                        Text(
                            text = "Reset",
                            fontWeight = FontWeight.Bold,
                            color = CrimsonDayMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = "Cancel",
                                fontWeight = FontWeight.Bold,
                                color = CrimsonDayInk
                            )
                        }
                        Surface(
                            shape = RectangleShape,
                            color = selectedColor,
                            border = BorderStroke(2.dp, CrimsonDayInk),
                            modifier = Modifier
                                .brutalistShadow(2.5.dp, 2.5.dp, CrimsonDayInk, enabled = true)
                                .clickable { onApply(selectedColor) }
                        ) {
                            Text(
                                text = "Apply",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                color = contrastInkFor(selectedColor),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrimsonSaturationBrightnessPad(
    hue: Float,
    saturation: Float,
    brightness: Float,
    onChanged: (Float, Float) -> Unit
) {
    val hueColor = remember(hue) { Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .border(2.dp, CrimsonDayInk)
            .pointerInput(hue) {
                detectTapGestures { offset ->
                    val s = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val v = (1f - (offset.y / size.height.coerceAtLeast(1))).coerceIn(0f, 1f)
                    onChanged(s, v)
                }
            }
            .pointerInput(hue) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val s = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val v = (1f - (change.position.y / size.height.coerceAtLeast(1))).coerceIn(0f, 1f)
                    onChanged(s, v)
                }
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            // Horizontal: White -> Pure Hue
            drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
            // Vertical: Transparent -> Black
            drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))

            val cx = (saturation.coerceIn(0f, 1f) * size.width)
            val cy = ((1f - brightness.coerceIn(0f, 1f)) * size.height)
            val picked = Color.hsv(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), brightness.coerceIn(0f, 1f))
            // Crisp Neo-Brutalist crosshair reticle
            drawCircle(color = CrimsonDayInk, radius = 10.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 3.dp.toPx()))
            drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 2.dp.toPx()))
            drawCircle(color = picked, radius = 6.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

@Composable
private fun CrimsonRainbowHueBar(
    hue: Float,
    onHueChanged: (Float) -> Unit
) {
    val rainbowColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .border(2.dp, CrimsonDayInk)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val nextHue = ((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 360f)
                    onHueChanged(nextHue)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val nextHue = ((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 360f)
                    onHueChanged(nextHue)
                }
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRect(brush = Brush.horizontalGradient(rainbowColors))
            val thumbX = (hue.coerceIn(0f, 360f) / 360f) * size.width
            val thumbWidth = 8.dp.toPx()
            val left = (thumbX - thumbWidth / 2f).coerceIn(0f, (size.width - thumbWidth).coerceAtLeast(0f))
            drawRect(
                color = Color.White,
                topLeft = Offset(left, 0f),
                size = Size(thumbWidth, size.height)
            )
            drawRect(
                color = CrimsonDayInk,
                topLeft = Offset(left, 0f),
                size = Size(thumbWidth, size.height),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

@Composable
private fun CrimsonChannelSlider(
    label: String,
    value: Int,
    accent: Color,
    onValueChange: (Int) -> Unit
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
                fontWeight = FontWeight.Bold,
                color = CrimsonDayInk
            )
            Text(
                text = value.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = CrimsonDayMuted
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = CrimsonDayInk,
                activeTrackColor = accent,
                inactiveTrackColor = CrimsonDaySurfaceLow
            )
        )
    }
}
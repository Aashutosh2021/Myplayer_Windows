package com.example.myplayer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * App-wide MyPlayer theme with Dual UI Theme support:
 * - Original UI: Smooth rounded Material3 glass (Light & Dark)
 * - Crimson UI: Light-Mode-ONLY Neo-Brutalist Poster UI (sharp 0.dp square edges, solid black ink borders, multi-color bands)
 */
private val MyPlayerNightColorScheme = darkColorScheme(
    primary                 = PureWhite,                 // white accent on dark
    onPrimary               = CharcoalPrimary,           // dark text/icon on white
    primaryContainer        = Color(0xFF3A3A42),         // MyPlayer primary pill
    onPrimaryContainer      = Color(0xFFFFFFFF),
    secondary               = Color(0xFF9A9AA6),         // MyPlayer secondary text
    onSecondary             = CharcoalPrimary,
    secondaryContainer      = Color(0xFF1B1B20),         // MyPlayer secondary pill
    onSecondaryContainer    = Color(0xFFFFFFFF),
    tertiary                = Color(0xFF8B5CF6),         // MyPlayer accent purple
    onTertiary              = Color(0xFFFFFFFF),
    background              = Color(0xFF070709),         // MyPlayerBlack
    onBackground            = Color(0xFFF5F5F7),         // MyPlayerTextPrimary
    surface                 = Color(0xFF141418),         // MyPlayerSurface
    onSurface               = Color(0xFFF5F5F7),
    surfaceVariant          = Color(0xFF1E1E24),         // MyPlayerSurfaceHigh
    onSurfaceVariant        = Color(0xFF9A9AA6),         // MyPlayerTextSecondary
    surfaceContainerLowest  = Color(0xFF070709),
    surfaceContainerLow     = Color(0xFF101014),
    surfaceContainer        = Color(0xFF141418),
    surfaceContainerHigh    = Color(0xFF1E1E24),
    surfaceContainerHighest = Color(0xFF282830),
    outline                 = Color(0xFF282830),         // MyPlayerCardBorder
    outlineVariant          = Color(0xFF282830),
    error                   = Color(0xFFFF5252),
    onError                 = PureWhite,
    errorContainer          = Color(0xFF3A1A1C),
    onErrorContainer        = Color(0xFFFFB4AB)
)

private val MyPlayerDayColorScheme = lightColorScheme(
    primary                 = Color(0xFF17171C),         // near-black accent on light
    onPrimary               = Color(0xFFFFFFFF),
    primaryContainer        = Color(0xFFEDEDEF),         // light primary pill
    onPrimaryContainer      = Color(0xFF17171C),
    secondary               = Color(0xFF6B6B76),         // light secondary text
    onSecondary             = Color(0xFFFFFFFF),
    secondaryContainer      = Color(0xFFF5F5F7),         // light secondary pill
    onSecondaryContainer    = Color(0xFF17171C),
    tertiary                = Color(0xFF8B5CF6),
    onTertiary              = Color(0xFFFFFFFF),
    background              = Color(0xFFFFFFFF),
    onBackground            = Color(0xFF17171C),
    surface                 = Color(0xFFF7F7F9),
    onSurface               = Color(0xFF17171C),
    surfaceVariant          = Color(0xFFEFEFF2),
    onSurfaceVariant        = Color(0xFF6B6B76),
    surfaceContainerLowest  = Color(0xFFFFFFFF),
    surfaceContainerLow     = Color(0xFFF7F7F9),
    surfaceContainer        = Color(0xFFF2F2F4),
    surfaceContainerHigh    = Color(0xFFEFEFF2),
    surfaceContainerHighest = Color(0xFFE2E2E8),
    outline                 = Color(0xFFE2E2E8),
    outlineVariant          = Color(0xFFE2E2E8),
    error                   = Color(0xFFD32F2F),
    onError                 = Color(0xFFFFFFFF),
    errorContainer          = Color(0xFFFFDAD6),
    onErrorContainer        = Color(0xFF93000A)
)

// ── Crimson Neo-Brutalist UI — Strictly Light Mode Only ──
private fun crimsonPosterColorScheme(p: CrimsonCustomPalette) = lightColorScheme(
    primary                 = p.band1,
    onPrimary               = contrastInkFor(p.band1),
    primaryContainer        = Color(0xFFFCE3E0),
    onPrimaryContainer      = CrimsonDayInk,
    secondary               = CrimsonDayInk,
    onSecondary             = PureWhite,
    secondaryContainer      = p.band4,
    onSecondaryContainer    = contrastInkFor(p.band4),
    tertiary                = p.band3,
    onTertiary              = contrastInkFor(p.band3),
    tertiaryContainer       = Color(0xFFD6F0ED),
    onTertiaryContainer     = CrimsonDayInk,
    background              = p.canvasBg,
    onBackground            = contrastInkFor(p.canvasBg),
    surface                 = CrimsonDaySurface,
    onSurface               = CrimsonDayInk,
    surfaceVariant          = CrimsonDaySurfaceLow,
    onSurfaceVariant        = CrimsonDayMuted,
    surfaceContainerLowest  = CrimsonDaySurface,
    surfaceContainerLow     = CrimsonDaySurfaceLow,
    surfaceContainer        = CrimsonDaySurface,
    surfaceContainerHigh    = CrimsonDaySurfaceHigh,
    surfaceContainerHighest = Color(0xFFFFE58F),
    outline                 = CrimsonDayInk,
    outlineVariant          = CrimsonDayInk,
    error                   = Color(0xFFB3261E),
    onError                 = PureWhite,
    errorContainer          = Color(0xFFFFDAD6),
    onErrorContainer        = Color(0xFF93000A)
)

/** Sharp 0.dp Neo-Brutalist shapes applied globally to Material3 components in Crimson UI. */
val CrimsonBrutalistShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

@Composable
fun MyPlayerTheme(
    darkTheme: Boolean = ThemeState.isDarkMode,
    uiTheme: AppUiTheme = ThemeState.uiTheme,
    content: @Composable () -> Unit
) {
    // Crimson UI is strictly Light Mode only (Dark Mode removed from Crimson UI)
    val effectiveDarkTheme = if (uiTheme == AppUiTheme.CRIMSON_POSTER) false else darkTheme

    val crimsonPalette = ThemeState.crimsonPalette
    val colorScheme = when (uiTheme) {
        AppUiTheme.ORIGINAL -> if (effectiveDarkTheme) MyPlayerNightColorScheme else MyPlayerDayColorScheme
        AppUiTheme.CRIMSON_POSTER -> crimsonPosterColorScheme(crimsonPalette)
    }

    val shapes = when (uiTheme) {
        AppUiTheme.ORIGINAL -> MaterialTheme.shapes
        AppUiTheme.CRIMSON_POSTER -> CrimsonBrutalistShapes
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes      = shapes,
        typography  = Typography,
        content     = content
    )
}
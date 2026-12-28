package com.example.myplayer.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * App-wide MyPlayer theme with Tri-Mode UI support:
 * - Original UI: Smooth rounded Material3 glass (Light & Dark)
 * - Crimson UI: Light-Mode-ONLY Neo-Brutalist Poster UI (sharp 0.dp square edges, solid black ink borders, multi-color bands)
 * - Liquid Glass: Optical Skiko glass over animated silk/prism backdrop
 */
internal val MyPlayerNightColorScheme = darkColorScheme(
    primary                 = BitChordKeyColorDark,      // #FA586A
    onPrimary               = Color.White,
    primaryContainer        = Color(0x33FA586A),
    onPrimaryContainer      = Color.White,
    secondary               = Color.White.copy(alpha = 0.64f),
    onSecondary             = Color.White,
    secondaryContainer      = Color(0xFF2C2C2E),
    onSecondaryContainer    = Color.White.copy(alpha = 0.92f),
    tertiary                = Color(0xFFFA233B),
    onTertiary              = Color.White,
    background              = BitChordPageDark,          // #1F1F1F
    onBackground            = Color.White.copy(alpha = 0.92f),
    surface                 = Color(0xFF262628),
    onSurface               = Color.White.copy(alpha = 0.92f),
    surfaceVariant          = Color(0xFF2C2C2E),
    onSurfaceVariant        = Color.White.copy(alpha = 0.64f),
    surfaceContainerLowest  = BitChordPageDark,
    surfaceContainerLow     = Color(0xFF242426),
    surfaceContainer        = Color(0xFF28282C),
    surfaceContainerHigh    = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF3A3A3C),
    outline                 = Color.White.copy(alpha = 0.10f),
    outlineVariant          = Color.White.copy(alpha = 0.10f),
    error                   = Color(0xFFFF453A),
    onError                 = Color.White,
    errorContainer          = Color(0xFF3A1A1C),
    onErrorContainer        = Color(0xFFFFB4AB)
)

private val MyPlayerDayColorScheme = lightColorScheme(
    primary                 = BitChordKeyColorLight,     // #D60017
    onPrimary               = Color.White,
    primaryContainer        = Color(0x1FD60017),
    onPrimaryContainer      = BitChordKeyColorLight,
    secondary               = Color.Black.copy(alpha = 0.56f),
    onSecondary             = Color.White,
    secondaryContainer      = Color(0xFFF2F2F7),
    onSecondaryContainer    = Color.Black.copy(alpha = 0.88f),
    tertiary                = BitChordKeyColorLight,
    onTertiary              = Color.White,
    background              = BitChordPageLight,         // #FFFFFF
    onBackground            = Color.Black.copy(alpha = 0.88f),
    surface                 = Color(0xFFF5F5F7),
    onSurface               = Color.Black.copy(alpha = 0.88f),
    surfaceVariant          = Color(0xFFEFEFF2),
    onSurfaceVariant        = Color.Black.copy(alpha = 0.56f),
    surfaceContainerLowest  = BitChordPageLight,
    surfaceContainerLow     = Color(0xFFF5F5F7),
    surfaceContainer        = Color(0xFFF2F2F7),
    surfaceContainerHigh    = Color(0xFFEFEFF2),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    outline                 = Color.Black.copy(alpha = 0.10f),
    outlineVariant          = Color.Black.copy(alpha = 0.10f),
    error                   = Color(0xFFFF3B30),
    onError                 = Color.White,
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
    onSecondary             = Color.White,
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
    onError                 = Color.White,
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

/** Luminous optical glass color scheme designed over live [LiquidGlassBackdropLayer] silk. */
private fun liquidGlassColorScheme(backdrop: LiquidGlassBackdrop) = darkColorScheme(
    primary                 = backdrop.primaryAccent,
    onPrimary               = Color.White,
    primaryContainer        = backdrop.primaryAccent.copy(alpha = 0.28f),
    onPrimaryContainer      = Color.White,
    secondary               = Color(0xFFD6E8DB),
    onSecondary             = Color(0xFF0A140E),
    secondaryContainer      = Color(0x52121D16),
    onSecondaryContainer    = Color.White,
    tertiary                = Color(0xFFA8F568),
    onTertiary              = Color(0xFF0A140E),
    background              = Color.Transparent,
    onBackground            = Color.White,
    surface                 = Color(0x660E1712),
    onSurface               = Color.White,
    surfaceVariant          = Color(0x5C131F18),
    onSurfaceVariant        = Color(0xCCFFFFFF),
    surfaceContainerLowest  = Color(0x400A100C),
    surfaceContainerLow     = Color(0x520E1712),
    surfaceContainer        = Color(0x66121C16),
    surfaceContainerHigh    = Color(0x7818251E),
    surfaceContainerHighest = Color(0x8C203028),
    outline                 = Color(0x55FFFFFF),
    outlineVariant          = Color(0x38FFFFFF),
    error                   = Color(0xFFFF5E5E),
    onError                 = Color.White,
    errorContainer          = Color(0x664A1515),
    onErrorContainer        = Color(0xFFFFDAD6)
)

val LiquidGlassShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MyPlayerTheme(
    darkTheme: Boolean = ThemeState.isDarkMode,
    uiTheme: AppUiTheme = ThemeState.uiTheme,
    content: @Composable () -> Unit
) {
    val resolvedUiTheme = if (!ThemeState.LIQUID_GLASS_UI_ENABLED && uiTheme == AppUiTheme.LIQUID_GLASS) {
        AppUiTheme.ORIGINAL
    } else {
        uiTheme
    }
    val effectiveDarkTheme = when (resolvedUiTheme) {
        AppUiTheme.CRIMSON_POSTER -> false
        AppUiTheme.LIQUID_GLASS -> true
        AppUiTheme.ORIGINAL -> darkTheme
    }

    val crimsonPalette = ThemeState.crimsonPalette
    val colorScheme = when (resolvedUiTheme) {
        AppUiTheme.ORIGINAL -> if (effectiveDarkTheme) MyPlayerNightColorScheme else MyPlayerDayColorScheme
        AppUiTheme.CRIMSON_POSTER -> crimsonPosterColorScheme(crimsonPalette)
        AppUiTheme.LIQUID_GLASS -> liquidGlassColorScheme(ThemeState.liquidGlassBackdrop)
    }

    val shapes = when (resolvedUiTheme) {
        AppUiTheme.ORIGINAL -> MaterialTheme.shapes
        AppUiTheme.CRIMSON_POSTER -> CrimsonBrutalistShapes
        AppUiTheme.LIQUID_GLASS -> LiquidGlassShapes
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes      = shapes,
        typography  = Typography,
        content     = content
    )
}

/**
 * Full-screen animated optical silk / prism backdrop rendered behind the app on Compose Desktop
 * (pure Skiko multi-layer gradients + animated silk lobes; no AGSL RuntimeShader needed).
 * Drives [LiquidGlassClock] so floating glass surfaces stay synchronized.
 */
@Composable
fun LiquidGlassBackdropLayer(
    backdrop: LiquidGlassBackdrop = ThemeState.liquidGlassBackdrop,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "liquidSilkTime")
    val phaseState: State<Float> = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 62.83185f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 48_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "silkPhase"
    )

    val colors = backdrop.swatchColors
    val deep = colors[0]
    val mid = colors[1]
    val highlight = colors[2]
    val isPrism = backdrop == LiquidGlassBackdrop.OBSIDIAN_PRISM

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.height > 0) {
                    LiquidGlassClock.screenWidthPx = sz.width.toFloat()
                    LiquidGlassClock.screenHeightPx = sz.height.toFloat()
                }
            }
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val baseBrush = Brush.linearGradient(
                    colors = listOf(
                        deep,
                        mid.copy(alpha = if (isPrism) 0.85f else 0.92f),
                        deep,
                        highlight.copy(alpha = if (isPrism) 0.24f else 0.42f),
                        deep
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
                val vignetteBrush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f)),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = maxOf(w, h) * 0.78f
                )

                onDrawBehind {
                    val t = phaseState.value * 0.45f
                    LiquidGlassClock.phase = phaseState.value

                    drawRect(brush = baseBrush)

                    val cx1 = w * (0.28f + 0.16f * sin(t * 0.7f))
                    val cy1 = h * (0.30f + 0.14f * cos(t * 0.55f))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                mid.copy(alpha = if (isPrism) 0.50f else 0.65f),
                                highlight.copy(alpha = if (isPrism) 0.18f else 0.28f),
                                Color.Transparent
                            ),
                            center = Offset(cx1, cy1),
                            radius = maxOf(w, h) * 0.58f
                        ),
                        radius = maxOf(w, h) * 0.58f,
                        center = Offset(cx1, cy1)
                    )

                    val cx2 = w * (0.74f + 0.14f * cos(t * 0.65f))
                    val cy2 = h * (0.68f + 0.16f * sin(t * 0.50f))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                highlight.copy(alpha = if (isPrism) 0.28f else 0.38f),
                                mid.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            center = Offset(cx2, cy2),
                            radius = maxOf(w, h) * 0.52f
                        ),
                        radius = maxOf(w, h) * 0.52f,
                        center = Offset(cx2, cy2)
                    )

                    drawRect(brush = vignetteBrush)
                }
            }
    )
}

package com.example.myplayer.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Returns sharp square [RectangleShape] (0.dp) when Neo-Brutalist Crimson UI is active,
 * or the original smooth [RoundedCornerShape] when Original UI is active.
 */
fun themeShape(originalRadius: Dp): Shape =
    if (ThemeState.isCrimsonTheme) RectangleShape else RoundedCornerShape(originalRadius)

/**
 * Returns sharp square [RectangleShape] when Crimson UI is active, or [CircleShape] in Original UI.
 */
fun themeCircleOrSquare(): Shape =
    if (ThemeState.isCrimsonTheme) RectangleShape else CircleShape

/**
 * Draws a crisp, zero-blur solid Neo-Brutalist offset shadow on the bottom-right side of an element.
 * No-op when Original UI is active.
 */
fun Modifier.brutalistShadow(
    offsetX: Dp = 4.dp,
    offsetY: Dp = 4.dp,
    shadowColor: Color = CrimsonDayInk,
    enabled: Boolean = ThemeState.isCrimsonTheme
): Modifier = if (!enabled) this else this.drawBehind {
    drawRect(
        color = shadowColor,
        topLeft = Offset(offsetX.toPx(), offsetY.toPx()),
        size = size
    )
}

/**
 * Wraps a scrollable section in a full-bleed multi-color Neo-Brutalist poster band
 * (Red, Green, Blue, Yellow, Magenta, Teal, Cream) with crisp black horizontal comic divider rules.
 * Completely transparent / no-op when Original UI is active.
 */
fun Modifier.crimsonPosterBand(
    blockIndex: Int,
    topBorder: Boolean = true,
    bottomBorder: Boolean = true
): Modifier {
    if (!ThemeState.isCrimsonTheme) return this
    val bandBg = crimsonPosterBlock(blockIndex).bg
    return this
        .background(bandBg)
        .drawBehind {
            val strokePx = 2.5.dp.toPx()
            if (topBorder) {
                drawLine(
                    color = CrimsonDayInk,
                    start = Offset(0f, strokePx / 2f),
                    end = Offset(size.width, strokePx / 2f),
                    strokeWidth = strokePx
                )
            }
            if (bottomBorder) {
                drawLine(
                    color = CrimsonDayInk,
                    start = Offset(0f, size.height - strokePx / 2f),
                    end = Offset(size.width, size.height - strokePx / 2f),
                    strokeWidth = strokePx
                )
            }
        }
}

/**
 * Full Neo-Brutalist card/button styling: hard black bottom-right shadow + sharp 0.dp square fill + thick solid black border.
 */
fun Modifier.brutalistCard(
    backgroundColor: Color = CrimsonDaySurface,
    borderColor: Color = CrimsonDayInk,
    borderWidth: Dp = 2.dp,
    shadowOffsetX: Dp = 4.dp,
    shadowOffsetY: Dp = 4.dp,
    enabled: Boolean = ThemeState.isCrimsonTheme
): Modifier = if (!enabled) this else this
    .brutalistShadow(offsetX = shadowOffsetX, offsetY = shadowOffsetY, shadowColor = borderColor, enabled = true)
    .background(backgroundColor, RectangleShape)
    .border(BorderStroke(borderWidth, borderColor), RectangleShape)

/**
 * 1. CLAY SURFACE (Convex) — Hardware-accelerated (Zero BlurMaskFilter / clipPath overhead)
 * Adapts to sharp 0.dp Neo-Brutalist square card with solid black border & hard black bottom-right shadow in Crimson UI.
 */
fun Modifier.claySurface(
    borderRadius: Dp = 16.dp,
    backgroundColor: Color = Surface,
    outerShadowColor: Color = ClayShadowOuter,
    innerLightColor: Color = ClayShadowInnerLight,
    innerDarkColor: Color = ClayShadowInnerDark,
    outerBlur: Dp = 40.dp,
    outerOffsetY: Dp = 20.dp,
    innerLightOffset: Dp = 4.dp,
    innerDarkOffset: Dp = -6.dp,
    innerLightBlur: Dp = 8.dp,
    innerDarkBlur: Dp = 12.dp,
    interactionSource: InteractionSource? = null
): Modifier {
    if (ThemeState.isCrimsonTheme) {
        return this
            .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp, shadowColor = CrimsonDayInk, enabled = true)
            .background(backgroundColor, RectangleShape)
            .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
    }
    if (ThemeState.isLiquidGlassTheme) {
        return this.liquidGlassSurface(
            borderRadius = borderRadius.coerceAtLeast(14.dp),
            tintColor = Color(0x520C1410)
        )
    }
    return this
        .background(backgroundColor, RoundedCornerShape(borderRadius))
        .drawWithCache {
            val radiusPx = borderRadius.toPx()
            val cornerRadius = CornerRadius(radiusPx, radiusPx)
            val strokeWidth = 1.dp.toPx()
            val halfStroke = strokeWidth / 2f
            val topLeft = Offset(halfStroke, halfStroke)
            val strokeSize = Size(
                (size.width - strokeWidth).coerceAtLeast(0f),
                (size.height - strokeWidth).coerceAtLeast(0f)
            )
            val borderBrush = Brush.verticalGradient(
                colors = listOf(
                    innerLightColor.copy(alpha = (innerLightColor.alpha * 0.45f).coerceIn(0.06f, 0.28f)),
                    innerDarkColor.copy(alpha = (innerDarkColor.alpha * 0.65f).coerceIn(0.12f, 0.45f))
                )
            )

            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    brush = borderBrush,
                    topLeft = topLeft,
                    size = strokeSize,
                    cornerRadius = cornerRadius,
                    style = Stroke(width = strokeWidth)
                )
            }
        }
        .clip(RoundedCornerShape(borderRadius))
}

/**
 * 2. CLAY CONCAVE (Sunken) — Hardware-accelerated (Zero BlurMaskFilter / clipPath overhead)
 * Adapts to sharp 0.dp Neo-Brutalist recessed box in Crimson UI.
 */
fun Modifier.clayConcave(
    borderRadius: Dp = 16.dp,
    backgroundColor: Color = SurfaceContainer,
    innerDarkColor: Color = Color(0, 0, 0, 25),
    innerLightColor: Color = Color(255, 255, 255, 204),
    innerDarkOffset: Dp = 4.dp,
    innerLightOffset: Dp = -4.dp,
    innerDarkBlur: Dp = 8.dp,
    innerLightBlur: Dp = 8.dp
): Modifier {
    if (ThemeState.isCrimsonTheme) {
        return this
            .background(backgroundColor, RectangleShape)
            .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
    }
    if (ThemeState.isLiquidGlassTheme) {
        return this.liquidGlassSurface(
            borderRadius = borderRadius.coerceAtLeast(12.dp),
            tintColor = Color(0x6609100C),
            refractionStrength = 0.7f,
            dispersionStrength = 0.7f,
            elevation = 6.dp
        )
    }
    return this
        .background(backgroundColor, RoundedCornerShape(borderRadius))
        .drawWithCache {
            val radiusPx = borderRadius.toPx()
            val cornerRadius = CornerRadius(radiusPx, radiusPx)
            val strokeWidth = 1.dp.toPx()
            val halfStroke = strokeWidth / 2f
            val topLeft = Offset(halfStroke, halfStroke)
            val strokeSize = Size(
                (size.width - strokeWidth).coerceAtLeast(0f),
                (size.height - strokeWidth).coerceAtLeast(0f)
            )
            val sunkenBrush = Brush.verticalGradient(
                colors = listOf(
                    innerDarkColor.copy(alpha = 0.35f),
                    innerLightColor.copy(alpha = 0.08f)
                )
            )

            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    brush = sunkenBrush,
                    topLeft = topLeft,
                    size = strokeSize,
                    cornerRadius = cornerRadius,
                    style = Stroke(width = strokeWidth)
                )
            }
        }
        .clip(RoundedCornerShape(borderRadius))
}

/**
 * 5. SLIDE + POP-UP ENTRANCE ANIMATION (Snappier comic/cartoon spring bounce in Crimson UI)
 */
fun Modifier.slidePopIn(
    index: Int = 0
): Modifier = composed {
    val isCrimson = ThemeState.isCrimsonTheme
    var isVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val staggerDelay = (index % 6) * if (isCrimson) 28L else 35L
        if (staggerDelay > 0L) delay(staggerDelay)
        isVisible = true
    }

    val scale by animateFloatAsState(
        targetValue = if (isVisible) 1f else if (isCrimson) 0.82f else 0.86f,
        animationSpec = spring(
            dampingRatio = if (isCrimson) Spring.DampingRatioLowBouncy else Spring.DampingRatioMediumBouncy,
            stiffness = if (isCrimson) Spring.StiffnessMediumLow else Spring.StiffnessLow
        ),
        label = "popScale"
    )
    val translationY by animateFloatAsState(
        targetValue = if (isVisible) 0f else if (isCrimson) 48f else 60f,
        animationSpec = spring(
            dampingRatio = if (isCrimson) Spring.DampingRatioMediumBouncy else Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "popSlideY"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(if (isCrimson) 170 else 220),
        label = "popAlpha"
    )

    this.graphicsLayer {
        this.scaleX = scale
        this.scaleY = scale
        this.translationY = translationY
        this.alpha = alpha
    }
}

/**
 * 6. HORIZONTAL CAROUSEL SLIDE POP-UP (LazyRow slide karte waqt center card pop-up hota hai)
 */
fun Modifier.carouselSlidePop(
    listState: LazyListState,
    index: Int
): Modifier = this.graphicsLayer {
    val layoutInfo = listState.layoutInfo
    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (itemInfo != null && layoutInfo.viewportEndOffset > 0) {
        val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
        val itemCenter = itemInfo.offset + (itemInfo.size / 2f)
        val normalized = ((itemCenter - viewportCenter) / viewportCenter.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val absNorm = abs(normalized)

        // Center card pops up (1.0f), side cards shrink (0.88f) and tilt in 3D
        val scale = 1f - (absNorm * 0.12f)
        scaleX = scale
        scaleY = scale
        translationY = absNorm * 18f
        rotationY = -normalized * 14f
        cameraDistance = 14f * density
        alpha = 1f - (absNorm * 0.2f)
    }
}

/**
 * 7. BOUNCE CLICK — In Original UI, smooth scale-down feedback.
 * In Crimson UI, tactile animated cartoon Neo-Brutalist press-down (shifts down-right into the hard black shadow + comic spring pop!).
 */
fun Modifier.bounceClick(
    scaleDown: Float = 0.94f,
    onClick: () -> Unit = {}
): Modifier = composed {
    val isCrimson = ThemeState.isCrimsonTheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) {
            if (isCrimson) 0.96f else scaleDown
        } else 1f,
        animationSpec = spring(
            dampingRatio = if (isCrimson) Spring.DampingRatioMediumBouncy else Spring.DampingRatioNoBouncy,
            stiffness = if (isCrimson) Spring.StiffnessHigh else Spring.StiffnessMedium
        ),
        label = "bounceScale"
    )
    val pressShift by animateDpAsState(
        targetValue = if (isCrimson && isPressed) 3.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "brutalistPressShift"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            if (isCrimson) {
                translationX = pressShift.toPx()
                translationY = pressShift.toPx()
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * 9. BOUNCY POP CLICK (Aliases to optimized bounceClick for backward compatibility)
 */
fun Modifier.bouncyPopClick(
    scaleDown: Float = 0.93f,
    onClick: () -> Unit
): Modifier = bounceClick(scaleDown = scaleDown, onClick = onClick)

// ── Preserved Desktop Modifiers ──
fun Modifier.bouncy3DClick(
    scaleDown: Float = 0.95f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bouncy3DScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}


fun Modifier.carousel3DItem(
    listState: LazyListState,
    index: Int
): Modifier = this.graphicsLayer {
    val layoutInfo = listState.layoutInfo
    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (itemInfo != null && layoutInfo.viewportEndOffset > 0) {
        val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
        val itemCenter = itemInfo.offset + (itemInfo.size / 2f)
        val normalizedOffset = ((itemCenter - viewportCenter) / viewportCenter.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val absOffset = kotlin.math.abs(normalizedOffset)

        val scale = 1f - (absOffset * 0.10f)
        scaleX = scale
        scaleY = scale
        rotationY = -normalizedOffset * 16f
        cameraDistance = 12f * density
        alpha = 1f - (absOffset * 0.22f)
    }
}


fun Modifier.shimmerEffect(): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerAlpha"
    )
    // Use graphicsLayer alpha instead of reallocating Modifier.background every frame!
    this
        .graphicsLayer { this.alpha = alpha }
        .background(Color.Gray.copy(alpha = 0.35f))
}

// ── Liquid Glass Optical Modifiers (Pure Compose Multiplatform / Skiko) ──────

/**
 * Optical Liquid Glass surface modifier for Compose Desktop (Skiko):
 * Renders a crisp translucent glass body tinted by the active [LiquidGlassBackdrop],
 * position-reactive diagonal studio reflection sheen, wet top meniscus highlight,
 * inner caustic glow, and prismatic outer specular bevel rim — keeping child text sharp.
 */
fun Modifier.liquidGlassSurface(
    borderRadius: Dp = 24.dp,
    shape: Shape = RoundedCornerShape(borderRadius),
    tintColor: Color = Color(0x520B150E),
    refractionStrength: Float = 1.0f,
    dispersionStrength: Float = 1.0f,
    elevation: Dp = 14.dp
): Modifier = composed {
    val density = LocalDensity.current
    val isCircle = shape == CircleShape
    val radiusPx = with(density) { borderRadius.toPx() }
    var topLeftInRoot by remember { mutableStateOf(Offset.Zero) }
    val backdrop = ThemeState.liquidGlassBackdrop
    val swatch = backdrop.swatchColors

    this
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.45f),
            spotColor = Color.Black.copy(alpha = 0.68f)
        )
        .onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            if (pos != topLeftInRoot) {
                topLeftInRoot = pos
            }
        }
        .clip(shape)
        .drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val maxCorner = minOf(w, h) * 0.5f
            val clampedRad = if (isCircle) maxCorner else radiusPx.coerceAtMost(maxCorner)
            val corner = CornerRadius(clampedRad, clampedRad)
            val strokePx = 1.25.dp.toPx()
            val halfStroke = strokePx / 2f

            val baseFill = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = (0.16f * refractionStrength).coerceIn(0.08f, 0.26f)),
                    tintColor.copy(alpha = (tintColor.alpha + 0.22f).coerceIn(0.28f, 0.84f)),
                    swatch[0].copy(alpha = 0.62f)
                )
            )
            val backdropRefractTint = Brush.linearGradient(
                colors = listOf(
                    swatch[1].copy(alpha = (0.22f * refractionStrength).coerceIn(0.08f, 0.32f)),
                    Color.Transparent,
                    swatch[2].copy(alpha = (0.16f * refractionStrength).coerceIn(0.06f, 0.26f))
                ),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
            val diagonalReflection = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.07f)
                ),
                start = Offset(0f, 0f),
                end = Offset(w * 0.85f, h * 0.75f)
            )
            val causticGlow = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.14f * refractionStrength.coerceIn(0.5f, 1.3f)),
                    Color.Transparent
                ),
                center = Offset(w * 0.30f, h * 0.22f),
                radius = maxOf(w, h) * 0.72f
            )
            val dispAlpha = dispersionStrength.coerceIn(0.5f, 1.3f)
            val rimBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.78f),
                    swatch[2].copy(alpha = 0.42f * dispAlpha),
                    Color.White.copy(alpha = 0.16f),
                    backdrop.primaryAccent.copy(alpha = 0.42f * dispAlpha),
                    Color.White.copy(alpha = 0.48f)
                ),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )

            onDrawWithContent {
                drawRoundRect(brush = baseFill, cornerRadius = corner)
                drawRoundRect(brush = backdropRefractTint, cornerRadius = corner)
                val drift = sin(topLeftInRoot.y * 0.003f + LiquidGlassClock.phase * 0.2f) * 0.04f
                if (drift > 0f) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = drift),
                        cornerRadius = corner
                    )
                }
                drawRoundRect(brush = diagonalReflection, cornerRadius = corner)
                drawRoundRect(brush = causticGlow, cornerRadius = corner)

                drawContent()

                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(
                        (w - strokePx).coerceAtLeast(0f),
                        (h - strokePx).coerceAtLeast(0f)
                    ),
                    cornerRadius = corner,
                    style = Stroke(width = strokePx)
                )
            }
        }
}

/**
 * Applies [liquidGlassSurface] ONLY when [AppUiTheme.LIQUID_GLASS] is active.
 */
fun Modifier.liquidGlassIfActive(
    borderRadius: Dp = 22.dp,
    shape: Shape = RoundedCornerShape(borderRadius),
    tintColor: Color = Color(0x520B150E),
    refractionStrength: Float = 1.0f,
    dispersionStrength: Float = 1.0f,
    elevation: Dp = 12.dp
): Modifier = if (ThemeState.isLiquidGlassTheme) {
    this.liquidGlassSurface(
        borderRadius = borderRadius,
        shape = shape,
        tintColor = tintColor,
        refractionStrength = refractionStrength,
        dispersionStrength = dispersionStrength,
        elevation = elevation
    )
} else {
    this
}

/**
 * Luminous Liquid Glass pill/button modifier with optional accent tint infusion when active.
 */
fun Modifier.liquidGlassPill(
    shape: Shape = CircleShape,
    borderRadius: Dp = 50.dp,
    accentColor: Color? = null,
    active: Boolean = false,
    elevation: Dp = 10.dp
): Modifier {
    if (!ThemeState.isLiquidGlassTheme) return this
    val baseTint = if (active && accentColor != null) {
        Color(
            red = (accentColor.red * 0.55f + 0.04f).coerceIn(0f, 1f),
            green = (accentColor.green * 0.55f + 0.06f).coerceIn(0f, 1f),
            blue = (accentColor.blue * 0.55f + 0.05f).coerceIn(0f, 1f),
            alpha = 0.62f
        )
    } else if (active) {
        Color(0x781B2C22)
    } else {
        Color(0x540B150E)
    }
    return this.liquidGlassSurface(
        borderRadius = borderRadius,
        shape = shape,
        tintColor = baseTint,
        refractionStrength = if (active) 1.15f else 1.0f,
        dispersionStrength = if (active) 1.2f else 1.0f,
        elevation = elevation
    )
}

/**
 * Dialog container fill that adapts to dark optical glass when [AppUiTheme.LIQUID_GLASS] is active.
 */
fun liquidGlassDialogColor(fallback: Color): Color =
    if (ThemeState.isLiquidGlassTheme) Color(0xDC0A140E) else fallback

/**
 * Optical Liquid Glass container modifier tailored for modal dialogs and sheets.
 */
fun Modifier.liquidGlassDialogSurface(
    borderRadius: Dp = 26.dp,
    shape: Shape = RoundedCornerShape(borderRadius),
    tintColor: Color = Color(0x8A0A130E),
    elevation: Dp = 20.dp
): Modifier = if (ThemeState.isLiquidGlassTheme) {
    this.liquidGlassSurface(
        borderRadius = borderRadius,
        shape = shape,
        tintColor = tintColor,
        refractionStrength = 1.15f,
        dispersionStrength = 1.15f,
        elevation = elevation
    )
} else {
    this
}

// ── BitChord-PC Apple Music-Inspired Frosted Glass Modifiers ─────────────────

/**
 * Translucent frosted-glass surface with crisp 0.5.dp inset hairline stroke
 * (white 25% in dark mode / black 10% in light mode) matching BitChord-PC's `glass-material`.
 */
fun Modifier.bitChordGlassSurface(
    shape: Shape = RoundedCornerShape(14.dp),
    darkMode: Boolean = ThemeState.isDarkMode,
    backgroundColor: Color = if (darkMode) BitChordGlassDark else BitChordGlassLight,
    strokeColor: Color = if (darkMode) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
    strokeWidth: Dp = 0.5.dp
): Modifier = this
    .clip(shape)
    .background(backgroundColor, shape)
    .border(BorderStroke(strokeWidth, strokeColor), shape)

/**
 * Crisp 0.5.dp inset hairline border for album/playlist artwork (BitChord-PC "Inner stroke").
 */
fun Modifier.bitChordArtworkStroke(
    borderRadius: Dp = 7.dp,
    darkMode: Boolean = ThemeState.isDarkMode
): Modifier = this.drawWithCache {
    val strokePx = 0.5.dp.toPx()
    val half = strokePx / 2f
    val r = borderRadius.toPx()
    val strokeColor = if (darkMode) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.10f)
    onDrawWithContent {
        drawContent()
        drawRoundRect(
            color = strokeColor,
            topLeft = Offset(half, half),
            size = Size(
                (size.width - strokePx).coerceAtLeast(0f),
                (size.height - strokePx).coerceAtLeast(0f)
            ),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = strokePx)
        )
    }
}

/**
 * Floating glass pill modifier matching BitChord-PC's `glass-pill` (`#D6262628` dark / `#CCF5F5F7` light).
 */
fun Modifier.bitChordGlassPill(
    darkMode: Boolean = ThemeState.isDarkMode,
    elevation: Dp = 18.dp,
    shape: Shape = RoundedCornerShape(1000.dp)
): Modifier {
    val bg = if (darkMode) Color(0xD6262628) else Color(0xCCF5F5F7)
    val stroke = if (darkMode) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f)
    val shadowColor = if (darkMode) Color.Black.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.14f)
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = shadowColor,
            spotColor = shadowColor
        )
        .clip(shape)
        .background(bg, shape)
        .border(BorderStroke(0.5.dp, stroke), shape)
}


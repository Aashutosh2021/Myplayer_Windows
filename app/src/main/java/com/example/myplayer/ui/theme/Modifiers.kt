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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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


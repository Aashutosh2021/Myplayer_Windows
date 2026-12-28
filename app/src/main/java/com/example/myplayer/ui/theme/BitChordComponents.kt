package com.example.myplayer.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.PI
import kotlin.math.sin

// ── Vector Paths (exact ports from BitChord-PC) ───────────────────────────────

private const val LOGO_MARK_VIEW_W = 730f
private const val LOGO_MARK_VIEW_H = 484f
private const val LOGO_MARK_PATH =
    "M6.73729 316.937C20.201 294.159 49.6986 286.649 72.4033 300.174H72.4277C237.603 398.282 510.121 407.302 667.823 359.439C693.147 351.759 719.927 366.055 727.602 391.378C735.276 416.715 720.992 443.477 695.649 451.176C514.618 506.132 213.674 495.514 23.5058 382.622C0.678772 369.103 -6.78757 339.685 6.73729 316.937Z" +
        "M77.8135 154.865C89.38 136.046 113.982 130.11 132.77 141.676C270.528 226.369 480.519 250.891 643.46 201.43C664.592 195.047 686.911 206.957 693.324 228.052C699.689 249.184 687.774 271.46 666.679 277.886C480.555 334.36 249.169 307.004 90.9707 209.79C72.1827 198.224 66.247 173.628 77.8135 154.865Z" +
        "M140.542 15.3012C149.722 0.246392 169.428 -4.52761 184.482 4.71335C304.811 78.2128 456.29 94.8593 634.684 54.101C651.874 50.1843 669.01 60.9551 672.927 78.1518C676.862 95.3486 666.134 112.484 648.9 116.401C453.677 161.021 286.219 141.799 151.129 59.2417C136.074 50.0006 131.301 30.3561 140.542 15.3012Z"

private const val EXPLICIT_BADGE_PATH =
    "M2.5 0h7A2.5 2.5 0 0 1 12 2.5v7A2.5 2.5 0 0 1 9.5 12h-7A2.5 2.5 0 0 1 0 9.5v-7A2.5 2.5 0 0 1 2.5 0ZM3.9 3v6h4.2V7.75H5.35v-1.15H7.8V5.4H5.35V4.25H8.1V3Z"

private const val LOSSLESS_WAVE_PATH =
    "M34.91,0.02 L35.64,0.00 L36.64,0.08 L37.74,0.28 L39.04,0.69 L40.34,1.30 L41.75,2.18 L42.90,3.12 L44.25,4.46 L45.37,5.82 L47.37,8.92 L48.16,10.32 L49.47,13.02 L50.67,15.82 L51.97,19.22 L53.27,22.93 L56.51,32.83 L58.03,37.23 L59.63,41.33 L60.93,44.03 L62.02,45.83 L62.63,46.63 L63.05,47.10 L63.55,47.57 L64.05,47.95 L64.65,48.27 L65.25,48.47 L65.85,48.53 L66.45,48.48 L67.35,48.18 L68.35,47.56 L69.15,46.86 L69.86,46.10 L69.96,46.15 L71.22,48.13 L72.32,49.63 L72.29,49.73 L71.36,50.68 L70.26,51.57 L69.45,52.07 L68.25,52.66 L67.35,52.96 L66.45,53.18 L65.05,53.34 L64.15,53.35 L63.05,53.26 L61.75,52.98 L60.85,52.67 L59.75,52.16 L58.75,51.56 L57.55,50.65 L56.66,49.83 L55.71,48.83 L54.81,47.73 L54.01,46.63 L52.62,44.43 L51.54,42.43 L50.42,40.13 L49.22,37.33 L48.02,34.23 L46.92,31.13 L43.07,19.32 L41.58,15.02 L40.08,11.32 L39.37,9.82 L38.47,8.22 L37.46,6.82 L36.54,5.89 L35.64,5.29 L34.74,4.98 L34.24,4.94 L33.64,4.98 L33.14,5.09 L32.64,5.28 L31.64,5.88 L31.04,6.37 L30.14,7.28 L30.04,7.25 L28.98,5.52 L27.71,3.82 L27.67,3.72 L27.83,3.52 L28.44,2.89 L29.14,2.29 L29.94,1.70 L30.94,1.11 L31.84,0.69 L32.74,0.38 L34.04,0.10 Z M54.04,0.02 L54.85,0.00 L55.85,0.08 L57.05,0.31 L58.45,0.78 L59.15,1.10 L60.05,1.60 L61.55,2.69 L62.76,3.82 L64.17,5.42 L65.48,7.22 L66.59,9.02 L67.89,11.42 L68.88,13.52 L70.19,16.62 L71.18,19.22 L72.48,22.93 L75.56,32.47 L75.69,32.23 L76.27,29.53 L76.77,26.73 L77.32,23.13 L77.64,22.03 L77.93,21.62 L78.26,21.41 L78.66,21.31 L79.16,21.29 L79.66,21.38 L79.96,21.50 L80.39,21.82 L80.68,22.23 L80.84,22.83 L80.80,23.53 L80.09,27.93 L78.89,33.93 L78.18,36.93 L77.71,38.63 L78.33,40.23 L79.12,42.03 L79.93,43.63 L80.63,44.83 L81.44,46.03 L82.26,46.99 L82.96,47.65 L83.86,48.25 L84.76,48.56 L85.46,48.60 L86.26,48.47 L86.96,48.15 L87.66,47.67 L88.46,46.89 L89.09,46.13 L89.89,44.93 L90.87,43.13 L91.90,40.83 L92.90,38.13 L93.79,35.33 L94.59,32.43 L95.40,29.03 L96.01,26.03 L96.52,22.73 L96.63,22.33 L96.86,21.92 L97.17,21.62 L97.56,21.40 L98.07,21.29 L98.47,21.30 L99.07,21.47 L99.45,21.72 L99.79,22.13 L99.99,22.63 L100.00,23.33 L99.11,28.73 L98.50,32.03 L97.80,35.23 L97.29,37.23 L96.69,39.33 L96.00,41.43 L95.39,43.03 L94.59,44.83 L93.98,46.03 L93.10,47.53 L92.18,48.83 L91.42,49.73 L90.26,50.87 L89.36,51.57 L88.26,52.24 L87.36,52.66 L86.46,52.97 L85.16,53.25 L84.06,53.35 L83.16,53.35 L82.06,53.25 L80.66,52.95 L79.76,52.66 L78.86,52.26 L77.96,51.76 L76.96,51.06 L75.89,50.13 L75.01,49.23 L74.33,48.43 L73.44,47.23 L72.23,45.33 L71.03,43.13 L69.72,40.43 L68.52,37.63 L67.43,34.83 L66.22,31.43 L62.49,20.02 L60.98,15.62 L59.98,13.02 L59.29,11.42 L58.47,9.72 L57.67,8.32 L56.67,6.92 L55.65,5.88 L54.75,5.29 L54.25,5.09 L53.75,4.98 L52.85,4.98 L52.35,5.09 L51.65,5.37 L50.65,6.00 L49.35,7.26 L49.25,7.27 L48.08,5.42 L46.84,3.72 L47.65,2.87 L48.45,2.18 L49.25,1.61 L50.15,1.09 L51.25,0.60 L52.25,0.29 L53.25,0.09 Z M15.00,0.12 L16.64,0.03 L17.54,0.09 L18.24,0.20 L19.04,0.38 L19.94,0.68 L21.44,1.40 L22.64,2.19 L24.14,3.48 L25.47,4.92 L26.76,6.62 L27.98,8.52 L29.19,10.72 L30.26,12.92 L31.67,16.22 L32.67,18.82 L33.78,21.92 L37.41,33.13 L39.01,37.83 L40.21,40.93 L40.92,42.53 L41.63,43.93 L42.72,45.73 L43.70,46.93 L44.25,47.45 L44.95,47.96 L45.35,48.16 L45.95,48.37 L46.45,48.46 L47.05,48.46 L47.65,48.35 L48.15,48.16 L48.85,47.78 L49.45,47.33 L50.75,46.10 L51.91,47.93 L53.17,49.63 L52.45,50.44 L51.25,51.45 L50.65,51.86 L49.55,52.46 L48.55,52.85 L47.75,53.08 L46.75,53.26 L45.55,53.36 L44.75,53.34 L43.45,53.18 L42.55,52.97 L41.65,52.66 L40.74,52.26 L39.84,51.75 L39.14,51.27 L38.24,50.56 L37.36,49.73 L36.42,48.73 L35.01,46.93 L33.41,44.43 L32.12,42.03 L30.82,39.23 L29.71,36.53 L28.41,33.03 L26.92,28.63 L24.44,20.90 L24.34,21.07 L24.20,21.62 L23.62,24.43 L23.01,27.93 L22.67,30.53 L22.45,31.23 L22.15,31.63 L21.84,31.87 L21.34,32.06 L21.04,32.09 L20.54,32.06 L20.04,31.88 L19.74,31.68 L19.41,31.33 L19.20,30.83 L19.15,30.33 L19.80,26.03 L20.41,22.73 L21.10,19.42 L22.29,14.72 L20.87,11.22 L20.15,9.72 L19.37,8.32 L18.46,7.02 L17.84,6.32 L17.14,5.70 L16.24,5.19 L15.54,4.98 L14.44,4.98 L13.64,5.18 L12.93,5.50 L11.93,6.20 L11.29,6.82 L10.52,7.72 L9.70,8.92 L8.70,10.72 L7.72,12.92 L6.90,15.12 L6.02,17.92 L5.30,20.62 L4.60,23.73 L3.99,27.03 L3.48,30.63 L3.37,31.03 L3.16,31.43 L2.83,31.76 L2.53,31.94 L2.13,32.07 L1.53,32.08 L1.03,31.96 L0.63,31.73 L0.32,31.43 L0.09,31.03 L0.00,30.73 L0.00,30.03 L0.89,24.33 L1.70,20.12 L2.41,17.12 L3.32,13.92 L4.11,11.62 L5.19,9.02 L6.10,7.22 L7.22,5.42 L8.20,4.12 L9.56,2.72 L10.83,1.71 L12.03,1.01 L13.34,0.48 L14.04,0.29 Z"

private const val DOLBY_D_PATH =
    "M12.882,9.987 L25.264,9.987 C38.156,9.987 48.932,22.857 48.932,38.151 C48.935,53.883 38.156,66.612 25.264,66.612 L12.882,66.612 L12.882,9.987 z" +
        "M83.688,9.987 L96.17,9.987 L96.17,66.612 L83.688,66.612 C70.79,66.612 60.017,53.883 60.017,38.151 C60.017,22.857 70.79,9.987 83.688,9.987 z"

private const val BITPERFECT_PATH = "M1.5 6H4.2L6.3 1.7L9.5 10.3L12.7 1.7L14.8 6H18.5"

private val PLAYING_BAR_MINIMUMS = floatArrayOf(0.38f, 0.78f, 0.52f)

private fun parseSvgPath(data: String, fillType: PathFillType = PathFillType.NonZero): Path =
    PathParser().parsePathString(data).toPath().apply {
        this.fillType = fillType
    }

private fun playingBarHeight(index: Int, minimum: Float, ms: Long): Float {
    val duration = 520L + index * 130L
    val peak = 260L + index * 50L
    var t = ms % (2L * duration)
    if (t < 0L) t += 2L * duration
    if (t > duration) t = 2L * duration - t
    return if (t <= peak) {
        minimum + ((1f - minimum) * t) / peak.toFloat()
    } else {
        1f - ((1f - minimum) * (t - peak)) / (duration - peak).toFloat()
    }
}

// ── Theme-Aware Semantic Helpers ──────────────────────────────────────────────

private fun bcPrimaryInk(dark: Boolean): Color =
    if (dark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.88f)

private fun bcSecondaryInk(dark: Boolean): Color =
    if (dark) Color.White.copy(alpha = 0.64f) else Color.Black.copy(alpha = 0.56f)

private fun bcTertiary(dark: Boolean): Color =
    if (dark) BitChordTertiaryDark else BitChordTertiaryLight

private fun bcQuaternary(dark: Boolean): Color =
    if (dark) BitChordQuaternaryDark else BitChordQuaternaryLight

private fun bcQuinary(dark: Boolean): Color =
    if (dark) BitChordQuinaryDark else BitChordQuinaryLight

private fun bcDivider(dark: Boolean): Color =
    if (dark) BitChordDividerDark else BitChordDividerLight

private fun bcKeyColor(dark: Boolean): Color =
    if (dark) BitChordKeyColorDark else BitChordKeyColorLight

private fun bcKeyBg(dark: Boolean): Color =
    if (dark) BitChordKeyBgDark else BitChordKeyBgLight

private fun bcGreen(dark: Boolean): Color =
    if (dark) BitChordGreenDark else BitChordGreenLight

private fun bcSegBg(dark: Boolean): Color =
    if (dark) BitChordSegBgDark else BitChordSegBgLight

private fun bcSegSel(dark: Boolean): Color =
    if (dark) BitChordSegSelDark else BitChordSegSelLight

// ── 1. Logo Mark ──────────────────────────────────────────────────────────────

/** Exact 3-wave BitChord-PC vector mark (`viewBox 730×484`). */
@Composable
fun BitChordLogoMark(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    width: Dp = 22.dp
) {
    val resolvedColor = if (color != Color.Unspecified) color else bcPrimaryInk(ThemeState.effectiveDarkMode)
    val height = width * (LOGO_MARK_VIEW_H / LOGO_MARK_VIEW_W)
    val path = remember { parseSvgPath(LOGO_MARK_PATH) }

    Canvas(modifier = modifier.size(width = width, height = height)) {
        scale(
            scaleX = size.width / LOGO_MARK_VIEW_W,
            scaleY = size.height / LOGO_MARK_VIEW_H,
            pivot = Offset.Zero
        ) {
            drawPath(path = path, color = resolvedColor)
        }
    }
}

// ── 2. Liquid Switch ──────────────────────────────────────────────────────────

/**
 * Pill toggle switch (`62×28.dp` track, `38×24.dp` resting thumb) that expands
 * vertically into a `50×32.dp` translucent liquid-glass lens while pressed or hovered.
 */
@Composable
fun BitChordLiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    var dragRatio by remember { mutableStateOf<Float?>(null) }
    var dragAccumulatedPx by remember { mutableFloatStateOf(0f) }

    val trackW = 62.dp
    val trackH = 28.dp
    val restW = 38.dp
    val restH = 24.dp
    val glassW = 50.dp
    val glassH = 32.dp
    val restPad = 2.dp
    val travelDp = trackW - restW - restPad * 2 // 20.dp
    val travelPx = with(LocalDensity.current) { travelDp.toPx() }

    val visualRatio = dragRatio ?: if (checked) 1f else 0f
    val visualOn = visualRatio >= 0.5f
    val glassActive = enabled && (pressed || hovered || dragRatio != null)

    val springSpecDp = spring<Dp>(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f)
    val thumbW by animateDpAsState(if (glassActive) glassW else restW, springSpecDp, label = "bcSwitchW")
    val thumbH by animateDpAsState(if (glassActive) glassH else restH, springSpecDp, label = "bcSwitchH")
    val animatedRatio by animateFloatAsState(
        targetValue = visualRatio,
        animationSpec = if (dragRatio != null) tween(0) else spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.76f),
        label = "bcSwitchRatio"
    )
    val trackColor by animateColorAsState(
        targetValue = if (visualOn) bcGreen(dark) else bcQuaternary(dark),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "bcSwitchTrack"
    )

    val restLeftDp = restPad + travelDp * animatedRatio
    val thumbLeftDp = restLeftDp - (thumbW - restW) / 2f
    val thumbTopDp = (trackH - thumbH) / 2f

    Box(
        modifier = modifier
            .size(width = trackW, height = trackH)
            .alpha(if (enabled) 1f else 0.45f)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .semantics { role = Role.Switch }
            .pointerInput(enabled, checked, travelPx) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragAccumulatedPx = 0f
                        dragRatio = if (checked) 1f else 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulatedPx += dragAmount
                        val start = if (checked) 1f else 0f
                        dragRatio = (start + dragAccumulatedPx / travelPx).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val finalOn = (dragRatio ?: if (checked) 1f else 0f) >= 0.5f
                        dragRatio = null
                        if (finalOn != checked) onCheckedChange(finalOn)
                    },
                    onDragCancel = { dragRatio = null }
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
    ) {
        // Track
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(trackColor)
                .border(
                    width = 0.5.dp,
                    color = if (visualOn) Color.Black.copy(alpha = 0.14f) else bcDivider(dark),
                    shape = CircleShape
                )
        )

        // Resting pill or expanded liquid-glass lens thumb
        val thumbFill = if (glassActive) {
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.10f),
                    Color.White.copy(alpha = 0.22f)
                )
            )
        } else {
            Brush.verticalGradient(listOf(Color.White, Color(0xFFF7F7F9)))
        }
        val thumbBorderColor = when {
            glassActive && visualOn -> bcGreen(dark).copy(alpha = 0.65f)
            glassActive -> Color.White.copy(alpha = 0.42f)
            else -> Color.Black.copy(alpha = 0.08f)
        }

        Box(
            modifier = Modifier
                .offset(x = thumbLeftDp, y = thumbTopDp)
                .size(width = thumbW, height = thumbH)
                .shadow(
                    elevation = if (glassActive) 8.dp else 3.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.24f),
                    spotColor = Color.Black.copy(alpha = 0.24f)
                )
                .clip(CircleShape)
                .background(thumbFill)
                .border(
                    width = if (glassActive) 1.dp else 0.5.dp,
                    color = thumbBorderColor,
                    shape = CircleShape
                )
        )
    }
}

// ── 3. Playing Indicator ──────────────────────────────────────────────────────

/**
 * 3-bar now-playing waveform (`24×24.dp` rounded `6.dp` plate at `rgba(0,0,0,0.52)`).
 * Bars hold resting minimums `[0.38, 0.78, 0.52]` when paused and drift organically at
 * periods `520 / 650 / 780 ms` when playing.
 */
@Composable
fun BitChordPlayingIndicator(
    isPlaying: Boolean = true,
    plated: Boolean = true,
    color: Color = Color.White,
    modifier: Modifier = Modifier
) {
    var elapsedMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastFrame = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            elapsedMs += (now - lastFrame).coerceAtLeast(0L)
            lastFrame = now
        }
    }

    Box(
        modifier = modifier
            .size(24.dp)
            .then(
                if (plated) {
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x85000000))
                } else {
                    Modifier
                }
            )
            .semantics { contentDescription = if (isPlaying) "Now playing" else "Paused" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(width = 13.dp, height = 14.dp)) {
            val barW = 3.dp.toPx()
            val gap = 2.dp.toPx()
            val corner = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            for (i in 0..2) {
                val ratio = if (isPlaying) {
                    playingBarHeight(i, PLAYING_BAR_MINIMUMS[i], elapsedMs)
                } else {
                    PLAYING_BAR_MINIMUMS[i]
                }
                val h = size.height * ratio
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x = i * (barW + gap), y = size.height - h),
                    size = Size(width = barW, height = h),
                    cornerRadius = corner
                )
            }
        }
    }
}

// ── 4. Pill Loader ────────────────────────────────────────────────────────────

/** 3 vertical rounded pill bars pulsing in a staggered `160ms` wave. */
@Composable
fun BitChordPillLoader(
    color: Color = Color.Unspecified,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val resolvedColor = if (color != Color.Unspecified) color else bcPrimaryInk(ThemeState.effectiveDarkMode)
    val transition = rememberInfiniteTransition(label = "bcPillLoader")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 960, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bcPillPhase"
    )

    Canvas(modifier = modifier.size(size)) {
        val barW = this.size.width * 0.18f
        val gap = this.size.width * 0.18f
        val totalW = barW * 3f + gap * 2f
        val startX = (this.size.width - totalW) * 0.5f
        val maxH = this.size.height * 0.78f
        val corner = CornerRadius(barW * 0.5f, barW * 0.5f)
        for (i in 0..2) {
            val offsetPhase = (phase - i * (160f / 960f) + 1f) % 1f
            val wave = 0.5f + 0.5f * sin(offsetPhase * 2f * PI).toFloat()
            val h = maxH * (0.38f + 0.62f * wave)
            drawRoundRect(
                color = resolvedColor.copy(alpha = 0.45f + 0.55f * wave),
                topLeft = Offset(startX + i * (barW + gap), (this.size.height - h) * 0.5f),
                size = Size(barW, h),
                cornerRadius = corner
            )
        }
    }
}

// ── 5. Explicit Badge ─────────────────────────────────────────────────────────

/** Boxed `"E"` badge (`rx = 2.5.dp`) with the letter cut out via even-odd fill. */
@Composable
fun BitChordExplicitBadge(
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
    color: Color = Color.Unspecified
) {
    val resolvedColor = if (color != Color.Unspecified) color else bcSecondaryInk(ThemeState.effectiveDarkMode)
    val path = remember { parseSvgPath(EXPLICIT_BADGE_PATH, PathFillType.EvenOdd) }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Explicit" }
    ) {
        scale(
            scaleX = this.size.width / 12f,
            scaleY = this.size.height / 12f,
            pivot = Offset.Zero
        ) {
            drawPath(path = path, color = resolvedColor)
        }
    }
}

// ── 6. Quality Pill ───────────────────────────────────────────────────────────

/**
 * Lossless / Hi-Res / Bit-Perfect / Dolby Atmos pill with animated shimmering
 * glyph (`LosslessWave` 3-arch mark, `BitPerfectMark` trace, or `DolbyMark` double-D).
 */
@Composable
fun BitChordQualityPill(
    label: String,
    isBitPerfect: Boolean = false,
    isLossless: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val isDolby = remember(label) {
        label.contains("dolby", ignoreCase = true) || label.contains("atmos", ignoreCase = true)
    }
    val showWave = isLossless && !isBitPerfect && !isDolby
    val confirmed = isBitPerfect || isLossless || isDolby

    val losslessPath = remember { parseSvgPath(LOSSLESS_WAVE_PATH) }
    val dolbyPath = remember { parseSvgPath(DOLBY_D_PATH) }
    val bitPerfectPath = remember { parseSvgPath(BITPERFECT_PATH) }

    val transition = rememberInfiniteTransition(label = "bcQualityShimmer")
    val shimmer by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bcQualityShift"
    )

    val baseInk = if (dark) Color.White else Color.Black
    val pillBg = if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)
    val pillBorder = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val glyphColor = baseInk.copy(alpha = if (confirmed) 0.78f else 0.56f)

    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val shimmerBrush = if (confirmed) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to baseInk.copy(alpha = 0.58f),
                (shimmer - 0.18f).coerceIn(0f, 1f) to baseInk.copy(alpha = 0.58f),
                shimmer.coerceIn(0f, 1f) to baseInk,
                (shimmer + 0.18f).coerceIn(0f, 1f) to baseInk.copy(alpha = 0.58f),
                1.0f to baseInk.copy(alpha = 0.58f)
            )
        )
    } else {
        Brush.linearGradient(listOf(glyphColor, glyphColor))
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (hovered && onClick != null) pillBg.copy(alpha = pillBg.alpha + 0.06f) else pillBg)
            .border(0.5.dp, pillBorder, RoundedCornerShape(6.dp))
            .then(
                if (onClick != null) {
                    Modifier
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        when {
            isBitPerfect -> {
                Canvas(modifier = Modifier.size(width = 16.dp, height = 10.dp)) {
                    scale(size.width / 20f, size.height / 12f, Offset.Zero) {
                        drawPath(
                            path = bitPerfectPath,
                            brush = shimmerBrush,
                            style = Stroke(width = 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
            isDolby -> {
                Canvas(modifier = Modifier.size(width = 13.dp, height = 9.dp)) {
                    scale(size.width / 83.288f, size.height / 56.625f, Offset.Zero) {
                        translate(left = -12.882f, top = -9.987f) {
                            drawPath(path = dolbyPath, brush = shimmerBrush)
                        }
                    }
                }
            }
            showWave || isLossless -> {
                Canvas(modifier = Modifier.size(width = 15.dp, height = 8.dp)) {
                    scale(size.width / 100f, size.height / 53.36f, Offset.Zero) {
                        drawPath(path = losslessPath, brush = shimmerBrush)
                    }
                }
            }
        }

        Text(
            text = label,
            style = BitChordType.caption2.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
                brush = shimmerBrush
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

// ── 7. Segmented Control ──────────────────────────────────────────────────────

/**
 * Exact macOS / BitChord-PC segmented pill control (`#7676803d` track,
 * `#636366` dark / `#FFFFFF` light spring-sliding active pill).
 */
@Composable
fun <T> BitChordSegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val dark = ThemeState.effectiveDarkMode
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val trackPad = 2.dp
    val corner = RoundedCornerShape(8.dp)
    val pillCorner = RoundedCornerShape(6.dp)

    BoxWithConstraints(
        modifier = modifier
            .height(30.dp)
            .clip(corner)
            .background(bcSegBg(dark))
            .padding(trackPad)
    ) {
        val segWidth = maxWidth / options.size.toFloat()
        val indicatorOffset by animateDpAsState(
            targetValue = segWidth * selectedIndex,
            animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.82f),
            label = "bcSegOffset"
        )

        // Sliding active thumb pill
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = if (dark) 2.dp else 3.dp,
                    shape = pillCorner,
                    ambientColor = Color.Black.copy(alpha = 0.20f),
                    spotColor = Color.Black.copy(alpha = 0.20f)
                )
                .clip(pillCorner)
                .background(bcSegSel(dark))
                .border(
                    width = 0.5.dp,
                    color = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f),
                    shape = pillCorner
                )
        )

        // Options row
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { option ->
                val isSelected = option == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        if (dark) Color.White else Color.Black.copy(alpha = 0.90f)
                    } else {
                        bcSecondaryInk(dark)
                    },
                    animationSpec = tween(150),
                    label = "bcSegInk"
                )
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillCorner)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics {
                            this.selected = isSelected
                            this.role = Role.RadioButton
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(option) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label(option),
                        style = BitChordType.calloutEmphasized,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

// ── 8. Back Button ────────────────────────────────────────────────────────────

/**
 * `36×36.dp` circular back chevron (`quinary` standard or smoky glass
 * `rgba(38,38,42,0.56)` overlay over artwork headers).
 */
@Composable
fun BitChordBackButton(
    onClick: () -> Unit,
    overlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        overlay && hovered -> Color(0xAD36363C)
        overlay -> Color(0x8F26262A) // rgba(38, 38, 42, 0.56)
        hovered -> bcQuaternary(dark)
        else -> bcQuinary(dark)
    }
    val iconColor = if (overlay) Color.White else bcPrimaryInk(dark)
    val borderStroke = if (overlay) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
    } else {
        null
    }

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = borderStroke,
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "Back",
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ── 9. Page Header ────────────────────────────────────────────────────────────

/** Exact `34.sp` Bold page header with subtle `0.5.dp` bottom hairline divider. */
@Composable
fun BitChordPageHeader(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = BitChordType.headerEmphasized,
                color = bcPrimaryInk(dark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = bcDivider(dark),
            modifier = Modifier.padding(horizontal = 28.dp)
        )
    }
}

// ── 10. Category Tile ─────────────────────────────────────────────────────────

/**
 * `16:9` `RoundedCornerShape(10.dp)` browse brick with solid `10.dp` left color stripe,
 * dark duotone scrim over the cover image, `1.015f` hover scale, and bold bottom-left title.
 */
@Composable
fun BitChordCategoryTile(
    title: String,
    stripeColor: Color,
    coverUrl: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (hovered) 1.015f else 1f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "bcCatScale"
    )
    val shape = RoundedCornerShape(10.dp)
    val bgBrush = remember(stripeColor) {
        Brush.linearGradient(
            colors = listOf(
                stripeColor,
                lerp(stripeColor, Color.Black, 0.45f)
            )
        )
    }
    val duotoneTop = remember(stripeColor) { lerp(stripeColor, Color.White, 0.25f).copy(alpha = 0.55f) }
    val duotoneBottom = remember(stripeColor) { lerp(stripeColor, Color.Black, 0.65f).copy(alpha = 0.55f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgBrush)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.85f }
                    .drawWithContent {
                        drawContent()
                        drawRect(color = duotoneTop, blendMode = BlendMode.Multiply)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, duotoneBottom, Color.Black.copy(alpha = 0.52f))
                            )
                        )
                    }
            )
            // Soft desaturation glaze to unify photo with stripe hue
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(stripeColor.copy(alpha = 0.28f))
            )
        } else {
            val highlightColor = remember(stripeColor) {
                lerp(stripeColor, Color.White, 0.28f).copy(alpha = 0.48f)
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(highlightColor, Color.Transparent),
                        center = Offset(size.width, 0f),
                        radius = size.maxDimension * 0.95f
                    )
                )
            }
        }

        // Solid 10.dp left stripe
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(10.dp)
                .background(stripeColor)
        )

        // Bottom-left bold white title
        Text(
            text = title,
            style = BitChordType.title2Emphasized.copy(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.35f),
                    offset = Offset(0f, 1f),
                    blurRadius = 8f
                )
            ),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, end = 14.dp, bottom = 12.dp)
        )
    }
}

// ── 11. Lockup Card ───────────────────────────────────────────────────────────

/**
 * Square (`7.dp`), Video (`16:9`), or Circle (`50%`) media lockup card with `0.5.dp` inset stroke,
 * hover dark scrim `#3333334d`, bottom-left `30.dp` frosted play platter turning `#FA233B` on hover,
 * top-right `28.dp` `⋯` circle, and active [BitChordPlayingIndicator].
 */
@Composable
fun BitChordLockupCard(
    title: String,
    subtitle: String,
    artUrl: String?,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    isCircle: Boolean = false,
    isWide: Boolean = false,
    onPlayClick: () -> Unit,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val cardInteraction = remember { MutableInteractionSource() }
    val cardHovered by cardInteraction.collectIsHoveredAsState()
    val playInteraction = remember { MutableInteractionSource() }
    val playHovered by playInteraction.collectIsHoveredAsState()
    val moreInteraction = remember { MutableInteractionSource() }
    val moreHovered by moreInteraction.collectIsHoveredAsState()

    val scrimAlpha by animateFloatAsState(
        targetValue = if (cardHovered || playHovered || moreHovered) 1f else 0f,
        animationSpec = tween(110),
        label = "bcLockupScrim"
    )
    val artShape = if (isCircle) CircleShape else RoundedCornerShape(7.dp)
    val aspect = if (isWide && !isCircle) 16f / 9f else 1f
    val strokeColor = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .hoverable(cardInteraction),
        horizontalAlignment = if (isCircle) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(artShape)
                .background(if (dark) Color(0xFF28282C) else Color(0xFFEFEFF2))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = onClick
                )
        ) {
            if (!artUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = bcTertiary(dark),
                    modifier = Modifier
                        .size(34.dp)
                        .align(Alignment.Center)
                )
            }

            // 0.5.dp inset hairline stroke
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(0.5.dp, strokeColor, artShape)
            )

            // Hover scrim (#3333334d)
            if (scrimAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = scrimAlpha }
                        .background(BitChordLockupHover)
                )
            }

            // Active now-playing indicator (bottom-left, hidden on hover when play platter takes over)
            if (isActive && scrimAlpha < 0.5f && !isCircle) {
                BitChordPlayingIndicator(
                    isPlaying = isPlaying,
                    plated = true,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )
            }

            // Bottom-left 30.dp frosted play platter turning #FA233B on hover
            if (!isCircle) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .size(30.dp)
                        .graphicsLayer { alpha = scrimAlpha }
                        .clip(CircleShape)
                        .background(if (playHovered) BitChordKeyBgDark else Color(0x9E1E1E22))
                        .border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        .hoverable(playInteraction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = onPlayClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isActive && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isActive && isPlaying) "Pause $title" else "Play $title",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Top-right 28.dp ⋯ menu circle
            if (onMoreClick != null && !isCircle) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(28.dp)
                        .graphicsLayer { alpha = scrimAlpha }
                        .clip(CircleShape)
                        .background(if (moreHovered) BitChordKeyBgDark else Color(0x9E1E1E22))
                        .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .hoverable(moreInteraction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = moreInteraction,
                            indication = null,
                            onClick = onMoreClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "More options",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(if (isCircle) 10.dp else 8.dp))

        Text(
            text = title,
            style = if (isCircle) BitChordType.body else BitChordType.callout,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isActive) bcKeyColor(dark) else bcPrimaryInk(dark),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isCircle) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
        if (!isCircle && subtitle.isNotBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                style = BitChordType.callout,
                color = bcSecondaryInk(dark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ── 12. Track Row ─────────────────────────────────────────────────────────────

/**
 * Exact BitChord-PC track row: `54.dp` playlist row (when [artUrl] != null) or
 * `46.dp` album row (when [artUrl] == null), `0.5.dp` top hairline divider,
 * `12%` primary tint for the current track, and hover duration-to-`⋯` swap.
 */
@Composable
fun BitChordTrackRow(
    index: Int?,
    title: String,
    artist: String,
    album: String? = null,
    artUrl: String? = null,
    durationText: String = "",
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    showHeader: Boolean = false,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val isPlaylist = artUrl != null
    val rowHeight = if (isPlaylist) 54.dp else 46.dp
    val rowShape = RoundedCornerShape(if (isPlaylist) 12.dp else 6.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val rowBg = when {
        isCurrent -> bcPrimaryInk(dark).copy(alpha = 0.12f)
        hovered -> if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)
        else -> Color.Transparent
    }
    val key = bcKeyColor(dark)

    Column(modifier = modifier.fillMaxWidth()) {
        if (showHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.width(if (isPlaylist) 52.dp else 36.dp)) {
                    Text(
                        text = if (isPlaylist) "SONG" else "#",
                        style = BitChordType.caption2,
                        color = bcTertiary(dark),
                        letterSpacing = 0.6.sp
                    )
                }
                Text(
                    text = if (isPlaylist) "" else "TITLE",
                    style = BitChordType.caption2,
                    color = bcTertiary(dark),
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.weight(if (isPlaylist) 1.45f else 1f)
                )
                if (isPlaylist) {
                    Text(
                        text = "ARTIST",
                        style = BitChordType.caption2,
                        color = bcTertiary(dark),
                        letterSpacing = 0.6.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (album != null) {
                        Text(
                            text = "ALBUM",
                            style = BitChordType.caption2,
                            color = bcTertiary(dark),
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = "TIME",
                    style = BitChordType.caption2,
                    color = bcTertiary(dark),
                    letterSpacing = 0.6.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(64.dp)
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = bcDivider(dark))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
        ) {
            // Top 0.5.dp hairline divider, hidden when current or hovered
            if (!isCurrent && !hovered) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = bcDivider(dark),
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(rowShape)
                    .background(rowBg)
                    .hoverable(interactionSource)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Leading slot: 40.dp artwork (playlist) or track number (album)
                if (isPlaylist) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (dark) Color(0xFF2C2C2E) else Color(0xFFEFEFF2)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!artUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = artUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = bcTertiary(dark),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                BitChordPlayingIndicator(isPlaying = isPlaying, plated = true)
                            }
                        } else if (hovered) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play $title",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                } else {
                    Box(
                        modifier = Modifier.width(36.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        when {
                            isCurrent -> BitChordPlayingIndicator(
                                isPlaying = isPlaying,
                                plated = false,
                                color = key
                            )
                            hovered -> Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play $title",
                                tint = bcPrimaryInk(dark),
                                modifier = Modifier.size(18.dp)
                            )
                            else -> Text(
                                text = index?.toString().orEmpty(),
                                style = BitChordType.body.merge(BitChordType.tabularNums),
                                color = bcSecondaryInk(dark)
                            )
                        }
                    }
                }

                // Title (+ subtitle for album rows)
                if (isPlaylist) {
                    Text(
                        text = title,
                        style = BitChordType.body,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isCurrent) key else bcPrimaryInk(dark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1.45f)
                            .padding(end = 12.dp)
                    )
                    Text(
                        text = artist,
                        style = BitChordType.body,
                        color = bcSecondaryInk(dark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    )
                    if (album != null) {
                        Text(
                            text = album,
                            style = BitChordType.body,
                            color = bcSecondaryInk(dark),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = title,
                            style = BitChordType.body,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCurrent) key else bcPrimaryInk(dark),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (artist.isNotBlank()) {
                            Text(
                                text = artist,
                                style = BitChordType.callout,
                                color = bcSecondaryInk(dark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Duration / hover ⋯ swap
                Box(
                    modifier = Modifier.width(64.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    if (hovered && onMoreClick != null) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = onMoreClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "More options",
                                tint = key,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else if (durationText.isNotBlank()) {
                        Text(
                            text = durationText,
                            style = BitChordType.body.merge(BitChordType.tabularNums),
                            color = bcSecondaryInk(dark),
                            maxLines = 1,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
        }
    }
}

// ── 13. Grouped Settings Primitives ───────────────────────────────────────────

/** Uppercase section label positioned above a [BitChordSettingsCard]. */
@Composable
fun BitChordSettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    Text(
        text = title.uppercase(),
        style = BitChordType.subheadEmphasized,
        letterSpacing = 1.2.sp,
        color = bcSecondaryInk(dark).copy(alpha = 0.85f),
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
    )
}

/** `14.dp` grouped settings card with `5%` surface fill and `0.5.dp` hairline border. */
@Composable
fun BitChordSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = ThemeState.effectiveDarkMode
    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = bcQuinary(dark),
        border = BorderStroke(0.5.dp, if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)),
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (dark) 6.dp else 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.18f else 0.06f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.18f else 0.06f)
            )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

/** Individual row inside a [BitChordSettingsCard] with optional leading icon, subtitle, and trailing slot. */
@Composable
fun BitChordSettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    iconTint: Color = Color.Unspecified,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val resolvedIconTint = if (iconTint != Color.Unspecified) iconTint else bcSecondaryInk(dark)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (hovered && onClick != null) {
                    if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f)
                } else {
                    Color.Transparent
                }
            )
            .then(
                if (onClick != null) {
                    Modifier
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = resolvedIconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = BitChordType.title3,
                color = bcPrimaryInk(dark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = BitChordType.callout,
                    color = bcSecondaryInk(dark),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

// ── 14. Shelf Carousel Arrows ─────────────────────────────────────────────────

/** Frosted `28×52.dp` left/right scroll arrow pills for horizontal carousels. */
@Composable
fun BitChordShelfArrows(
    canScrollBack: Boolean,
    canScrollForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    val pillBg = if (dark) Color(0xC228282C) else Color(0xE0F5F5F7)
    val pillBorder = BorderStroke(0.5.dp, if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f))
    val iconColor = bcPrimaryInk(dark)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = pillBg,
            border = pillBorder,
            modifier = Modifier
                .size(width = 28.dp, height = 52.dp)
                .alpha(if (canScrollBack) 1f else 0.35f)
                .clip(RoundedCornerShape(14.dp))
                .pointerHoverIcon(if (canScrollBack) PointerIcon.Hand else PointerIcon.Default)
                .clickable(enabled = canScrollBack, onClick = onBack)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Scroll left",
                    tint = iconColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = pillBg,
            border = pillBorder,
            modifier = Modifier
                .size(width = 28.dp, height = 52.dp)
                .alpha(if (canScrollForward) 1f else 0.35f)
                .clip(RoundedCornerShape(14.dp))
                .pointerHoverIcon(if (canScrollForward) PointerIcon.Hand else PointerIcon.Default)
                .clickable(enabled = canScrollForward, onClick = onForward)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Scroll right",
                    tint = iconColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// ── Internal Picker Helper (used by UiThemePickerSection) ─────────────────────

@Composable
internal fun BitChordAppearanceControlsStrip(
    modifier: Modifier = Modifier
) {
    val dark = ThemeState.effectiveDarkMode
    BitChordSettingsCard(modifier = modifier) {
        BitChordSettingsRow(
            title = "Theme",
            subtitle = "Follow system or lock dark/light appearance",
            trailing = {
                BitChordSegmentedControl(
                    options = BitChordThemeMode.entries,
                    selected = ThemeState.themeMode,
                    label = { it.label },
                    onSelect = { ThemeState.applyThemeMode(it) },
                    modifier = Modifier.width(210.dp)
                )
            }
        )
        HorizontalDivider(
            thickness = 0.5.dp,
            color = bcDivider(dark),
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        BitChordSettingsRow(
            title = "Full Screen Player",
            subtitle = "Simple solid canvas or Glassy artwork-tinted controls",
            trailing = {
                BitChordSegmentedControl(
                    options = BitChordFullScreenTheme.entries,
                    selected = ThemeState.fullScreenTheme,
                    label = { it.label },
                    onSelect = { ThemeState.applyFullScreenTheme(it) },
                    modifier = Modifier.width(164.dp)
                )
            }
        )
    }
}

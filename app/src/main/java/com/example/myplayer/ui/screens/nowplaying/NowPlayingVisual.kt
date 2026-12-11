package com.example.myplayer.ui.screens.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.myplayer.data.local.entity.SongEntity
import com.example.myplayer.playback.AudioQualityInfo
import com.example.myplayer.playback.BluetoothCodecTelemetry
import com.example.myplayer.ui.theme.CharcoalPrimary
import com.example.myplayer.ui.theme.*
import com.example.myplayer.ui.theme.PureWhite
import com.example.myplayer.ui.theme.SlateSecondary
import com.example.myplayer.ui.theme.SilverMuted
import com.example.myplayer.ui.myplayer.MyPlayerAnimatedCanvasOverlay
import com.example.myplayer.ui.myplayer.MyPlayerAtmosphereBlurBox
import com.example.myplayer.ui.myplayer.MyPlayerBluetoothCodecBadge
import com.example.myplayer.ui.myplayer.MyPlayerFormatBadge
import com.example.myplayer.ui.myplayer.rememberMyPlayerUiStateHolder
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ── Exact Reference Color Palette ────────────────────────────────────────────
private val PlayerBlack     = Color(0xFF171C26)
private val PlayerDarkNavy  = Color(0xFF0F141D)
private val PlayerSurface   = Color(0xFF1C2330)
private val PlayerGrey      = Color(0xFF6C7890)
private val PlayerMuted     = Color(0xFFA4AAB7)
private val PlayerWhite     = Color(0xFFFFFFFF)
private val GlowCyan        = Color(0xFF88B8E6)
private val AccentPillColor = Color(0xFFC4E0FA)

/**
 * Premium Dark Radial Player UI.
 * 1. Progress arc is locked directly on the circle border of the spherical dome.
 * 2. Like button is aligned directly below the top apex of the arc.
 * 3. Integrated vertical scroll: Swiping up scrolls the entire screen upward to show
 *    the synced lyrics directly below the transport controls (no separate sliding drawer).
 */
@Composable
fun NowPlayingVisual(
    title: String?,
    artist: String?,
    artUri: String?,
    durationMs: Long,
    positionMs: Long,
    isPlaying: Boolean,
    isFavorite: Boolean = false,
    isShuffleEnabled: Boolean = false,
    repeatMode: Int = 0,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onFavorite: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onRepeat: () -> Unit = {},
    onBack: () -> Unit = {},
    onOptions: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    audioQuality: AudioQualityInfo = AudioQualityInfo(),
    btCodecTelemetry: BluetoothCodecTelemetry = BluetoothCodecTelemetry(),
    modifier: Modifier = Modifier,
    lyricsContent: @Composable () -> Unit = {}
) {
    if (ThemeState.isCrimsonTheme) {
        CrimsonBrutalistNowPlaying(
            title = title,
            artist = artist,
            artUri = artUri,
            durationMs = durationMs,
            positionMs = positionMs,
            isPlaying = isPlaying,
            isFavorite = isFavorite,
            isShuffleEnabled = isShuffleEnabled,
            repeatMode = repeatMode,
            onPlayPause = onPlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onSeek = onSeek,
            onFavorite = onFavorite,
            onShuffle = onShuffle,
            onRepeat = onRepeat,
            onBack = onBack,
            onOptions = onOptions,
            onOpenQueue = onOpenQueue,
            modifier = modifier
        )
        return
    }

    val hasValidDuration = durationMs > 0L
    var isDraggingProgress by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val rawProgress = if (hasValidDuration) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayProgress = if (isDraggingProgress) dragFraction else rawProgress

    val animatedProgress by animateFloatAsState(
        targetValue = displayProgress,
        animationSpec = spring(stiffness = 260f),
        label = "radialProgress"
    )

    val isDark = ThemeState.isDarkMode
    val myplayerState = rememberMyPlayerUiStateHolder()

    val bgMain = if (isDark) (if (myplayerState.amoledBlack) Color.Black else PlayerBlack) else PureWhite
    val textPrimary = if (isDark) PlayerWhite else CharcoalPrimary
    val textMuted = if (isDark) PlayerMuted else SlateSecondary
    val controlPrimary = if (isDark) PlayerWhite else CharcoalPrimary
    val trackInactive = if (isDark) PlayerGrey.copy(alpha = 0.35f) else Color(0xFFD6DBE4)
    val playBtnBg = if (isDark) PlayerWhite else CharcoalPrimary
    val playBtnIcon = if (isDark) PlayerBlack else PureWhite
    val pillBtnBg = if (isDark) PlayerSurface else Color(0xFFEEF2F6)
    val topBtnBg = if (isDark) Color.Black.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.85f)
    val topBtnBorder = if (isDark) PlayerWhite.copy(alpha = 0.22f) else CharcoalPrimary.copy(alpha = 0.15f)
    val topBtnTint = if (isDark) PlayerWhite else CharcoalPrimary

    val configuration = LocalWindowInfo.current
    val screenHeight = 640.dp
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bgMain)
            .verticalScroll(scrollState)
    ) {
        // ── 1. Hero Player Viewport (Fills initial screen height) ─────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(screenHeight)
        ) {
            // Album Art Background (Fills top ~62% of initial viewport, works 100% offline!)
            val context = androidx.compose.ui.platform.LocalContext.current
            val resolvedArtModel = remember(artUri, title, artist, context) {
                val cleanArt = artUri?.trim().orEmpty()
                val ytId = Regex("""/vi/([a-zA-Z0-9_-]{11})/""").find(cleanArt)?.groupValues?.getOrNull(1)
                val localArtFile = ytId?.let { java.io.File(java.io.File(context.filesDir, "artwork"), "$it.jpg") }
                when {
                    localArtFile != null && localArtFile.exists() && localArtFile.length() > 512L ->
                        android.net.Uri.fromFile(localArtFile).toString()
                    cleanArt.isNotBlank() -> cleanArt
                    !title.isNullOrBlank() && !artist.isNullOrBlank() ->
                        com.example.myplayer.data.artwork.model.ArtworkModel(
                            title = title,
                            artist = artist,
                            localUri = null
                        )
                    else -> null
                }
            }
            if (resolvedArtModel != null) {
                AsyncImage(
                    model = resolvedArtModel,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.64f)
                        .align(Alignment.TopCenter)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.64f)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.radialGradient(
                                colors = if (isDark) {
                                    listOf(Color(0xFF2B374A), PlayerDarkNavy, PlayerBlack)
                                } else {
                                    listOf(Color(0xFFDCE2EC), Color(0xFFEEF2F6), PureWhite)
                                },
                                radius = 600f
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = textMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(96.dp)
                    )
                }
            }

            // Cinematic Gradient Overlay (blends artwork smoothly into background)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.70f)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to bgMain.copy(alpha = 0.40f),
                                0.22f to Color.Transparent,
                                0.50f to bgMain.copy(alpha = 0.45f),
                                0.78f to bgMain.copy(alpha = 0.88f),
                                1f to bgMain
                            )
                        )
                    )
            )

            // Live Animated Canvas & Glass/Progressive Blur from Appearance Settings
            MyPlayerAnimatedCanvasOverlay(
                enabled = myplayerState.enableAnimatedCanvas,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize()
            )
            MyPlayerAtmosphereBlurBox(
                state = myplayerState,
                modifier = Modifier.fillMaxSize()
            )

            // Top Bar: Back (<) and Options (...)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 14.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Circular Back Button
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(topBtnBg)
                        .border(BorderStroke(1.dp, topBtnBorder), CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = controlPrimary),
                            onClick = onBack
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Back",
                        tint = topBtnTint,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Circular Queue / Up Next Button
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(topBtnBg)
                            .border(BorderStroke(1.dp, topBtnBorder), CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = controlPrimary),
                                onClick = onOpenQueue
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Queue",
                            tint = topBtnTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Circular Options Button
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(topBtnBg)
                            .border(BorderStroke(1.dp, topBtnBorder), CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = controlPrimary),
                                onClick = onOptions
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreHoriz,
                            contentDescription = "Options",
                            tint = topBtnTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // Song Title & Artist (Centered in upper area over artwork)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .align(Alignment.TopCenter)
                    .padding(top = screenHeight * 0.30f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title?.ifBlank { "No song playing" } ?: "No song playing",
                    color = textPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = artist?.ifBlank { "Unknown Artist" } ?: "Unknown Artist",
                    color = textMuted,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (myplayerState.audioFormatBadge) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MyPlayerFormatBadge(
                            formatText = audioQuality.format.ifBlank { "AAC" },
                            sampleRateHz = audioQuality.sampleRateHz
                        )
                        MyPlayerBluetoothCodecBadge(btCodecTelemetry)
                    }
                }
            }

            // ── 2. The Spherical Dome Console (Locked Arc on Circle Border) ──
            val domeHeight = screenHeight * 0.54f

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(domeHeight)
                    .align(Alignment.BottomCenter)
            ) {
                val yApexDp = 28.dp
                val startAngle = 216f
                val sweepAngle = 108f

                // Canvas draws Dome background & Music Bar directly on the circle border
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(durationMs) {
                            detectTapGestures { offset ->
                                if (hasValidDuration) {
                                    val cx = size.width / 2f
                                    val yApexPx = yApexDp.toPx()
                                    val radius = size.width * 0.58f
                                    val cy = yApexPx + radius
                                    val dx = offset.x - cx
                                    val dy = offset.y - cy
                                    val dist = sqrt(dx * dx + dy * dy)
                                    if (dy < 0 && abs(dist - radius) <= 36.dp.toPx()) {
                                        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                        if (angle < 0) angle += 360f
                                        val p = ((angle - startAngle) / sweepAngle).coerceIn(0f, 1f)
                                        onSeek((p * durationMs).toLong())
                                    }
                                }
                            }
                        }
                        .pointerInput(durationMs) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    if (hasValidDuration) {
                                        val cx = size.width / 2f
                                        val yApexPx = yApexDp.toPx()
                                        val radius = size.width * 0.58f
                                        val cy = yApexPx + radius
                                        val dx = offset.x - cx
                                        val dy = offset.y - cy
                                        val dist = sqrt(dx * dx + dy * dy)
                                        if (dy < 0 && abs(dist - radius) <= 40.dp.toPx()) {
                                            isDraggingProgress = true
                                            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                            if (angle < 0) angle += 360f
                                            dragFraction = ((angle - startAngle) / sweepAngle).coerceIn(0f, 1f)
                                        }
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    if (isDraggingProgress && hasValidDuration) {
                                        val cx = size.width / 2f
                                        val yApexPx = yApexDp.toPx()
                                        val radius = size.width * 0.58f
                                        val cy = yApexPx + radius
                                        val dx = change.position.x - cx
                                        val dy = change.position.y - cy
                                        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                        if (angle < 0) angle += 360f
                                        dragFraction = ((angle - startAngle) / sweepAngle).coerceIn(0f, 1f)
                                    }
                                },
                                onDragEnd = {
                                    if (isDraggingProgress) {
                                        if (hasValidDuration) {
                                            onSeek((dragFraction * durationMs).toLong())
                                        }
                                        isDraggingProgress = false
                                    }
                                },
                                onDragCancel = {
                                    isDraggingProgress = false
                                }
                            )
                        }
                ) {
                    val cx = size.width / 2f
                    val yApexPx = yApexDp.toPx()
                    val radius = size.width * 0.58f
                    val cy = yApexPx + radius
                    val strokeW = 4.dp.toPx()

                    val dxEdge = -cx
                    val dyEdge = -sqrt((radius * radius - dxEdge * dxEdge).coerceAtLeast(0f))
                    val yEdge = cy + dyEdge
                    val edgeAngleLeft = 210.5f
                    val edgeSweep = 119f

                    // A. Spherical Dome Path: top boundary matches the exact circular arc
                    val domePath = Path().apply {
                        moveTo(0f, size.height)
                        lineTo(0f, yEdge)
                        arcTo(
                            rect = Rect(
                                left = cx - radius,
                                top = cy - radius,
                                right = cx + radius,
                                bottom = cy + radius
                            ),
                            startAngleDegrees = edgeAngleLeft,
                            sweepAngleDegrees = edgeSweep,
                            forceMoveTo = false
                        )
                        lineTo(size.width, size.height)
                        close()
                    }

                    // Fill dome with radial gradient
                    drawPath(
                        path = domePath,
                        brush = Brush.radialGradient(
                            colors = if (isDark) {
                                listOf(
                                    Color(0xFF263346),
                                    PlayerDarkNavy,
                                    PlayerBlack
                                )
                            } else {
                                listOf(
                                    Color(0xFFDCE2EC),
                                    Color(0xFFEEF2F6),
                                    PureWhite
                                )
                            },
                            center = Offset(cx, cy * 0.75f),
                            radius = radius * 1.3f
                        )
                    )

                    // B. Subtle outer edge rim on the dome boundary
                    drawArc(
                        color = if (isDark) PlayerWhite.copy(alpha = 0.08f) else CharcoalPrimary.copy(alpha = 0.08f),
                        startAngle = edgeAngleLeft,
                        sweepAngle = edgeSweep,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 1.dp.toPx())
                    )

                    // C. Inactive Music Bar Track on the Dome Circle Border
                    drawArc(
                        color = trackInactive,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )

                    // D. Active Played Arc Track on the Dome Circle Border
                    drawArc(
                        color = controlPrimary,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle * animatedProgress,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )

                    // E. Circular Thumb Knob on the Circle Border
                    val currentAngleDeg = startAngle + (sweepAngle * animatedProgress)
                    val rad = Math.toRadians(currentAngleDeg.toDouble())
                    val thumbX = cx + radius * cos(rad).toFloat()
                    val thumbY = cy + radius * sin(rad).toFloat()

                    // Thumb outer ambient halo
                    drawCircle(
                        color = if (isDark) GlowCyan.copy(alpha = 0.45f) else CharcoalPrimary.copy(alpha = 0.25f),
                        radius = 12.dp.toPx(),
                        center = Offset(thumbX, thumbY)
                    )
                    // Thumb solid core
                    drawCircle(
                        color = if (isDark) PlayerWhite else CharcoalPrimary,
                        radius = 7.dp.toPx(),
                        center = Offset(thumbX, thumbY)
                    )
                }

                // ── Like (Heart) Button: Aligned directly below the arc apex ──
                IconButton(
                    onClick = onFavorite,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = yApexDp + 14.dp)
                        .size(38.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) Color(0xFFFF5252) else controlPrimary.copy(alpha = 0.70f),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // ── Shuffle, Curved Accent Pill, Repeat ───────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = 92.dp)
                        .padding(horizontal = 46.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Circular Shuffle Button
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(pillBtnBg)
                            .border(
                                BorderStroke(
                                    1.dp,
                                    if (isShuffleEnabled) controlPrimary.copy(alpha = 0.45f) else controlPrimary.copy(alpha = 0.12f)
                                ),
                                CircleShape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = controlPrimary),
                                onClick = onShuffle
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (isShuffleEnabled) controlPrimary else textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Accent Pill
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(7.dp)
                            .clip(RoundedCornerShape(3.5.dp))
                            .background(if (isDark) AccentPillColor.copy(alpha = 0.70f) else Color(0xFF88B8E6).copy(alpha = 0.50f))
                    )

                    // Circular Repeat Button
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(pillBtnBg)
                            .border(
                                BorderStroke(
                                    1.dp,
                                    if (repeatMode > 0) controlPrimary.copy(alpha = 0.45f) else controlPrimary.copy(alpha = 0.12f)
                                ),
                                CircleShape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = controlPrimary),
                                onClick = onRepeat
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val repeatIcon = if (repeatMode == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = "Repeat",
                            tint = if (repeatMode > 0) controlPrimary else textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // ── Central Transport Pod: [|◀]  (  [▶ / ⏸]  )  [▶|] ─────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = 156.dp)
                        .padding(horizontal = 38.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Skip Previous
                    IconButton(
                        onClick = onPrevious,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous",
                            tint = controlPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    // Central Hero Play/Pause with Concentric Vortex Rings
                    Box(
                        modifier = Modifier.size(118.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = if (isDark) {
                                        listOf(
                                            GlowCyan.copy(alpha = 0.38f),
                                            Color(0xFF263346).copy(alpha = 0.22f),
                                            Color.Transparent
                                        )
                                    } else {
                                        listOf(
                                            Color(0xFFB0C4DE).copy(alpha = 0.40f),
                                            Color(0xFFD6DBE4).copy(alpha = 0.22f),
                                            Color.Transparent
                                        )
                                    }
                                )
                            )
                            drawCircle(
                                color = if (isDark) GlowCyan.copy(alpha = 0.45f) else CharcoalPrimary.copy(alpha = 0.20f),
                                style = Stroke(1.5.dp.toPx()),
                                radius = size.minDimension * 0.46f
                            )
                            drawCircle(
                                color = if (isDark) PlayerWhite.copy(alpha = 0.25f) else CharcoalPrimary.copy(alpha = 0.10f),
                                style = Stroke(1.dp.toPx()),
                                radius = size.minDimension * 0.41f
                            )
                        }

                        // Inner Solid Circle Button
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .shadow(
                                    elevation = 22.dp,
                                    shape = CircleShape,
                                    spotColor = if (isDark) GlowCyan else Color(0x33000000),
                                    ambientColor = if (isDark) PlayerWhite.copy(alpha = 0.5f) else Color(0x1A000000)
                                )
                                .clip(CircleShape)
                                .background(playBtnBg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = playBtnIcon),
                                    onClick = onPlayPause
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = playBtnIcon,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    // Skip Next
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next",
                            tint = controlPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // ── Timestamps (Current Position & Duration) ──────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = 282.dp)
                        .padding(horizontal = 50.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val currentPos = if (isDraggingProgress && hasValidDuration) (dragFraction * durationMs).toLong() else positionMs
                    Text(
                        text = formatTime(currentPos),
                        color = textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (hasValidDuration) formatTime(durationMs) else "--:--",
                        color = textMuted,
                        fontSize = 12.sp
                    )
                }

                // ── Swipe Up for Lyrics Prompt ────────────────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                coroutineScope.launch {
                                    scrollState.animateScrollTo(scrollState.maxValue)
                                }
                            }
                        )
                        .padding(bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Swipe up for lyrics",
                        tint = textMuted.copy(alpha = 0.85f),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "SWIPE UP FOR LYRICS",
                        color = textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp
                    )
                }
            }
        }

        // ── 2. Synced Lyrics Section (Revealed smoothly on swipe up / scroll) ─
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 16.dp, bottom = 48.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Lyrics,
                    contentDescription = null,
                    tint = textPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Lyrics",
                    color = textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            lyricsContent()
        }
    }
}

/**
 * Overload accepting [SongEntity] directly for clean standalone consumption.
 */
@Composable
fun NowPlayingVisual(
    song: SongEntity,
    isPlaying: Boolean,
    progress: Float,
    currentPositionMs: Long,
    durationMs: Long,
    isFavorite: Boolean = false,
    isShuffleEnabled: Boolean = false,
    repeatEnabled: Boolean = false,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onFavorite: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onRepeat: () -> Unit = {},
    onBack: () -> Unit = {},
    onQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
    lyricsContent: @Composable () -> Unit
) {
    NowPlayingVisual(
        title = song.title,
        artist = song.artist,
        artUri = song.albumArt,
        durationMs = durationMs,
        positionMs = currentPositionMs,
        isPlaying = isPlaying,
        isFavorite = isFavorite,
        isShuffleEnabled = isShuffleEnabled,
        repeatMode = if (repeatEnabled) 1 else 0,
        onPlayPause = onPlayPause,
        onPrevious = onPrevious,
        onNext = onNext,
        onSeek = { frac ->
            if (durationMs > 0L) {
                onSeek(frac.toFloat() / durationMs.toFloat())
            }
        },
        onFavorite = onFavorite,
        onShuffle = onShuffle,
        onRepeat = onRepeat,
        onBack = onBack,
        onOptions = onQueue,
        onOpenQueue = onQueue,
        modifier = modifier,
        lyricsContent = lyricsContent
    )
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

@Composable
private fun CrimsonBrutalistNowPlaying(
    title: String?,
    artist: String?,
    artUri: String?,
    durationMs: Long,
    positionMs: Long,
    isPlaying: Boolean,
    isFavorite: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onFavorite: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onBack: () -> Unit,
    onOptions: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasValidDuration = durationMs > 0L
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val rawProgress = if (hasValidDuration) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val displayFraction = if (isScrubbing) scrubFraction else rawProgress
    val displayPosMs = if (isScrubbing && hasValidDuration) (scrubFraction * durationMs).toLong() else positionMs

    val context = androidx.compose.ui.platform.LocalContext.current
    val resolvedArtModel = remember(artUri, title, artist, context) {
        val cleanArt = artUri?.trim().orEmpty()
        when {
            cleanArt.startsWith("/") -> android.net.Uri.fromFile(java.io.File(cleanArt))
            cleanArt.startsWith("file://") || cleanArt.startsWith("content://") -> android.net.Uri.parse(cleanArt)
            else -> {
                val ytId = Regex("/vi/([a-zA-Z0-9_-]{11})/").find(cleanArt)?.groupValues?.getOrNull(1)
                val localArtFile = ytId?.let { java.io.File(java.io.File(context.filesDir, "artwork"), "$it.jpg") }
                if (localArtFile != null && localArtFile.exists() && localArtFile.length() > 512L) {
                    android.net.Uri.fromFile(localArtFile)
                } else if (!title.isNullOrBlank() || !artist.isNullOrBlank()) {
                    com.example.myplayer.data.artwork.model.ArtworkModel(
                        title = title,
                        artist = artist,
                        localUri = cleanArt.ifBlank { null }
                    )
                } else {
                    cleanArt.ifBlank { null }
                }
            }
        }
    }

    val artSize = 256.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CrimsonDayBg)
    ) {
        // ── 1. TOP BAND: Bold Crimson Red Poster Stage ───────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .crimsonPosterBand(0, topBorder = false, bottomBorder = true)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Action Row: Back | NOW PLAYING badge | Queue & Options
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(PureWhite, RectangleShape)
                        .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Back",
                        tint = CrimsonDayInk,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(CrimsonGold, RectangleShape)
                        .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onOptions)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    val qualityLabel = "NOW PLAYING"
                    Text(
                        text = qualityLabel,
                        color = CrimsonDayInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                            .background(PureWhite, RectangleShape)
                            .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                            .bouncyPopClick(onClick = onOpenQueue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Queue",
                            tint = CrimsonDayInk,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                            .background(PureWhite, RectangleShape)
                            .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                            .bouncyPopClick(onClick = onOptions),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreHoriz,
                            contentDescription = "Options",
                            tint = CrimsonDayInk,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Centerpiece Sharp 0.dp Square Album Art with Thick Black Frame & 6.dp Hard Black Offset Shadow
            Box(
                modifier = Modifier
                    .size(artSize)
                    .brutalistShadow(offsetX = 6.dp, offsetY = 6.dp, shadowColor = CrimsonDayInk, enabled = true)
                    .background(CrimsonGold, RectangleShape)
                    .border(BorderStroke(3.dp, CrimsonDayInk), RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                if (resolvedArtModel != null) {
                    val stableKey = remember(artUri, title, artist) {
                        artUri?.takeIf { it.isNotBlank() } ?: "${artist.orEmpty()}_${title.orEmpty()}"
                    }
                    val imgReq = remember(context, resolvedArtModel, stableKey) {
                        coil.request.ImageRequest.Builder(context)
                            .data(resolvedArtModel)
                            .diskCacheKey(stableKey)
                            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = imgReq,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = CrimsonDayInk,
                        modifier = Modifier.size(84.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
        }

        // ── 2. MIDDLE BAND: Sunburst Gold Title, Artist & Favorite ───────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .crimsonPosterBand(3, topBorder = false, bottomBorder = true)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title?.ifBlank { "No song playing" } ?: "No song playing",
                    color = CrimsonDayInk,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artist?.ifBlank { "Unknown Artist" } ?: "Unknown Artist",
                    color = CrimsonDayMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                    .background(if (isFavorite) CrimsonHeroRed else PureWhite, RectangleShape)
                    .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                    .bouncyPopClick(onClick = onFavorite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) PureWhite else CrimsonDayInk,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // ── 3. BOTTOM BAND: Warm Paper Cream Scrubber & Sharp Square Controls ─
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CrimsonDayBg)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Slider(
                value = displayFraction,
                onValueChange = {
                    isScrubbing = true
                    scrubFraction = it
                },
                onValueChangeFinished = {
                    if (hasValidDuration) {
                        onSeek((scrubFraction * durationMs).toLong())
                    }
                    isScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = CrimsonDayInk,
                    activeTrackColor = CrimsonHeroRed,
                    inactiveTrackColor = CrimsonDayInk.copy(alpha = 0.22f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatTime(displayPosMs),
                    color = CrimsonDayInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (hasValidDuration) formatTime(durationMs) else "--:--",
                    color = CrimsonDayMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(14.dp))

            // Sharp 0.dp Square Transport Row: [Shuffle] [Prev] [PLAY/PAUSE] [Next] [Repeat]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Shuffle
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(if (isShuffleEnabled) CrimsonRoyalBlue else PureWhite, RectangleShape)
                        .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onShuffle),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (isShuffleEnabled) PureWhite else CrimsonDayInk,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Skip Previous
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(PureWhite, RectangleShape)
                        .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onPrevious),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Previous",
                        tint = CrimsonDayInk,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Hero Sharp Square Play/Pause Button
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(CrimsonHeroRed, RectangleShape)
                        .border(BorderStroke(2.5.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onPlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = PureWhite,
                        modifier = Modifier.size(38.dp)
                    )
                }

                // Skip Next
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(PureWhite, RectangleShape)
                        .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onNext),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        tint = CrimsonDayInk,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Repeat
                val repeatIcon = if (repeatMode == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, shadowColor = CrimsonDayInk, enabled = true)
                        .background(if (repeatMode > 0) CrimsonEmerald else PureWhite, RectangleShape)
                        .border(BorderStroke(2.dp, CrimsonDayInk), RectangleShape)
                        .bouncyPopClick(onClick = onRepeat),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = "Repeat",
                        tint = if (repeatMode > 0) PureWhite else CrimsonDayInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Clean clearance for persistent NowPlayingBottomDockBar
            Spacer(
                modifier = Modifier
                    .navigationBarsPadding()
                    .height(80.dp)
            )
        }
    }
}

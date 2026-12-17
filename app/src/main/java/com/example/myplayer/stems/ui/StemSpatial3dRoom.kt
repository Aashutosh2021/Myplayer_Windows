package com.example.myplayer.stems.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.stems.model.StemDragAxisMode
import com.example.myplayer.stems.model.StemMixState
import com.example.myplayer.stems.model.StemRecordedGesture
import com.example.myplayer.stems.model.StemSpatial8dConfig
import com.example.myplayer.stems.model.StemSpatialMotionMode
import com.example.myplayer.stems.model.StemSpatialPoint
import com.example.myplayer.stems.model.StemSpatialTelemetry
import com.example.myplayer.stems.model.StemType
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.theme.InterFontFamily
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val StemDefaultCameraYaw = -22f
private const val StemDefaultCameraPitch = 28f
private const val StemTopDownCameraYaw = 0f
private const val StemTopDownCameraPitch = 84f
private const val StemCameraDistance = 3.4f
private const val ListenerRoomY = 0.22f
private const val StemHeadSize = 0.088f

private val RoomBoxEdges = arrayOf(
    intArrayOf(0, 1), intArrayOf(1, 3), intArrayOf(3, 2), intArrayOf(2, 0),
    intArrayOf(4, 5), intArrayOf(5, 7), intArrayOf(7, 6), intArrayOf(6, 4),
    intArrayOf(0, 4), intArrayOf(1, 5), intArrayOf(2, 6), intArrayOf(3, 7)
)

private class StemProjected(val point: Offset, val depth: Float, val scale: Float)

/**
 * 3D perspective camera & projection for the Stem Spatial Room (matching Audio FX Lab's 3D Sims).
 * Coordinates: x in [-1, 1] (Left..Right), y in [0, 1] (Floor..Ceiling), z in [-1, 1] (Back..Front).
 */
private class StemRoomView(size: Size, yawDegrees: Float, pitchDegrees: Float) {
    val halfX = 1.0f
    val halfZ = 1.0f
    val halfY = 0.64f

    private val yawCos = cos(Math.toRadians(yawDegrees.toDouble())).toFloat()
    private val yawSin = sin(Math.toRadians(yawDegrees.toDouble())).toFloat()
    private val pitchCos = cos(Math.toRadians(pitchDegrees.toDouble())).toFloat()
    private val pitchSin = sin(Math.toRadians(pitchDegrees.toDouble())).toFloat()
    private val center = Offset(size.width / 2f, size.height / 2f)

    private val focal: Float = run {
        val radius = sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ)
        min(size.width, size.height) / 2f * 1.12f * sqrt(StemCameraDistance * StemCameraDistance - radius * radius) / radius
    }

    val floorSquash = abs(pitchSin)

    fun pixels(at: StemProjected, worldSize: Float): Float = focal * worldSize / at.depth

    fun worldX(x: Float) = x * halfX
    fun worldY(y: Float) = (y - 0.5f) * 2f * halfY
    fun worldZ(z: Float) = z * halfZ

    fun project(x: Float, y: Float, z: Float): StemProjected =
        projectWorld(worldX(x), worldY(y), worldZ(z))

    fun projectWorld(wx: Float, wy: Float, wz: Float): StemProjected {
        val x1 = wx * yawCos + wz * yawSin
        val z1 = -wx * yawSin + wz * yawCos
        val y2 = wy * pitchCos + z1 * pitchSin
        val z2 = -wy * pitchSin + z1 * pitchCos
        val depth = z2 + StemCameraDistance
        val k = focal / depth
        return StemProjected(Offset(center.x + x1 * k, center.y - y2 * k), depth, StemCameraDistance / depth)
    }

    fun onLevel(point: Offset, roomY: Float): Pair<Float, Float>? {
        val planeY = worldY(roomY)
        val eye = toWorld(0f, 0f, -StemCameraDistance)
        val dir = toWorld((point.x - center.x) / focal, -(point.y - center.y) / focal, 1f)
        if (abs(dir[1]) < 1e-4f) return null
        val t = (planeY - eye[1]) / dir[1]
        if (t <= 0f) return null
        return (eye[0] + dir[0] * t) / halfX to (eye[2] + dir[2] * t) / halfZ
    }

    fun heightPixels(x: Float, roomY: Float, z: Float): Float {
        val a = project(x, roomY, z).point
        val b = project(x, (roomY + 0.5f), z).point
        return max(1f, (a - b).getDistance() * 2f)
    }

    private fun toWorld(cx: Float, cy: Float, cz: Float): FloatArray {
        val y1 = cy * pitchCos - cz * pitchSin
        val z1 = cy * pitchSin + cz * pitchCos
        val wx = cx * yawCos - z1 * yawSin
        val wz = cx * yawSin + z1 * yawCos
        return floatArrayOf(wx, y1, wz)
    }
}

private class StemRoomLastFrame {
    var view: StemRoomView? = null
}

private fun stemElevToRoomY(elevation: Float): Float =
    (ListenerRoomY + elevation.coerceIn(0f, 1f) * (1f - ListenerRoomY)).coerceIn(ListenerRoomY, 1f)

private fun roomYToStemElev(roomY: Float): Float =
    ((roomY - ListenerRoomY) / (1f - ListenerRoomY)).coerceIn(0f, 1f)

private fun stemDisplayName(stem: StemType): String = when (stem) {
    StemType.VOCALS -> "Vocals"
    StemType.DRUMS -> "Drums"
    StemType.BASS -> "Bass"
    StemType.OTHER -> "Music"
}

/**
 * Interactive 3D Sims-style spatial room for the 4 separated stems (Vocals, Drums, Bass, Music).
 */
@Composable
internal fun StemSpatial3dRoom(
    config: StemSpatial8dConfig,
    telemetry: StemSpatialTelemetry,
    mixState: StemMixState,
    selectedStem: StemType,
    onSelectStem: (StemType) -> Unit,
    onMoveStem: (StemType, StemSpatialPoint) -> Unit,
    onResetAll: () -> Unit,
    isRecordingPath: Boolean = false,
    dragAxisMode: StemDragAxisMode = StemDragAxisMode.FLAT_XZ,
    liveRecordingPoints: List<StemSpatialPoint> = emptyList(),
    onGestureStrokeStart: (StemType) -> Unit = {},
    onGestureStrokePoint: (StemType, StemSpatialPoint) -> Unit = { _, _ -> },
    onGestureStrokeEnd: (StemType) -> Unit = {},
    modifier: Modifier = Modifier,
    height: Dp = 310.dp
) {
    var yaw by rememberSaveable { mutableFloatStateOf(StemDefaultCameraYaw) }
    var pitch by rememberSaveable { mutableFloatStateOf(StemDefaultCameraPitch) }
    var isTopDown by rememberSaveable { mutableStateOf(false) }

    val frame = remember { StemRoomLastFrame() }
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    val labelStyle = remember {
        TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }
    val axisStyle = remember {
        TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp
        )
    }
    val stemLabels = remember(textMeasurer, labelStyle) {
        StemType.ORDERED.associateWith { stem ->
            textMeasurer.measure(stemDisplayName(stem), labelStyle)
        }
    }
    val axisLabels = remember(textMeasurer, axisStyle) {
        mapOf(
            "FRONT" to textMeasurer.measure("FRONT", axisStyle),
            "BACK" to textMeasurer.measure("BACK", axisStyle),
            "L" to textMeasurer.measure("L", axisStyle),
            "R" to textMeasurer.measure("R", axisStyle)
        )
    }

    val activePositions: Map<StemType, StemSpatialPoint> = if (config.mode == StemSpatialMotionMode.MANUAL_3D) {
        StemType.ORDERED.associateWith { stem ->
            val recorded = config.recordedGestureFor(stem)
            if (recorded != null && !(isRecordingPath && stem == selectedStem)) {
                telemetry.positions[stem] ?: recorded.keyframes.first().let {
                    StemSpatialPoint(it.x, it.y, it.z)
                }
            } else {
                config.manualPositionFor(stem)
            }
        }
    } else {
        StemType.ORDERED.associateWith { telemetry.positions[it] ?: config.manualPositionFor(it) }
    }

    val currentPositions by rememberUpdatedState(activePositions)
    val currentSelected by rememberUpdatedState(selectedStem)
    val currentOnSelect by rememberUpdatedState(onSelectStem)
    val currentOnMove by rememberUpdatedState(onMoveStem)
    val currentRecording by rememberUpdatedState(isRecordingPath)
    val currentAxisMode by rememberUpdatedState(dragAxisMode)
    val currentOnStrokeStart by rememberUpdatedState(onGestureStrokeStart)
    val currentOnStrokePoint by rememberUpdatedState(onGestureStrokePoint)
    val currentOnStrokeEnd by rememberUpdatedState(onGestureStrokeEnd)

    val activeStemPoint = activePositions[selectedStem] ?: config.manualPositionFor(selectedStem)
    val activeStemAccent = Color(selectedStem.accentHex)
    val borderColor = if (isRecordingPath) Color(0xFFEF4444) else LabColors.StageLine
    val borderWidth = if (isRecordingPath) 2.dp else 1.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(themeShape(22.dp))
            .background(LabColors.Stage)
            .border(borderWidth, borderColor, themeShape(22.dp))
            .graphicsLayer()
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    var lastTap = 0L
                    val hitRadiusPx = 36.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val view = frame.view ?: return@awaitEachGesture
                        val snapshotPos = currentPositions

                        val recordingNow = currentRecording
                        val axisModeNow = currentAxisMode

                        var hitStem: StemType? = null
                        var bestDist = hitRadiusPx
                        for (stem in StemType.ORDERED) {
                            val pt = snapshotPos[stem] ?: continue
                            val proj = view.project(pt.x, stemElevToRoomY(pt.y), pt.z)
                            val d = (proj.point - down.position).getDistance()
                            if (d < bestDist) {
                                bestDist = d
                                hitStem = stem
                            }
                        }
                        if (recordingNow && hitStem == null) {
                            hitStem = currentSelected
                        }

                        if (hitStem != null) {
                            currentOnSelect(hitStem)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            down.consume()
                        }

                        val liftedStem = hitStem ?: currentSelected
                        var dragging = false
                        var lifting = false
                        var strokeStarted = false
                        var grabOffset: Pair<Float, Float>? = null
                        var verticalBasePoint: StemSpatialPoint? = null
                        var verticalRoomY = ListenerRoomY
                        var lastSinglePos = down.position
                        var lastCentroid = Offset.Zero
                        var liftBasePoint: StemSpatialPoint? = null
                        var liftRoomY = ListenerRoomY

                        if (recordingNow && hitStem != null) {
                            currentOnStrokeStart(hitStem)
                            strokeStarted = true
                            val startPt = snapshotPos[hitStem] ?: StemSpatialPoint()
                            verticalBasePoint = startPt
                            verticalRoomY = stemElevToRoomY(startPt.y)
                            if (axisModeNow == StemDragAxisMode.FLAT_XZ) {
                                val directXZ = view.onLevel(down.position, stemElevToRoomY(startPt.y))
                                if (directXZ != null) {
                                    val snapped = StemSpatialPoint(
                                        x = directXZ.first.coerceIn(-1f, 1f),
                                        y = startPt.y,
                                        z = directXZ.second.coerceIn(-1f, 1f)
                                    )
                                    grabOffset = 0f to 0f
                                    currentOnMove(hitStem, snapped)
                                    currentOnStrokePoint(hitStem, snapped)
                                } else {
                                    currentOnStrokePoint(hitStem, startPt)
                                }
                            } else {
                                currentOnStrokePoint(hitStem, startPt)
                            }
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                if (pressed.size >= 2) {
                                    val centroid = pressed.fold(Offset.Zero) { sum, c -> sum + c.position } / pressed.size.toFloat()
                                    if (!lifting) {
                                        lifting = true
                                        lastCentroid = centroid
                                        val base = currentPositions[liftedStem] ?: StemSpatialPoint()
                                        liftBasePoint = base
                                        liftRoomY = stemElevToRoomY(base.y)
                                    }
                                    liftBasePoint?.let { base ->
                                        val pxPerUnit = view.heightPixels(base.x, liftRoomY, base.z)
                                        liftRoomY = (liftRoomY - (centroid.y - lastCentroid.y) / pxPerUnit)
                                            .coerceIn(ListenerRoomY, 1f)
                                        val newElev = roomYToStemElev(liftRoomY)
                                        val moved = StemSpatialPoint(x = base.x, y = newElev, z = base.z)
                                        currentOnMove(liftedStem, moved)
                                        if (strokeStarted && hitStem != null) {
                                            currentOnStrokePoint(hitStem, moved)
                                        }
                                    }
                                    lastCentroid = centroid
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                if (lifting) {
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                val change = pressed.first()
                                if (!dragging && (recordingNow || (change.position - down.position).getDistance() > viewConfiguration.touchSlop * 0.4f)) {
                                    dragging = true
                                }
                                if (!dragging) {
                                    if (hitStem != null) change.consume()
                                    continue
                                }

                                if (hitStem != null) {
                                    val pt = currentPositions[hitStem] ?: StemSpatialPoint()
                                    if (axisModeNow == StemDragAxisMode.VERTICAL_Y) {
                                        val base = verticalBasePoint ?: pt.also {
                                            verticalBasePoint = it
                                            verticalRoomY = stemElevToRoomY(it.y)
                                        }
                                        val pxPerUnit = view.heightPixels(base.x, verticalRoomY, base.z)
                                        val dyPx = change.position.y - lastSinglePos.y
                                        val dxPx = change.position.x - lastSinglePos.x
                                        verticalRoomY = (verticalRoomY - dyPx / pxPerUnit).coerceIn(ListenerRoomY, 1f)
                                        val nextX = (base.x + dxPx / (size.width * 0.45f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                                        val moved = StemSpatialPoint(
                                            x = nextX,
                                            y = roomYToStemElev(verticalRoomY),
                                            z = base.z
                                        )
                                        verticalBasePoint = moved
                                        lastSinglePos = change.position
                                        currentOnMove(hitStem, moved)
                                        if (strokeStarted) currentOnStrokePoint(hitStem, moved)
                                    } else {
                                        val roomY = stemElevToRoomY(pt.y)
                                        val nowXZ = view.onLevel(change.position, roomY)
                                        if (nowXZ != null) {
                                            val off = grabOffset ?: (
                                                view.onLevel(down.position, roomY)?.let {
                                                    (pt.x - it.first) to (pt.z - it.second)
                                                } ?: (0f to 0f)
                                                ).also { grabOffset = it }
                                            val moved = StemSpatialPoint(
                                                x = (nowXZ.first + off.first).coerceIn(-1f, 1f),
                                                y = pt.y,
                                                z = (nowXZ.second + off.second).coerceIn(-1f, 1f)
                                            )
                                            currentOnMove(hitStem, moved)
                                            if (strokeStarted) currentOnStrokePoint(hitStem, moved)
                                        }
                                        lastSinglePos = change.position
                                    }
                                    change.consume()
                                } else {
                                    val delta = change.positionChange()
                                    yaw = (yaw - delta.x * 0.35f).let {
                                        when {
                                            it > 180f -> it - 360f
                                            it < -180f -> it + 360f
                                            else -> it
                                        }
                                    }
                                    pitch = (pitch + delta.y * 0.3f).coerceIn(6f, 86f)
                                    isTopDown = pitch >= 72f
                                    change.consume()
                                }
                            }
                        } finally {
                            if (strokeStarted && hitStem != null) {
                                currentOnStrokeEnd(hitStem)
                            }
                        }

                        if (!dragging && !lifting && hitStem == null) {
                            if (down.uptimeMillis - lastTap < 320L) {
                                yaw = StemDefaultCameraYaw
                                pitch = StemDefaultCameraPitch
                                isTopDown = false
                            }
                            lastTap = down.uptimeMillis
                        }
                    }
                }
        ) {
            val view = StemRoomView(size, yaw, pitch)
            frame.view = view
            val on = if (config.enabled) 1f else 0.35f

            drawStemRoomBox(view, axisLabels, on)

            val selPt = activePositions[selectedStem]
            if (selPt != null) {
                drawStemGuides(view, selPt.x, selPt.z, Color(selectedStem.accentHex))
            }

            if (config.mode == StemSpatialMotionMode.MANUAL_3D) {
                for (stem in StemType.ORDERED) {
                    val g = config.recordedGestureFor(stem) ?: continue
                    if (isRecordingPath && stem == selectedStem) continue
                    val muted = mixState.effectiveGain(stem) <= 0.01f
                    drawRecordedTrail(
                        view = view,
                        points = g.keyframes.map { StemSpatialPoint(it.x, it.y, it.z) },
                        color = Color(stem.accentHex),
                        selected = stem == selectedStem,
                        alpha = (if (muted) 0.25f else 1f) * on,
                        liveRecording = false
                    )
                }
                if (isRecordingPath && liveRecordingPoints.size >= 2) {
                    drawRecordedTrail(
                        view = view,
                        points = liveRecordingPoints,
                        color = Color(0xFFEF4444),
                        selected = true,
                        alpha = 1f,
                        liveRecording = true
                    )
                }
            }

            drawListenerFacing(view, on)

            val headDepth = view.project(0f, ListenerRoomY, 0f).depth
            val orderedStems = StemType.ORDERED
                .map { stem ->
                    val pt = activePositions[stem] ?: StemSpatialPoint()
                    val roomY = stemElevToRoomY(pt.y)
                    Triple(stem, pt, view.project(pt.x, roomY, pt.z))
                }
                .sortedByDescending { it.third.depth }

            var headDrawn = false
            for ((stem, pt, proj) in orderedStems) {
                if (!headDrawn && proj.depth < headDepth) {
                    drawListenerHead(view, on)
                    headDrawn = true
                }
                val muted = mixState.effectiveGain(stem) <= 0.01f
                drawStemOrb(
                    view = view,
                    stem = stem,
                    pt = pt,
                    projected = proj,
                    label = stemLabels[stem],
                    selected = stem == selectedStem,
                    muted = muted,
                    on = on
                )
            }
            if (!headDrawn) drawListenerHead(view, on)
        }

        Surface(
            shape = themeShape(10.dp),
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(themeCircleOrSquare())
                        .background(if (isRecordingPath) Color(0xFFEF4444) else activeStemAccent)
                )
                Text(
                    text = if (isRecordingPath) {
                        "REC \u2022 Draw ${stemDisplayName(selectedStem)} (${dragAxisMode.label})"
                    } else {
                        val suffix = if (config.recordedGestureFor(selectedStem) != null) " \u2022 Auto" else ""
                        "${stemDisplayName(selectedStem)} \u2022 ${activeStemPoint.describeLocation()}$suffix"
                    },
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            horizontalAlignment = Alignment.End
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(themeCircleOrSquare())
                    .background(Color.White.copy(alpha = 0.10f))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        yaw = StemDefaultCameraYaw
                        pitch = StemDefaultCameraPitch
                        isTopDown = false
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResetAll()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset 3D room & stem positions",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .clip(themeShape(10.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        if (isTopDown) {
                            yaw = StemDefaultCameraYaw
                            pitch = StemDefaultCameraPitch
                            isTopDown = false
                        } else {
                            yaw = StemTopDownCameraYaw
                            pitch = StemTopDownCameraPitch
                            isTopDown = true
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isTopDown) "3D" else "Top",
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        Text(
            text = if (isRecordingPath) {
                "Drag with mouse/finger to teach ${stemDisplayName(selectedStem)} motion \u2022 release to save & loop"
            } else {
                "Drag any stem orb to move sound \u2022 drag room to turn"
            },
            fontFamily = InterFontFamily,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = LabColors.Faint,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

private fun DrawScope.drawStemRoomBox(
    view: StemRoomView,
    axisLabels: Map<String, TextLayoutResult>,
    on: Float
) {
    val grid = LabColors.Primary.copy(alpha = 0.04f + 0.03f * on)
    for (i in 0..4) {
        val t = -1f + i * 0.5f
        drawLine(grid, view.project(t, 0f, -1f).point, view.project(t, 0f, 1f).point, 1.dp.toPx())
        drawLine(grid, view.project(-1f, 0f, t).point, view.project(1f, 0f, t).point, 1.dp.toPx())
    }
    val corners = Array(8) { i ->
        view.project(
            if (i and 1 == 0) -1f else 1f,
            if (i and 4 == 0) 0f else 1f,
            if (i and 2 == 0) -1f else 1f
        )
    }
    val farthest = corners.maxOf { it.depth }
    for ((a, b) in RoomBoxEdges) {
        val back = corners[a].depth == farthest || corners[b].depth == farthest
        val alpha = (if (back) 0.17f else 0.34f) * (0.6f + 0.4f * on)
        drawLine(
            color = LabColors.Primary.copy(alpha = alpha),
            start = corners[a].point,
            end = corners[b].point,
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    val labelColor = LabColors.Primary.copy(alpha = 0.38f)
    fun drawAxis(key: String, x: Float, z: Float) {
        val layout = axisLabels[key] ?: return
        val p = view.project(x, 0f, z).point
        drawText(
            textLayoutResult = layout,
            color = labelColor,
            topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f)
        )
    }
    drawAxis("FRONT", 0f, 0.90f)
    drawAxis("BACK", 0f, -0.90f)
    drawAxis("L", -0.90f, 0f)
    drawAxis("R", 0.90f, 0f)
}

private fun DrawScope.drawStemGuides(view: StemRoomView, x: Float, z: Float, color: Color) {
    val line = color.copy(alpha = 0.28f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    drawLine(line, view.project(-1f, 0f, z).point, view.project(1f, 0f, z).point, 1.dp.toPx(), pathEffect = dash)
    drawLine(line, view.project(x, 0f, -1f).point, view.project(x, 0f, 1f).point, 1.dp.toPx(), pathEffect = dash)
}

private fun DrawScope.drawListenerFacing(view: StemRoomView, on: Float) {
    val reach = 0.58f
    val path = Path()
    val start = view.project(0f, 0f, 0f).point
    path.moveTo(start.x, start.y)
    for (step in -4..4) {
        val angle = Math.toRadians(step * 6.0)
        val wx = sin(angle).toFloat() * reach
        val wz = cos(angle).toFloat() * reach
        val p = view.projectWorld(wx, view.worldY(0f), wz).point
        path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(
        path = path,
        brush = Brush.radialGradient(
            listOf(LabColors.Primary.copy(alpha = 0.14f * (0.5f + 0.5f * on)), Color.Transparent),
            center = start,
            radius = view.pixels(view.project(0f, 0f, 0f), reach) + 1f
        )
    )
}

private fun DrawScope.drawDropStem(view: StemRoomView, x: Float, roomY: Float, z: Float, color: Color, alpha: Float) {
    val top = view.project(x, roomY, z)
    val floor = view.project(x, 0f, z)
    val rx = 8.dp.toPx() * floor.scale
    val ry = rx * (0.22f + 0.68f * view.floorSquash)
    drawOval(
        color = color.copy(alpha = 0.22f * alpha),
        topLeft = Offset(floor.point.x - rx, floor.point.y - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    drawLine(
        color = color.copy(alpha = 0.36f * alpha),
        start = floor.point,
        end = top.point,
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
    )
}

private fun DrawScope.drawStemOrb(
    view: StemRoomView,
    stem: StemType,
    pt: StemSpatialPoint,
    projected: StemProjected,
    label: TextLayoutResult?,
    selected: Boolean,
    muted: Boolean,
    on: Float
) {
    val color = Color(stem.accentHex)
    val alpha = (if (muted) 0.30f else 1f) * (0.55f + 0.45f * on)
    val roomY = stemElevToRoomY(pt.y)
    drawDropStem(view, pt.x, roomY, pt.z, color, alpha)

    val elevBoost = pt.y.coerceIn(0f, 1f)
    val r = (7.2f + elevBoost * 1.8f).dp.toPx() * projected.scale
    val glow = r * (2.5f + elevBoost * 0.9f)

    drawCircle(
        brush = Brush.radialGradient(
            listOf(color.copy(alpha = (0.44f + elevBoost * 0.16f) * alpha), Color.Transparent),
            center = projected.point,
            radius = glow
        ),
        radius = glow,
        center = projected.point
    )

    if (stem == StemType.BASS) {
        drawRoundRect(
            color = color.copy(alpha = alpha),
            topLeft = Offset(projected.point.x - r, projected.point.y - r),
            size = Size(r * 2f, r * 2f),
            cornerRadius = CornerRadius(r * 0.42f)
        )
    } else {
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = r,
            center = projected.point
        )
    }

    drawCircle(
        color = Color.White.copy(alpha = 0.55f * alpha),
        radius = r * 0.30f,
        center = projected.point + Offset(-r * 0.30f, -r * 0.30f)
    )

    if (selected) {
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = r + 4.dp.toPx(),
            center = projected.point,
            style = Stroke(width = 1.6.dp.toPx())
        )
    }

    if (label != null) {
        drawText(
            textLayoutResult = label,
            color = LabColors.Primary.copy(alpha = (if (selected) 0.98f else 0.82f) * alpha),
            topLeft = Offset(
                projected.point.x - label.size.width / 2f,
                projected.point.y + r + 5.dp.toPx()
            )
        )
    }
}

private class StemHeadPart(val point: Offset, val depth: Float, val radius: Float, val color: Color)

private fun DrawScope.drawListenerHead(view: StemRoomView, on: Float) {
    val alpha = 0.72f + 0.28f * on
    drawDropStem(view, 0f, ListenerRoomY, 0f, LabColors.Primary, alpha)
    val cx = view.worldX(0f)
    val cy = view.worldY(ListenerRoomY)
    val cz = view.worldZ(0f)
    val center = view.projectWorld(cx, cy, cz)
    val radius = max(view.pixels(center, StemHeadSize), 9.dp.toPx())

    fun part(forward: Float, right: Float, up: Float, partRadius: Float, color: Color): StemHeadPart {
        val p = view.projectWorld(
            cx + right * StemHeadSize,
            cy + up * StemHeadSize,
            cz + forward * StemHeadSize
        )
        return StemHeadPart(p.point, p.depth, radius * partRadius, color)
    }

    val cup = Color(0xFFE5E5EA).copy(alpha = alpha)
    val parts = listOf(
        part(0f, -1.02f, 0f, 0.36f, cup),
        part(0f, 1.02f, 0f, 0.36f, cup),
        part(1.02f, 0f, -0.05f, 0.20f, Color(0xFFF2C6B4).copy(alpha = alpha)),
        part(0.86f, -0.36f, 0.22f, 0.09f, Color(0xFF1C1C1E)),
        part(0.86f, 0.36f, 0.22f, 0.09f, Color(0xFF1C1C1E))
    )
    val (behind, front) = parts.partition { it.depth > center.depth }
    behind.forEach { drawCircle(it.color, it.radius, it.point) }
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFFF7F7F9).copy(alpha = alpha), Color(0xFF8E8E96).copy(alpha = alpha)),
            center = center.point + Offset(-radius * 0.35f, -radius * 0.40f),
            radius = radius * 1.7f
        ),
        radius = radius,
        center = center.point
    )
    front.forEach { drawCircle(it.color, it.radius, it.point) }

    val left = part(0f, -1.02f, 0.25f, 0f, cup).point
    val right = part(0f, 1.02f, 0.25f, 0f, cup).point
    val top = part(0f, 0f, 1.25f, 0f, cup).point
    val control = top * 2f - (left + right) / 2f
    drawPath(
        path = Path().apply {
            moveTo(left.x, left.y)
            quadraticTo(control.x, control.y, right.x, right.y)
        },
        color = LabColors.Primary.copy(alpha = 0.90f * alpha),
        style = Stroke(width = max(1.5.dp.toPx(), radius * 0.16f), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawRecordedTrail(
    view: StemRoomView,
    points: List<StemSpatialPoint>,
    color: Color,
    selected: Boolean,
    alpha: Float,
    liveRecording: Boolean
) {
    if (points.size < 2) return
    val step = max(1, points.size / 96)
    val path = Path()
    var firstProj: Offset? = null
    var lastProj: Offset? = null
    var i = 0
    while (i < points.size) {
        val pt = points[i]
        val p = view.project(pt.x, stemElevToRoomY(pt.y), pt.z).point
        if (firstProj == null) {
            path.moveTo(p.x, p.y)
            firstProj = p
        } else {
            path.lineTo(p.x, p.y)
        }
        lastProj = p
        i += step
    }
    val tail = points.last()
    val tailProj = view.project(tail.x, stemElevToRoomY(tail.y), tail.z).point
    path.lineTo(tailProj.x, tailProj.y)
    lastProj = tailProj

    val strokeWidth = (if (liveRecording) 3.0f else if (selected) 2.2f else 1.4f).dp.toPx()
    val lineAlpha = (if (liveRecording) 0.92f else if (selected) 0.72f else 0.34f) * alpha
    drawPath(
        path = path,
        color = color.copy(alpha = lineAlpha),
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = if (liveRecording) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        )
    )
    firstProj?.let {
        drawCircle(color = color.copy(alpha = lineAlpha), radius = 3.2.dp.toPx(), center = it)
    }
    lastProj?.let {
        drawCircle(color = Color.White.copy(alpha = lineAlpha * 0.9f), radius = 2.6.dp.toPx(), center = it)
    }
}

package com.example.myplayer.ui.myplayer.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.example.myplayer.myplayerfx.stage.StageSettings
import com.example.myplayer.myplayerfx.stage.StageSource
import com.example.myplayer.ui.myplayer.audiolab.EffectCard
import com.example.myplayer.ui.myplayer.audiolab.LabTextAction
import com.example.myplayer.ui.myplayer.audiolab.LabToggleRow
import com.example.myplayer.ui.myplayer.audiolab.PictureCanvas
import kotlin.math.min
import kotlin.math.sin

@Composable
fun StageCard(
    stage: StageSettings,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    EffectCard(
        picture = { Box(Modifier.fillMaxSize().clickable(onClick = onOpen)) { StagePicture(stage) } },
        header = {
            LabToggleRow(
                title = "3D Sims",
                subtitle = "Place the instruments around you in a virtual room",
                checked = stage.enabled,
                onCheckedChange = onToggle,
            )
        },
        expanded = false,
        options = {},
        footer = {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                LabTextAction("Open the room", Icons.AutoMirrored.Filled.ArrowForward, onClick = onOpen)
            }
        },
    )
}

@Composable
private fun StagePicture(settings: StageSettings) {
    val on by animateFloatAsState(if (settings.enabled) 1f else 0f, tween(400), label = "stageCardOn")
    PictureCanvas { t, clock ->
        // A slow sway rather than a spin, so it still reads as the same room.
        val yaw = DefaultCameraYaw + sin(t * 0.35f) * 22f * (0.4f + 0.6f * on)
        val view = StageView(size, settings.box, yaw, DefaultCameraPitch + 6f)
        val level = min(1f, clock.level.level * 2.2f) * on
        val soloing = settings.objects.any { it.solo && !it.muted }
        val box = settings.box
        val marks = settings.objects.map { o ->
            StageMark(
                key = o.id,
                source = o.source,
                x = o.x,
                y = o.y,
                z = o.z,
                label = null,
                level = level,
                quiet = o.muted || (soloing && !o.solo),
                spread = if (o.source == StageSource.Ambience) o.width * min(3f, box.width * 0.35f) / (box.width / 2) else 0f,
            )
        }
        drawStage(view, marks, settings.listener, selected = null, on = on, compact = true)
    }
}

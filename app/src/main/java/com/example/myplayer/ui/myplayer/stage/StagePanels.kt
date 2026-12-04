package com.example.myplayer.ui.myplayer.stage

import androidx.compose.ui.graphics.RectangleShape
import com.example.myplayer.ui.theme.CrimsonDayBg
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDayMuted
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.CrimsonDaySurfaceHigh
import com.example.myplayer.ui.theme.CrimsonDaySurfaceLow
import com.example.myplayer.ui.theme.CrimsonGold
import com.example.myplayer.ui.theme.CrimsonHeroRed
import com.example.myplayer.ui.theme.CrimsonRoyalBlue
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.brutalistShadow
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.stage.StageBox
import com.example.myplayer.myplayerfx.stage.StageListener
import com.example.myplayer.myplayerfx.stage.StageObject
import com.example.myplayer.myplayerfx.stage.StageSettings
import com.example.myplayer.myplayerfx.stage.StageSource
import com.example.myplayer.ui.myplayer.audiolab.LabCard
import com.example.myplayer.ui.myplayer.audiolab.LabChip
import com.example.myplayer.ui.myplayer.audiolab.LabChips
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.myplayer.audiolab.LabPanel
import com.example.myplayer.ui.myplayer.audiolab.LabSlider
import com.example.myplayer.ui.myplayer.audiolab.LabTextAction
import com.example.myplayer.ui.myplayer.audiolab.LabToggleRow
import com.example.myplayer.ui.theme.InterFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

private const val YouKey = "you"

@Composable
internal fun StageControlsCard(
    stage: State<StageSettings>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
) {
    val enabled by remember { derivedStateOf { stage.value.enabled } }
    LabCard(padding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                LabToggleRow(
                    title = "3D Sims",
                    subtitle = "Vocals, bass and the rest of the mix, each where you put it. Best on headphones.",
                    checked = enabled,
                    onCheckedChange = { on -> onUpdateStage { it.copy(enabled = on) } },
                )
            }
            IconButton(
                onClick = {
                    onUpdateStage { s ->
                        StageSettings(enabled = s.enabled, outputKinds = s.outputKinds)
                    }
                    onSelect(com.example.myplayer.myplayerfx.stage.StagePresets.Default.objects.firstOrNull()?.id)
                },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset 3D Sims",
                    tint = LabColors.Secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        SourceChips(stage, selected, onSelect)
        Spacer(Modifier.height(10.dp))
        if (selected == ListenerKey) ListenerControls(stage, onUpdateStage)
        else if (selected != null) ObjectControls(stage, selected, onUpdateStage)
    }
}

@Composable
private fun SourceChips(stage: State<StageSettings>, selected: Int?, onSelect: (Int?) -> Unit) {
    val objects by remember { derivedStateOf { stage.value.objects.map { it.id to it.source } } }
    val labels = labelsOf(objects)
    val chips = objects.map { (id, source) -> LabChip(id.toString(), labels.getValue(id), sourceColor(source)) } +
        LabChip(YouKey, "You", LabColors.Primary)
    LabChips(
        chips = chips,
        selectedKey = when (selected) {
            null -> null
            ListenerKey -> YouKey
            else -> selected.toString()
        },
        onSelect = { key -> onSelect(if (key == YouKey) ListenerKey else key.toIntOrNull()) },
    )
}

@Composable
private fun ObjectControls(
    stage: State<StageSettings>,
    id: Int,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
) {
    val target by remember(id) { derivedStateOf { stage.value.objects.firstOrNull { it.id == id } } }
    val box by remember { derivedStateOf { stage.value.box } }
    val removable by remember(id) {
        derivedStateOf { target?.let { t -> stage.value.objects.count { it.source == t.source } > 1 } == true }
    }
    val o = target ?: return
    fun change(transform: (StageObject) -> StageObject) {
        onUpdateStage { s -> s.copy(objects = s.objects.map { if (it.id == id) transform(it) else it }, presetId = null) }
    }

    LabPanel {
        LabSlider("Left to right", sideText(o.x, box), o.x, { v -> change { it.copy(x = v) } }, -1f..1f)
        LabSlider("Height", heightText(o.y, box), o.y, { v -> change { it.copy(y = v) } }, 0f..1f)
        LabSlider("Back to front", depthText(o.z, box), o.z, { v -> change { it.copy(z = v) } }, -1f..1f)
        LabSlider(
            "Level",
            dbText(o.levelDb),
            o.levelDb,
            { v -> change { it.copy(levelDb = (v * 2).roundToInt() / 2f) } },
            -24f..6f,
        )
        if (o.source == StageSource.Ambience) {
            LabSlider("Width", stagePct(o.width), o.width, { v -> change { it.copy(width = v) } }, 0f..1f)
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StagePill("Mute", o.muted) { change { it.copy(muted = !it.muted) } }
        StagePill("Solo", o.solo) { change { it.copy(solo = !it.solo) } }
        Spacer(Modifier.weight(1f))
        if (removable) {
            LabTextAction("Remove", Icons.Default.Delete) {
                onUpdateStage { s ->
                    val existing = s.objects.firstOrNull { it.id == id } ?: return@onUpdateStage s
                    if (s.objects.count { it.source == existing.source } <= 1) s
                    else s.copy(objects = s.objects - existing, presetId = null)
                }
            }
        }
    }
}

@Composable
private fun ListenerControls(
    stage: State<StageSettings>,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
) {
    val listener by remember { derivedStateOf { stage.value.listener } }
    val box by remember { derivedStateOf { stage.value.box } }
    fun change(transform: (StageListener) -> StageListener) {
        onUpdateStage { s -> s.copy(listener = transform(s.listener), presetId = null) }
    }

    LabPanel {
        LabSlider("Left to right", sideText(listener.x, box), listener.x, { v -> change { it.copy(x = v) } }, -1f..1f)
        LabSlider("Height", heightText(listener.y, box), listener.y, { v -> change { it.copy(y = v) } }, 0f..1f)
        LabSlider("Back to front", depthText(listener.z, box), listener.z, { v -> change { it.copy(z = v) } }, -1f..1f)
        LabSlider(
            "Facing",
            facingText(listener.yaw),
            listener.yaw,
            { v -> change { it.copy(yaw = v.roundToInt().toFloat()) } },
            -180f..180f,
        )
    }
}

/** A small on/off pill, white while on, like the chips. */
@Composable
internal fun StagePill(label: String, on: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(if (on) LabColors.Primary else LabColors.Chip, tween(180), label = "pillBg")
    val foreground by animateColorAsState(if (on) Color.Black else LabColors.Primary, tween(180), label = "pillFg")
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(themeShape(17.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = foreground)
    }
}

private fun meters(value: Float) = String.format("%.1f", value)

private fun sideText(x: Float, box: StageBox): String {
    val m = x * box.width / 2
    return when {
        abs(m) < 0.05f -> "Middle"
        m < 0 -> "${meters(-m)} m left"
        else -> "${meters(m)} m right"
    }
}

private fun heightText(y: Float, box: StageBox): String = "${meters(y * box.height)} m up"

private fun depthText(z: Float, box: StageBox): String {
    val m = z * box.depth / 2
    return when {
        abs(m) < 0.05f -> "Middle"
        m < 0 -> "${meters(-m)} m to the back"
        else -> "${meters(m)} m to the front"
    }
}

private fun facingText(yaw: Float): String {
    val degrees = yaw.roundToInt()
    return when {
        degrees == 0 -> "Straight ahead"
        degrees < 0 -> "${-degrees}° left"
        else -> "${degrees}° right"
    }
}

internal fun stagePct(v: Float): String = "${(v * 100).roundToInt()}%"

internal fun dbText(db: Float): String = (if (db > 0) "+" else if (db < 0) "−" else "") + String.format("%.1f dB", abs(db))
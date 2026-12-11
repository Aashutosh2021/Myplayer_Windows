package com.example.myplayer.ui.myplayer.stage

import com.example.myplayer.ui.theme.*

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.stage.OutputKind
import com.example.myplayer.myplayerfx.stage.StageNative
import com.example.myplayer.myplayerfx.stage.StageObject
import com.example.myplayer.myplayerfx.stage.StageOutput
import com.example.myplayer.myplayerfx.stage.StagePresets
import com.example.myplayer.myplayerfx.stage.StageSettings
import com.example.myplayer.myplayerfx.stage.StageSource
import com.example.myplayer.myplayerfx.stage.StageSpeakers
import com.example.myplayer.myplayerfx.stage.StageWalls
import com.example.myplayer.ui.myplayer.audiolab.AudioLabPage
import com.example.myplayer.ui.myplayer.audiolab.LabCard
import com.example.myplayer.ui.myplayer.audiolab.LabChip
import com.example.myplayer.ui.myplayer.audiolab.LabChips
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.myplayer.audiolab.LabPanel
import com.example.myplayer.ui.myplayer.audiolab.LabSegmented
import com.example.myplayer.ui.myplayer.audiolab.LabSlider
import com.example.myplayer.ui.myplayer.audiolab.LabTextAction
import com.example.myplayer.ui.myplayer.audiolab.LabTitle
import com.example.myplayer.ui.theme.InterFontFamily
import kotlin.math.roundToInt

@Composable
fun StageScreen(
    stage: StageSettings,
    stageLevels: FloatArray,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
    onBack: () -> Unit,
    isPlaying: () -> Boolean = { true },
) {
    val stageState = rememberUpdatedState(stage)
    var showAddSheet by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<Int?>(stage.objects.firstOrNull()?.id) }
    // A removed sub can't stay picked; derived, so dragging a dot doesn't recompose the whole page.
    val shownSelection by remember {
        derivedStateOf { selected?.takeIf { it == ListenerKey || stageState.value.objects.any { o -> o.id == it } } }
    }

    AudioLabPage(
        title = LabTitle(
            "3D",
            "Sims",
            firstSize = 40.sp,
            secondSize = 84.sp,
            firstDim = true,
        ),
        onBack = onBack,
    ) {
        StageRoom(
            stage = stageState,
            selected = shownSelection,
            onSelect = { selected = it },
            onMove = { key, spot ->
                if (key == ListenerKey) {
                    onUpdateStage { s ->
                        s.copy(listener = s.listener.copy(x = spot.x, y = spot.y, z = spot.z), presetId = null)
                    }
                } else {
                    onUpdateStage { s ->
                        s.copy(
                            objects = s.objects.map { if (it.id == key) it.copy(x = spot.x, y = spot.y, z = spot.z) else it },
                            presetId = null,
                        )
                    }
                }
            },
            levels = stageLevels,
            isPlaying = isPlaying,
            onAdd = { showAddSheet = true },
            onReset = {
                onUpdateStage { s ->
                    StageSettings(enabled = s.enabled, outputKinds = s.outputKinds)
                }
                selected = StagePresets.Default.objects.firstOrNull()?.id
            },
        )
        Spacer(Modifier.height(14.dp))
        StageControlsCard(stageState, shownSelection, { selected = it }, onUpdateStage)
        Spacer(Modifier.height(14.dp))
        PresetsCard(stageState, onUpdateStage)
        Spacer(Modifier.height(14.dp))
        RoomCard(stageState, onUpdateStage)
        Spacer(Modifier.height(14.dp))
        OutputCard(stageState, onUpdateStage)
        Spacer(Modifier.height(14.dp))
        Footnote("Surround and Atmos songs use their own channels as the sounds, from the next song.")
        Footnote("Ear measurements from the MIT Media Lab KEMAR set by Bill Gardner and Keith Martin.")
    }

    if (showAddSheet) {
        StageAddSheet(
            stage = stageState.value,
            onDismiss = { showAddSheet = false },
            onPick = { source ->
                if (stageState.value.objects.count { it.source == source } < StageNative.Copies) {
                    val newId = (stageState.value.objects.maxOfOrNull { it.id } ?: -1) + 1
                    onUpdateStage { s ->
                        val same = s.objects.filter { it.source == source }
                        if (same.size >= StageNative.Copies) return@onUpdateStage s
                        val last = same.lastOrNull()
                        val id = (s.objects.maxOfOrNull { it.id } ?: -1) + 1
                        val x = last?.let { if (it.x > 0.5f) it.x - 0.4f else it.x + 0.4f } ?: 0f
                        val copy = last?.copy(id = id, x = x, solo = false)
                            ?: StageObject(id, source, x, if (source == StageSource.Sub) 0.05f else 0.4f, 0.5f)
                        s.copy(objects = s.objects + copy, presetId = null)
                    }
                    selected = newId
                }
            },
        )
    }
}

@Composable
private fun PresetsCard(
    stage: State<StageSettings>,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
) {
    val presetId by remember { derivedStateOf { stage.value.presetId } }
    LabCard(padding = 14.dp) {
        StageSectionLabel("Rooms", Modifier.padding(horizontal = 6.dp))
        LabChips(
            chips = StagePresets.All.map { LabChip(it.id, it.name) },
            selectedKey = presetId,
            onSelect = { id ->
                val preset = StagePresets.All.firstOrNull { it.id == id } ?: return@LabChips
                onUpdateStage { StagePresets.apply(it, preset) }
            },
        )
    }
}

@Composable
private fun RoomCard(
    stage: State<StageSettings>,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
) {
    val room by remember { derivedStateOf { RoomLook(stage.value) } }
    LabCard(padding = 14.dp) {
        StageSectionLabel("Room", Modifier.padding(horizontal = 6.dp))
        LabSegmented(
            options = listOf("Soft", "Wood", "Concrete"),
            selectedIndex = room.walls.ordinal,
            onSelect = { i -> onUpdateStage { it.copy(walls = StageWalls.entries[i], presetId = null) } },
            height = 42.dp,
        )
        Spacer(Modifier.height(10.dp))
        LabPanel {
            LabSlider(
                "Size",
                "${room.width.roundToInt()} × ${room.depth.roundToInt()} m",
                room.size,
                { v -> onUpdateStage { it.copy(roomSize = v, presetId = null) } },
                0f..1f,
            )
            LabSlider(
                "Room sound",
                stagePct(room.amount),
                room.amount,
                { v -> onUpdateStage { it.copy(roomAmount = v, presetId = null) } },
                0f..1f,
            )
            LabSlider(
                "Output level",
                dbText(room.level),
                room.level,
                { v -> onUpdateStage { it.copy(levelDb = (v * 2).roundToInt() / 2f) } },
                -12f..6f,
            )
        }
    }
}

// Only what the room card shows, so moving a dot doesn't redraw it.
private data class RoomLook(val size: Float, val width: Float, val depth: Float, val walls: StageWalls, val amount: Float, val level: Float) {
    constructor(s: StageSettings) : this(s.roomSize, s.box.width, s.box.depth, s.walls, s.roomAmount, s.levelDb)
}

@Composable
private fun OutputCard(
    stage: State<StageSettings>,
    onUpdateStage: ((StageSettings) -> StageSettings) -> Unit,
) {
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    var activeOutput by remember { mutableStateOf(StageOutput.detect(context)) }
    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            activeOutput = StageOutput.detect(context)
        }
    }
    val kinds by remember { derivedStateOf { stage.value.outputKinds } }
    val onSpeakers by remember { derivedStateOf { stage.value.onSpeakers } }
    val chosen = kinds[activeOutput.key]
    val speaker = chosen ?: activeOutput.guessedSpeaker

    LabCard(padding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Playing on", fontFamily = InterFontFamily, fontSize = 12.sp, color = LabColors.Secondary)
                Text(outputName(activeOutput), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = LabColors.Primary)
            }
            if (!speaker) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Headphones,
                    contentDescription = "Headphones",
                    tint = LabColors.Secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = { activeOutput = StageOutput.detect(context) },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh audio output",
                    tint = LabColors.Secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LabSegmented(
            options = listOf("Headphones", "Speaker"),
            selectedIndex = if (speaker) 1 else 0,
            onSelect = { i ->
                val isSpeaker = i == 1
                onUpdateStage { s -> s.copy(outputKinds = s.outputKinds + (activeOutput.key to isSpeaker)) }
            },
            height = 42.dp,
        )
        if (chosen == null) {
            Footnote("MyPlayer guessed this from the device. Wrong? Pick the right one.")
        } else {
            Footnote("You picked this for this device.")
            LabTextAction("Let MyPlayer guess") {
                onUpdateStage { s -> s.copy(outputKinds = s.outputKinds - activeOutput.key) }
            }
        }
        Spacer(Modifier.height(14.dp))
        StageSectionLabel("On speakers", Modifier.padding(horizontal = 6.dp))
        LabSegmented(
            options = listOf("Off", "Plain stereo", "Keep 3D"),
            selectedIndex = onSpeakers.ordinal,
            onSelect = { i -> onUpdateStage { it.copy(onSpeakers = StageSpeakers.entries[i]) } },
            height = 42.dp,
        )
        Footnote("3D sound is made for two ears. On a speaker, plain stereo keeps your layout as left and right, and the room stays.")
    }
}

private fun outputName(output: StageOutput): String = output.name.ifBlank {
    when (output.kind) {
        OutputKind.PHONE -> "Speaker"
        OutputKind.WIRED -> "Wired headphones"
        OutputKind.USB_DAC -> "USB audio"
        OutputKind.BLUETOOTH -> "Bluetooth"
        OutputKind.HDMI -> "TV or HDMI"
    }
}

@Composable
private fun StageSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 1.4.sp,
        color = LabColors.Secondary,
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun Footnote(text: String) {
    Text(
        text,
        fontFamily = InterFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = LabColors.Secondary,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
    )
}

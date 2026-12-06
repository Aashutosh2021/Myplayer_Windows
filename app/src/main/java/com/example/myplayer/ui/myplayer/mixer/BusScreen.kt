// BusScreen.kt
// One channel's effects chain and channel settings, reused both as its own page and as the right pane on desktop/tablets.

package com.example.myplayer.ui.myplayer.mixer
import com.example.myplayer.ui.theme.themeShape
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.brutalistShadow

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.mixer.BusFocus
import com.example.myplayer.myplayerfx.mixer.MixBus
import com.example.myplayer.myplayerfx.mixer.MixerNative
import com.example.myplayer.myplayerfx.mixer.MixerState
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.ui.myplayer.audiolab.LabCard
import com.example.myplayer.ui.myplayer.audiolab.LabChip
import com.example.myplayer.ui.myplayer.audiolab.LabChips
import com.example.myplayer.ui.myplayer.audiolab.LabCollapsible
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.myplayer.audiolab.LabPanel
import com.example.myplayer.ui.myplayer.audiolab.LabSelect
import com.example.myplayer.ui.myplayer.audiolab.LabSlider
import com.example.myplayer.ui.myplayer.audiolab.LabToggleRow
import com.example.myplayer.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlin.math.roundToInt

@Composable
fun BusScreen(
    store: MixerStore,
    busId: Int,
    onOpenLiveprog: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val state = store.state.collectAsState()
    val bus by remember(busId) { derivedStateOf { state.value.bus(busId) } }
    val current = bus
    val label = if (current != null) busLabel(current) else "Channel"

    MixerScaffold(
        title = label,
        backLabel = "Sound Mixer",
        onBack = onBack,
    ) {
        if (current == null) return@MixerScaffold
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 720.dp && !current.isMaster) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.width(300.dp)) {
                        BusSettingsCard(store, state, current, collapsible = false, onRemoved = onBack)
                    }
                    Column(Modifier.weight(1f)) {
                        ChannelEffectsChain(
                            busId = busId,
                            bus = current,
                            state = state,
                            store = store,
                            onOpenLiveprog = onOpenLiveprog,
                            showChannelHeader = false,
                        )
                    }
                }
            } else {
                ChannelDetailPane(
                    busId = busId,
                    bus = current,
                    state = state,
                    store = store,
                    onOpenLiveprog = onOpenLiveprog,
                    showChannelHeader = false,
                    onBusRemoved = onBack,
                )
            }
        }
    }
}

/** Self-contained channel panel used on narrow BusScreen and on the right half of wide MixerScreen. */
@Composable
internal fun ChannelDetailPane(
    busId: Int,
    bus: MixBus,
    state: State<MixerState>,
    store: MixerStore,
    onOpenLiveprog: (Long) -> Unit,
    showChannelHeader: Boolean,
    onBusRemoved: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        ChannelEffectsChain(
            busId = busId,
            bus = bus,
            state = state,
            store = store,
            onOpenLiveprog = onOpenLiveprog,
            showChannelHeader = showChannelHeader,
        )
        if (!bus.isMaster) {
            BusSettingsCard(store, state, bus, collapsible = true, onRemoved = onBusRemoved)
        }
    }
}

@Composable
private fun ChannelEffectsChain(
    busId: Int,
    bus: MixBus,
    state: State<MixerState>,
    store: MixerStore,
    onOpenLiveprog: (Long) -> Unit,
    showChannelHeader: Boolean,
) {
    val accent = busColor(bus)
    val label = busLabel(bus)
    val scope = rememberCoroutineScope()
    val builtins by store.builtins.collectAsState()
    var showAddSheet by rememberSaveable(busId) { mutableStateOf(false) }
    val openScript: () -> Unit = {
        scope.launch(Dispatchers.IO) {
            val dialog = FileDialog(null as Frame?, "Import Liveprog script", FileDialog.LOAD).apply {
                setFilenameFilter { _, filename -> filename.endsWith(".eel", ignoreCase = true) }
                isVisible = true
            }
            val dir = dialog.directory ?: return@launch
            val chosen = dialog.file ?: return@launch
            val script = readScriptFromFile(File(dir, chosen)) ?: return@launch
            withContext(Dispatchers.Main) {
                val kind = store.script(script.first).kind(script.second)
                store.addSlot(busId, kind, script = script.first, scriptName = script.second)
            }
        }
    }
    val slotIds by remember(busId) { derivedStateOf { state.value.bus(busId)?.slots?.map { it.uid }.orEmpty() } }
    LaunchedEffect(store) { store.ensureLoaded() }
    val openAddSheet: () -> Unit = { showAddSheet = true }

    if (showChannelHeader) {
        LabCard(padding = 12.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = label,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = LabColors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                MixerIconAction(
                    text = "Add effect",
                    icon = Icons.Default.Add,
                    enabled = slotIds.size < MixerStore.MaxSlots,
                    onClick = openAddSheet,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    } else {
        MixerSectionLabel("Effects", Modifier.padding(horizontal = 6.dp)) {
            MixerIconAction(
                text = "Add effect",
                icon = Icons.Default.Add,
                enabled = slotIds.size < MixerStore.MaxSlots,
                onClick = openAddSheet,
            )
        }
    }

    if (slotIds.isEmpty()) {
        val emptyShape = themeShape(22.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(emptyShape)
                .background(LabColors.Card)
                .border(1.dp, LabColors.StageLine, emptyShape)
                .clickable(onClick = openAddSheet)
                .padding(vertical = 22.dp, horizontal = 16.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Add effect",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = LabColors.Primary,
            )
        }
        Spacer(Modifier.height(14.dp))
    } else {
        slotIds.forEachIndexed { index, uid ->
            key(uid) {
                SlotCard(
                    uid = uid,
                    state = state,
                    store = store,
                    position = index,
                    count = slotIds.size,
                    accent = accent,
                    onEditScript = { onOpenLiveprog(uid) },
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showAddSheet) {
        AddEffectSheet(
            kinds = builtins.ifEmpty { store.addable() },
            actions = AddEffectActions(
                onPick = { kind -> store.addSlot(busId, kind) },
                onNewScript = {
                    val name = "New script"
                    store.addSlot(
                        busId = busId,
                        kind = store.script(NewScriptTemplate).kind(name),
                        script = NewScriptTemplate,
                        scriptName = name,
                    )?.let(onOpenLiveprog)
                },
                onOpenScript = openScript,
            ),
            onDismiss = { showAddSheet = false },
        )
    }
}

@Composable
private fun BusSettingsCard(
    store: MixerStore,
    state: State<MixerState>,
    bus: MixBus,
    collapsible: Boolean,
    onRemoved: () -> Unit,
) {
    var expanded by rememberSaveable(bus.id, collapsible) { mutableStateOf(!collapsible) }
    var renaming by rememberSaveable(bus.id) { mutableStateOf(false) }
    var confirmingRemove by rememberSaveable(bus.id) { mutableStateOf(false) }
    val focusOptions = BusFocus.entries
    val others by remember(bus.id) { derivedStateOf { state.value.buses.filter { it.id != bus.id } } }
    val focusText = focusLabel(bus.focus)

    LabCard(padding = 14.dp) {
        if (collapsible) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(themeShape(14.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = busColor(bus), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Channel",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = LabColors.Primary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = focusText,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = LabColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = LabColors.Secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            MixerSectionLabel("Channel", Modifier.padding(horizontal = 6.dp))
        }

        LabCollapsible(visible = expanded) {
            if (collapsible) Spacer(Modifier.height(8.dp))
            LabToggleRow(
                title = "Song input",
                subtitle = null,
                checked = bus.songIn,
                onCheckedChange = { store.setSongIn(bus.id, it) },
            )
            Spacer(Modifier.height(8.dp))
            MixerSectionLabel("Focus", Modifier.padding(horizontal = 6.dp))
            LabSelect(
                options = focusOptions.map { focusLabel(it) },
                selectedIndex = focusOptions.indexOf(bus.focus),
                onSelect = { store.setFocus(bus.id, focusOptions[it]) },
                contentDescription = "Focus",
            )
            Spacer(Modifier.height(12.dp))
            MixerSectionLabel("Sends", Modifier.padding(horizontal = 6.dp))
            LabPanel {
                SendSlider(store, bus, MixerNative.Master, "Master")
                for (other in others) {
                    if (!state.value.canSend(bus.id, other.id) && (bus.sends[other.id] ?: 0f) <= 0f) continue
                    SendSlider(store, bus, other.id, busLabel(other))
                }
            }
            Spacer(Modifier.height(12.dp))
            MixerSectionLabel("Color", Modifier.padding(horizontal = 6.dp))
            LabChips(
                chips = (0 until MixerStore.BusColors).map { LabChip(it.toString(), "", dotColor = LabColors.node(it)) },
                selectedKey = bus.color.toString(),
                onSelect = { store.setBusColor(bus.id, it.toInt()) },
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                MixerIconAction(
                    text = "Rename",
                    icon = Icons.Default.Edit,
                    onClick = { renaming = true },
                )
                Spacer(Modifier.weight(1f))
                MixerIconAction(
                    text = "Remove",
                    icon = Icons.Default.Delete,
                    enabled = state.value.buses.size > 1,
                    onClick = { confirmingRemove = true },
                )
            }
        }
    }

    if (renaming) {
        MixerTextFieldDialog(
            title = "Rename",
            initialText = bus.name,
            placeholder = busLabel(bus),
            confirmLabel = "Save",
            onConfirm = { store.renameBus(bus.id, it) },
            onDismiss = { renaming = false },
        )
    }

    if (confirmingRemove) {
        MixerConfirmDialog(
            title = "Remove channel",
            message = "Remove ${busLabel(bus)} and its effects from the mixer?",
            confirmLabel = "Remove",
            onConfirm = {
                store.removeBus(bus.id)
                onRemoved()
            },
            onDismiss = { confirmingRemove = false },
        )
    }
}

@Composable
private fun SendSlider(store: MixerStore, bus: MixBus, to: Int, label: String) {
    val level = bus.sends[to] ?: 0f
    LabSlider(
        label = "To $label",
        valueText = "${(level * 100).roundToInt()}%",
        value = level,
        onValueChange = { store.setSend(bus.id, to, it) },
        valueRange = 0f..1f,
    )
}

/** What a channel is called on its strip and page: its own name, or its number. */
fun busLabel(bus: MixBus): String = when {
    bus.isMaster -> "Master"
    bus.name.isNotBlank() -> bus.name
    else -> "Channel ${bus.id + 1}"
}

fun busColor(bus: MixBus): Color = if (bus.isMaster) MasterColor else LabColors.node(bus.color)

val MasterColor = Color(0xFFF2F2F7)

fun focusLabel(focus: BusFocus): String = when (focus) {
    BusFocus.All -> "Full mix"
    BusFocus.Mid -> "Center (Mid)"
    BusFocus.Side -> "Sides"
    BusFocus.Left -> "Left"
    BusFocus.Right -> "Right"
    BusFocus.Centre -> "Center channel"
    BusFocus.Lfe -> "Subwoofer"
    BusFocus.Rear -> "Rear"
    BusFocus.Surround -> "Surrounds"
    BusFocus.TopFront -> "Top front"
    BusFocus.TopRear -> "Top rear"
}

private const val MaxScriptBytes = 512 * 1024

private fun readScriptFromFile(file: File): Pair<String, String>? = runCatching {
    if (!file.isFile || file.length() > MaxScriptBytes) return@runCatching null
    val text = file.readText()
    if (text.contains('\u0000')) return@runCatching null
    text to file.nameWithoutExtension.ifBlank { "Liveprog" }
}.getOrNull()

// MixerScreen.kt
// The mixer page: dark scaffold, presets, channel strips, loudness and a two-pane tablet studio layout.

package com.example.myplayer.ui.myplayer.mixer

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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.mixer.MixerNative
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.ui.myplayer.audiolab.LabCard
import com.example.myplayer.ui.myplayer.audiolab.LabChip
import com.example.myplayer.ui.myplayer.audiolab.LabChips
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.myplayer.audiolab.LabStage
import com.example.myplayer.ui.myplayer.audiolab.LabTextAction
import com.example.myplayer.ui.myplayer.audiolab.LabToggleRow
import com.example.myplayer.ui.theme.InterFontFamily

@Composable
fun MixerScreen(
    store: MixerStore,
    onOpenBus: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenLiveprog: ((Long) -> Unit)? = null,
) {
    LaunchedEffect(store) { store.ensureLoaded() }
    val stateHolder = store.state.collectAsState()
    val state = stateHolder.value
    val presets by store.presets.collectAsState()
    val meters = rememberMixerMeters(active = state.enabled)
    var saving by rememberSaveable { mutableStateOf(false) }
    var editingPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmingReset by rememberSaveable { mutableStateOf(false) }
    var inlineEditorUid by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedBusId by rememberSaveable { mutableIntStateOf(state.buses.firstOrNull()?.id ?: MixerNative.Master) }
    val activeBus = state.bus(selectedBusId) ?: state.buses.firstOrNull() ?: state.master
    val dim = mixerAnimatedDim(!state.enabled)

    val openScriptEditor: (Long) -> Unit = { uid ->
        if (onOpenLiveprog != null) onOpenLiveprog(uid) else inlineEditorUid = uid
    }

    val activeInlineUid = inlineEditorUid
    if (activeInlineUid != null && onOpenLiveprog == null) {
        LiveprogEditorScreen(
            store = store,
            slotUid = activeInlineUid,
            onBack = { inlineEditorUid = null },
        )
        return
    }

    MixerScaffold(
        title = "Sound Mixer",
        backLabel = "Audio FX",
        onBack = onBack,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tablet = maxWidth >= 740.dp
            val wideLoudness = maxWidth >= 520.dp

            if (tablet) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LabCard(Modifier.weight(0.85f).fillMaxHeight(), padding = 10.dp) {
                            LabToggleRow(
                                title = "Sound Mixer",
                                subtitle = null,
                                checked = state.enabled,
                                onCheckedChange = store::setEnabled,
                                leadingDot = true,
                            )
                        }
                        LabCard(Modifier.weight(1.35f).fillMaxHeight(), padding = 12.dp) {
                            MixerSectionLabel("Presets", Modifier.padding(horizontal = 6.dp)) {
                                LabTextAction(label = "Reset", onClick = { confirmingReset = true })
                            }
                            LabChips(
                                chips = presets.map { LabChip(it.id, it.name) },
                                selectedKey = state.presetId,
                                onSelect = store::loadMix,
                                onLongPress = { editingPresetId = it },
                                trailing = {
                                    MixerIconAction(
                                        text = "Save",
                                        icon = Icons.Default.Add,
                                        onClick = { saving = true },
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = dim },
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.weight(1.05f)) {
                            LabCard(padding = 12.dp) {
                                MixerSectionLabel("Channels", Modifier.padding(horizontal = 6.dp))
                                MixerStrips(
                                    state = state,
                                    meters = meters,
                                    store = store,
                                    selectedBusId = activeBus.id,
                                    stripWidth = 86.dp,
                                    onOpen = { id -> selectedBusId = id },
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            LoudnessCard(meters, wide = true)
                        }
                        Column(Modifier.weight(0.95f)) {
                            ChannelDetailPane(
                                busId = activeBus.id,
                                bus = activeBus,
                                state = stateHolder,
                                store = store,
                                onOpenLiveprog = openScriptEditor,
                                showChannelHeader = true,
                            )
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    LabCard(padding = 10.dp) {
                        LabToggleRow(
                            title = "Sound Mixer",
                            subtitle = null,
                            checked = state.enabled,
                            onCheckedChange = store::setEnabled,
                            leadingDot = true,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = dim }) {
                        LabCard(padding = 14.dp) {
                            MixerSectionLabel("Presets", Modifier.padding(horizontal = 6.dp)) {
                                LabTextAction(label = "Reset", onClick = { confirmingReset = true })
                            }
                            LabChips(
                                chips = presets.map { LabChip(it.id, it.name) },
                                selectedKey = state.presetId,
                                onSelect = store::loadMix,
                                onLongPress = { editingPresetId = it },
                                trailing = {
                                    MixerIconAction(
                                        text = "Save",
                                        icon = Icons.Default.Add,
                                        onClick = { saving = true },
                                    )
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        LabCard(padding = 12.dp) {
                            MixerSectionLabel("Channels", Modifier.padding(horizontal = 6.dp))
                            MixerStrips(
                                state = state,
                                meters = meters,
                                store = store,
                                onOpen = onOpenBus,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        LoudnessCard(meters, wide = wideLoudness)
                    }
                }
            }
        }
    }

    if (saving) {
        MixerTextFieldDialog(
            title = "Save preset",
            initialText = "",
            placeholder = "Preset name",
            confirmLabel = "Save",
            onConfirm = store::saveMix,
            onDismiss = { saving = false },
        )
    }

    editingPresetId?.let { id -> presets.firstOrNull { it.id == id } }?.let { preset ->
        MixerTextFieldDialog(
            title = "Rename preset",
            initialText = preset.name,
            placeholder = "Preset name",
            confirmLabel = "Save",
            onConfirm = { store.renameMix(preset.id, it) },
            onDismiss = { editingPresetId = null },
            extraContent = {
                Spacer(Modifier.height(8.dp))
                MixerIconAction(
                    text = "Delete",
                    icon = Icons.Default.Delete,
                    onClick = {
                        editingPresetId = null
                        deletingPresetId = preset.id
                    },
                )
            },
        )
    }

    deletingPresetId?.let { id -> presets.firstOrNull { it.id == id } }?.let { preset ->
        MixerConfirmDialog(
            title = "Delete preset",
            message = "Delete \"${preset.name}\"?",
            confirmLabel = "Delete",
            onConfirm = { store.deleteMix(preset.id) },
            onDismiss = { deletingPresetId = null },
        )
    }

    if (confirmingReset) {
        MixerConfirmDialog(
            title = "Reset mixer",
            message = "Reset all channels and effects back to default?",
            confirmLabel = "Reset",
            onConfirm = store::resetMix,
            onDismiss = { confirmingReset = false },
        )
    }
}

@Composable
private fun LoudnessCard(meters: MixerMeterState, wide: Boolean) {
    val reading by remember { derivedStateOf { meters.tick.longValue / 8 } }
    LabCard(padding = 14.dp) {
        MixerSectionLabel("Loudness", Modifier.padding(horizontal = 6.dp)) {
            LabTextAction(label = "Reset", onClick = { meters.resetLoudness() })
        }
        val values = remember(reading) { meters.loudness.copyOf() }
        if (wide) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Reading("Momentary", lufsText(values[0]), "LUFS")
                Reading("Short", lufsText(values[1]), "LUFS")
                Reading("Integrated", lufsText(values[2]), "LUFS")
                Reading("Range", lufsText(values[3]), "LU")
                Reading("True peak", lufsText(values[4]), "dBTP")
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Reading("Momentary", lufsText(values[0]), "LUFS")
                Reading("Short", lufsText(values[1]), "LUFS")
                Reading("Integrated", lufsText(values[2]), "LUFS")
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Reading("Range", lufsText(values[3]), "LU")
                Reading("True peak", lufsText(values[4]), "dBTP")
            }
        }
        Spacer(Modifier.height(12.dp))
        LabStage(height = 92.dp) {
            Canvas(Modifier.fillMaxWidth().height(92.dp).padding(horizontal = 10.dp, vertical = 10.dp)) {
                meters.tick.longValue
                val h = size.height
                fun y(lufs: Float) = h * (1f - ((lufs + 36f) / 30f).coerceIn(0f, 1f))
                drawLine(LabColors.StageLine, Offset(0f, y(-14f)), Offset(size.width, y(-14f)), strokeWidth = 1.dp.toPx())
                val history = meters.history
                val path = Path()
                var started = false
                for (i in history.indices) {
                    val v = history[i]
                    if (v < -150f) continue
                    val x = i / (history.size - 1f) * size.width
                    if (!started) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
                    started = true
                }
                if (started) drawPath(path, MasterColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun Reading(name: String, value: String, unit: String) {
    Column {
        Text(name, fontFamily = InterFontFamily, fontSize = 11.sp, color = LabColors.Secondary)
        Row {
            Text(value, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = LabColors.Primary)
            Spacer(Modifier.padding(start = 3.dp))
            Text(
                text = unit,
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                color = LabColors.Secondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

// ---- Shared dark AudioLab scaffold & dialog helpers for the mixer pages ------------------------

@Composable
internal fun MixerScaffold(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(themeShape(12.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to $backLabel",
                    tint = LabColors.Secondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = backLabel,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = LabColors.Secondary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = LabColors.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun MixerSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 1.4.sp,
            color = LabColors.Secondary,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
internal fun MixerIconAction(
    text: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(themeShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) Color.White else LabColors.Faint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = if (enabled) Color.White else LabColors.Faint,
        )
    }
}

@Composable
internal fun mixerAnimatedDim(off: Boolean): Float =
    animateFloatAsState(if (off) 0.45f else 1f, tween(220), label = "mixerDim").value

@Composable
internal fun MixerTextFieldDialog(
    title: String,
    initialText: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    extraContent: @Composable (ColumnScope.() -> Unit)? = null,
) {
    var value by rememberSaveable(title, initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LabColors.Card,
        titleContentColor = LabColors.Primary,
        textContentColor = LabColors.Primary,
        title = {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    placeholder = { Text(placeholder, color = LabColors.Faint) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = LabColors.Primary,
                        unfocusedTextColor = LabColors.Primary,
                        focusedBorderColor = LabColors.Primary,
                        unfocusedBorderColor = LabColors.StageLine,
                        cursorColor = LabColors.Primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                extraContent?.invoke(this)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(value)
                    onDismiss()
                },
            ) {
                Text(confirmLabel, color = LabColors.Primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LabColors.Secondary)
            }
        },
    )
}

@Composable
internal fun MixerConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LabColors.Card,
        titleContentColor = LabColors.Primary,
        textContentColor = LabColors.Secondary,
        title = {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Text(message, fontFamily = InterFontFamily, fontSize = 14.sp)
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
            ) {
                Text(confirmLabel, color = Color(0xFFF26B6B), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LabColors.Secondary)
            }
        },
    )
}

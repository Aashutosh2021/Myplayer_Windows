// the presets on top of audio fx: every effect saved under a name, picked with a tap, and kept up to date as you change things

package com.example.myplayer.ui.myplayer.audiolab

import androidx.compose.foundation.border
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.FxPreset

private const val MaxPresetNameLength = 32
private val TakenColor = Color(0xFFFF8A80)

@Composable
fun FxPresetsSection(
    presets: List<FxPreset>,
    pickedId: String?,
    onApply: (String) -> Unit,
    onRelease: () -> Unit,
    onSaveNew: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showNewDialog by remember { mutableStateOf(false) }
    var editingPreset by remember { mutableStateOf<FxPreset?>(null) }
    var deletingPreset by remember { mutableStateOf<FxPreset?>(null) }

    fun openEdit(id: String) {
        editingPreset = presets.firstOrNull { it.id == id }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "FX Presets",
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            letterSpacing = (-0.02).em,
            color = LabColors.Primary,
            modifier = Modifier.weight(1f),
        )
        pickedId?.let { id ->
            LabTextAction("Edit", Icons.Default.Edit) { openEdit(id) }
        }
    }
    Spacer(Modifier.height(10.dp))
    LabChips(
        chips = presets.map { LabChip(it.id, it.name) },
        selectedKey = pickedId,
        // tapping the picked one again lets go of it, so you can try things without changing it
        onSelect = { id -> if (id == pickedId) onRelease() else onApply(id) },
        onLongPress = ::openEdit,
        leading = {
            AddPresetButton { showNewDialog = true }
        },
    )

    if (showNewDialog) {
        PresetNameDialog(
            title = "New FX Preset",
            initialName = "",
            takenNames = presets.map { it.name },
            confirmLabel = "Save",
            onDismiss = { showNewDialog = false },
            onConfirm = { name ->
                onSaveNew(name)
                showNewDialog = false
            },
        )
    }

    editingPreset?.let { preset ->
        PresetNameDialog(
            title = "Edit FX Preset",
            initialName = preset.name,
            takenNames = presets.map { it.name },
            confirmLabel = "Rename",
            onDismiss = { editingPreset = null },
            onDeleteRequest = { deletingPreset = preset },
            onConfirm = { name ->
                onRename(preset.id, name)
                editingPreset = null
            },
        )
    }

    deletingPreset?.let { preset ->
        AlertDialog(
            onDismissRequest = { deletingPreset = null },
            containerColor = LabColors.Card,
            titleContentColor = LabColors.Primary,
            textContentColor = LabColors.Secondary,
            shape = themeShape(24.dp),
            title = {
                Text(
                    text = "Delete \"${preset.name}\"?",
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = "This removes the saved Audio FX preset permanently.",
                    fontFamily = FontFamily.SansSerif,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(preset.id)
                        deletingPreset = null
                        editingPreset = null
                    },
                ) {
                    Text("Delete", color = TakenColor, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPreset = null }) {
                    Text("Cancel", color = LabColors.Secondary)
                }
            },
        )
    }
}

@Composable
private fun PresetNameDialog(
    title: String,
    initialName: String,
    takenNames: List<String>,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onDeleteRequest: (() -> Unit)? = null,
) {
    var field by remember(initialName) {
        mutableStateOf(TextFieldValue(initialName, TextRange(initialName.length)))
    }
    val typed = field.text.trim()
    val taken = typed.isNotEmpty() &&
        !typed.equals(initialName.trim(), ignoreCase = true) &&
        takenNames.any { it.trim().equals(typed, ignoreCase = true) }
    val canSave = typed.isNotEmpty() && !taken
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LabColors.Card,
        titleContentColor = LabColors.Primary,
        textContentColor = LabColors.Secondary,
        shape = themeShape(24.dp),
        title = {
            Text(
                text = title,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = field,
                    onValueChange = { if (it.text.length <= MaxPresetNameLength) field = it },
                    singleLine = true,
                    placeholder = { Text("e.g. Late Night", color = LabColors.Faint) },
                    isError = taken,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (canSave) onConfirm(typed) },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = LabColors.Primary,
                        unfocusedTextColor = LabColors.Primary,
                        focusedBorderColor = LabColors.Primary,
                        unfocusedBorderColor = LabColors.StageLine,
                        errorBorderColor = TakenColor,
                        cursorColor = LabColors.Primary,
                        focusedContainerColor = LabColors.Stage,
                        unfocusedContainerColor = LabColors.Stage,
                    ),
                    shape = themeShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                if (taken) {
                    Text(
                        text = "A preset with that name already exists.",
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        color = TakenColor,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDeleteRequest != null) {
                    TextButton(onClick = onDeleteRequest) {
                        Text("Delete", color = TakenColor, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(
                    onClick = { if (canSave) onConfirm(typed) },
                    enabled = canSave,
                ) {
                    Text(
                        text = confirmLabel,
                        color = if (canSave) LabColors.Primary else LabColors.Faint,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LabColors.Secondary)
            }
        },
    )
}

// the round plus in front of the chips, the same height so the row reads as one
@Composable
private fun AddPresetButton(onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(themeCircleOrSquare())
            .brutalistShadow(offsetX = 2.dp, offsetY = 2.dp).background(LabColors.Chip).then(if (ThemeState.isCrimsonTheme) Modifier.border(2.dp, CrimsonDayInk, RectangleShape) else Modifier)
            .clickable(remember { MutableInteractionSource() }, RemoteFocus, role = Role.Button, onClick = onClick),
    ) {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = "New FX preset",
            tint = LabColors.Primary,
            modifier = Modifier.size(18.dp),
        )
    }
}

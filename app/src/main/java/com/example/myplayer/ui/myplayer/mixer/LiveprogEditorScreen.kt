// LiveprogEditorScreen.kt
// The EEL2 script editor: line numbers, syntax check, export and apply on a dark scaffold.

package com.example.myplayer.ui.myplayer.mixer
import com.example.myplayer.ui.theme.themeShape
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.brutalistShadow

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.mixer.MixerNative
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.ui.myplayer.audiolab.LabCard
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.myplayer.audiolab.LabTextAction
import com.example.myplayer.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

private val CodeStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 19.sp,
    color = Color(0xFFE6E6EA),
)

@Composable
fun LiveprogEditorScreen(
    store: MixerStore,
    slotUid: Long,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val slot = state.slot(slotUid)
    val scope = rememberCoroutineScope()
    var text by rememberSaveable(slotUid) { mutableStateOf(slot?.script.orEmpty()) }
    var name by rememberSaveable(slotUid) { mutableStateOf(slot?.scriptName.orEmpty()) }
    var verdict by remember { mutableStateOf<String?>(null) }
    var exportNote by remember { mutableStateOf<String?>(null) }
    val parsed = remember(text) { store.script(text) }
    val dirty = slot != null && (text != slot.script || name != slot.scriptName.orEmpty())

    MixerScaffold(
        title = "Script editor",
        backLabel = "Sound Mixer",
        onBack = onBack,
    ) {
        if (slot == null) return@MixerScaffold
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val minEditorHeight = if (maxWidth >= 600.dp) 420.dp else 280.dp
            LabCard(padding = 14.dp) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = LabColors.Primary,
                    ),
                    cursorBrush = SolidColor(LabColors.Primary),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    decorationBox = { field ->
                        if (name.isEmpty()) {
                            Text("Script name", fontFamily = InterFontFamily, fontSize = 18.sp, color = LabColors.Faint)
                        }
                        field()
                    },
                )
                Text(
                    text = when (parsed.knobs.size) {
                        0 -> "No knobs"
                        1 -> "1 knob"
                        else -> "${parsed.knobs.size} knobs"
                    },
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = LabColors.Secondary,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                Spacer(Modifier.height(12.dp))
                CodeEditor(text, minEditorHeight) {
                    text = it
                    verdict = null
                    exportNote = null
                }
                Spacer(Modifier.height(10.dp))
                verdict?.let { result ->
                    Text(
                        text = if (result.isEmpty()) "OK" else "Compile error: ${result.removePrefix("compile:")}",
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = if (result.isEmpty()) Color(0xFF8FD98B) else Color(0xFFF28B8B),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                exportNote?.let { note ->
                    Text(
                        text = note,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = LabColors.Secondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LabTextAction(
                        label = "Check",
                        onClick = {
                            scope.launch {
                                verdict = withContext(Dispatchers.Default) {
                                    if (MixerNative.loaded) MixerNative.checkScript(text) else ""
                                }
                            }
                        },
                    )
                    LabTextAction(
                        label = "Export",
                        onClick = {
                            val defaultFile = "${name.ifBlank { "liveprog" }}.eel"
                            val scriptBody = text
                            scope.launch(Dispatchers.IO) {
                                val dialog = FileDialog(null as Frame?, "Export Liveprog script", FileDialog.SAVE).apply {
                                    file = defaultFile
                                    setFilenameFilter { _, filename -> filename.endsWith(".eel", ignoreCase = true) }
                                    isVisible = true
                                }
                                val dir = dialog.directory ?: return@launch
                                val chosen = dialog.file ?: return@launch
                                val saved = runCatching {
                                    File(dir, chosen).writeText(scriptBody)
                                }.isSuccess
                                withContext(Dispatchers.Main) {
                                    exportNote = if (saved) "Saved to $chosen" else "Couldn't save file"
                                }
                            }
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    MixerIconAction(
                        text = "Apply",
                        icon = Icons.Default.Check,
                        enabled = dirty,
                        onClick = { store.setScript(slotUid, text, name.ifBlank { null }) },
                    )
                }
                if (dirty) {
                    Text(
                        text = "Unsaved",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = LabColors.Secondary,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

/** The script with its line numbers in a gutter, scrolling sideways for long lines instead of wrapping them. */
@Composable
private fun CodeEditor(text: String, minHeight: Dp, onChange: (String) -> Unit) {
    val lines = remember(text) { text.count { it == '\n' } + 1 }
    val numbers = remember(lines) { (1..lines).joinToString("\n") }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(themeShape(16.dp))
            .background(LabColors.Stage)
            .padding(vertical = 12.dp),
    ) {
        Text(
            text = numbers,
            style = CodeStyle.copy(color = LabColors.Faint, textAlign = TextAlign.End),
            modifier = Modifier.width(36.dp).padding(end = 8.dp),
        )
        BasicTextField(
            value = text,
            onValueChange = onChange,
            textStyle = CodeStyle,
            cursorBrush = SolidColor(Color.White),
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(end = 12.dp),
        )
    }
}

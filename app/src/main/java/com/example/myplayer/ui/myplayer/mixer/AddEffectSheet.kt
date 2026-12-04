// AddEffectSheet.kt
// The sheet behind Add effect: built-in effects by kind, liveprog scripts, then what each module brings.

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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.mixer.FxKind
import com.example.myplayer.myplayerfx.mixer.KindOrigin
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.theme.InterFontFamily

/** What the sheet can do besides adding a listed kind. */
class AddEffectActions(
    val onPick: (FxKind) -> Unit,
    val onNewScript: () -> Unit,
    val onOpenScript: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEffectSheet(
    kinds: List<FxKind>,
    actions: AddEffectActions,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LabColors.Card,
        contentColor = LabColors.Primary,
    ) {
        AddEffectPicker(
            kinds = kinds,
            actions = AddEffectActions(
                onPick = {
                    actions.onPick(it)
                    onDismiss()
                },
                onNewScript = {
                    actions.onNewScript()
                    onDismiss()
                },
                onOpenScript = {
                    actions.onOpenScript()
                    onDismiss()
                },
            ),
        )
    }
}

@Composable
fun AddEffectPicker(kinds: List<FxKind>, actions: AddEffectActions) {
    val builtIn = kinds.filter { it.origin == KindOrigin.BuiltIn }.groupBy { it.category }
    val fromModules = kinds.filter { it.origin is KindOrigin.Module }
        .groupBy { (it.origin as KindOrigin.Module).moduleName }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp)
            .navigationBarsPadding(),
    ) {
        PickerHeader("Add effect", Modifier.padding(start = 4.dp, bottom = 4.dp))
        builtIn.entries.forEachIndexed { group, (category, list) ->
            PickerHeader(fxText(category), Modifier.padding(start = 4.dp, top = 8.dp))
            for (kind in list) KindRow(kind, LabColors.node(group), actions.onPick)
        }
        PickerHeader("Scripts", Modifier.padding(start = 4.dp, top = 8.dp))
        PickerRow(
            title = "New script",
            color = LabColors.node(7),
            onClick = actions.onNewScript,
        )
        PickerRow(
            title = "Import .eel file",
            color = LabColors.node(7),
            onClick = actions.onOpenScript,
        )
        for ((module, list) in fromModules) {
            PickerHeader(module, Modifier.padding(start = 4.dp, top = 8.dp))
            for (kind in list) KindRow(kind, LabColors.node(8), actions.onPick)
        }
    }
}

@Composable
private fun PickerHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontFamily = InterFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = LabColors.Primary,
        modifier = modifier,
    )
}

@Composable
private fun KindRow(kind: FxKind, color: Color, onPick: (FxKind) -> Unit) {
    PickerRow(
        title = fxText(kind.name),
        color = color,
        onClick = { onPick(kind) },
    )
}

@Composable
private fun PickerRow(title: String, color: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(themeShape(16.dp))
            .background(LabColors.Row)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Dot(color)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            fontFamily = InterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = LabColors.Primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(12.dp).clip(themeCircleOrSquare()).background(color))
    }
}

/** The script a new liveprog slot starts with: one knob, every section, small enough to read at a glance. */
const val NewScriptTemplate = """desc: My effect

// knobs are declared above the first section: name:default<min,max,step>Label
gain:0<-24,12,0.5>Gain (dB)

@init
g = 1;

@slider
// runs whenever a knob moves, without restarting the script
g = exp(gain * 0.1151292546);

@sample
spl0 = spl0 * g;
spl1 = spl1 * g;
"""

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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.stage.StageNative
import com.example.myplayer.myplayerfx.stage.StageSettings
import com.example.myplayer.myplayerfx.stage.StageSource
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.theme.InterFontFamily

/** Bottom sheet behind the room's plus button: adds another copy of any part of the song, up to four of each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StageAddSheet(
    stage: StageSettings,
    onDismiss: () -> Unit,
    onPick: (StageSource) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LabColors.Card,
        contentColor = LabColors.Primary,
    ) {
        StageAddPicker(
            stage = stage,
            onPick = { source ->
                onPick(source)
                onDismiss()
            },
        )
    }
}

@Composable
private fun StageAddPicker(stage: StageSettings, onPick: (StageSource) -> Unit) {
    val counts by remember(stage.objects) {
        derivedStateOf { StageSource.entries.associateWith { s -> stage.objects.count { it.source == s } } }
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 16.dp + navBottom),
    ) {
        Text(
            text = "ADD TO THE ROOM",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 1.4.sp,
            color = LabColors.Secondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        for (source in StageSource.entries) {
            val count = counts[source] ?: 0
            val full = count >= StageNative.Copies
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(themeShape(16.dp))
                    .background(LabColors.Row)
                    .graphicsLayer { alpha = if (full) 0.45f else 1f }
                    .clickable(enabled = !full) { onPick(source) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                SourceDot(source)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = sourceName(source),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = LabColors.Primary,
                    )
                    Text(
                        text = if (full) "All ${StageNative.Copies} are in the room" else "$count of ${StageNative.Copies} in the room",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = LabColors.Secondary,
                    )
                }
            }
        }
    }
}

// The part's colour, the same one its dot and chip wear.
@Composable
private fun SourceDot(source: StageSource) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(14.dp)
                .clip(if (source == StageSource.Sub) themeShape(4.dp) else CircleShape)
                .background(sourceColor(source)),
        )
    }
}

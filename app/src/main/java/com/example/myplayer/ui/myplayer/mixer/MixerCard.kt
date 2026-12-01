// MixerCard.kt
// The mixer's card on Audio FX: every bus's meter side by side, the switch, and the way into the mixer.

package com.example.myplayer.ui.myplayer.mixer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.myplayerfx.mixer.MixerNative
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.ui.myplayer.audiolab.EffectCard
import com.example.myplayer.ui.myplayer.audiolab.LabColors
import com.example.myplayer.ui.myplayer.audiolab.LabToggleRow
import com.example.myplayer.ui.theme.InterFontFamily

@Composable
fun MixerCard(store: MixerStore, onOpen: () -> Unit) {
    val state by store.state.collectAsState()
    val meters = rememberMixerMeters(active = state.enabled)
    val effects = (state.buses + state.master).sumOf { it.slots.size }
    EffectCard(
        picture = {
            Box(Modifier.fillMaxSize().clickable(onClick = onOpen)) {
                val buses = state.buses + state.master
                Canvas(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    meters.tick.longValue
                    val count = buses.size
                    val slot = size.width / count
                    val bar = (slot * 0.42f).coerceAtMost(26.dp.toPx())
                    val r = CornerRadius(bar / 2, bar / 2)
                    for ((i, bus) in buses.withIndex()) {
                        val index = if (bus.isMaster) MixerNative.Master else bus.id
                        val level = maxOf(meters.levelL[index], meters.levelR[index])
                        val fill = ((level - MixerMeterState.Floor) / -MixerMeterState.Floor).coerceIn(0f, 1f)
                        val x = slot * i + (slot - bar) / 2
                        drawRoundRect(LabColors.StageLine, Offset(x, 0f), Size(bar, size.height), r)
                        // A quiet bus still shows a sliver of its colour, so the row reads as buses even in silence.
                        val h = size.height * maxOf(fill, 0.04f)
                        drawRoundRect(
                            busColor(bus).copy(alpha = if (state.enabled) 0.9f else 0.35f),
                            Offset(x, size.height - h),
                            Size(bar, h),
                            r,
                        )
                    }
                }
            }
        },
        header = {
            LabToggleRow(
                title = "Sound Mixer",
                subtitle = null,
                checked = state.enabled,
                onCheckedChange = store::setEnabled,
            )
        },
        expanded = false,
        options = {},
        footer = {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (effects == 1) "1 effect" else "$effects effects",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = LabColors.Secondary,
                )
                Spacer(Modifier.weight(1f))
                MixerIconAction(
                    text = "Open",
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = onOpen,
                )
            }
        },
    )
}

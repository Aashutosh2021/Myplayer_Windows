package com.example.myplayer.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myplayer.BuildConfig
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape

data class WhatsNewFeature(
    val icon: ImageVector,
    val title: String,
    val description: String
)

object WhatsNewRepository {
    private const val PREFS_NAME = "whats_new_prefs"
    private const val KEY_LAST_SEEN_VERSION = "last_seen_version_code"

    fun shouldShow(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastSeen = prefs.getInt(KEY_LAST_SEEN_VERSION, 0)
        return lastSeen < BuildConfig.VERSION_CODE
    }

    fun markSeen(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_LAST_SEEN_VERSION, BuildConfig.VERSION_CODE).apply()
    }

    fun getCurrentFeatures(): List<WhatsNewFeature> = listOf(
        WhatsNewFeature(
            icon = Icons.Filled.Palette,
            title = "Complete BitChord-PC Desktop UI & Themes",
            description = "Redesigned frameless desktop shell with frosted 260dp sidebar, right-docked Lyrics/Up Next drawer, floating PlayerBar pill with LCD scrubber, grouped Settings with search, and Dark/System/Light theme modes."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.AutoAwesome,
            title = "Simple & Glassy Full-Screen Now Playing",
            description = "Switch between 3-pool ambient mesh (Simple) and blurred overscanned album art (Glassy), complete with responsive fade-masked lyrics, animated quality badges, and the dual-deck AutoMix overview."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.GraphicEq,
            title = "True Source-Rate Audio & Bit-Perfect Bypass",
            description = "Matches output sample rates directly to source streams with honest bit-depth reporting, zero-mutation bit-perfect DSP bypass, and improved equal-power crossfade handoff."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.Bolt,
            title = "Faster Startup, SQLite WAL & Zero-Alloc DSP",
            description = "Dramatically faster library writes with SQLite WAL/memory pragmas, zero-allocation DSP processing, smaller palette artwork fetches, and a quicker splash launch."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.QueueMusic,
            title = "Full Spotify Playlist Import (>100 Tracks)",
            description = "Removed the 100-track embed cap with paginated GraphQL/REST fetching (including public playlist URL imports without login), plus pagination for Liked Songs and User Playlists."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.PlayArrow,
            title = "Fixed Queue & Playlist Mid-Song Pause/Skip",
            description = "Stopped AutoMix from forcing transitions when Crossfade is Off, preserved YouTube IDs for mid-stream 403/410 renewal, guarded stale chunk caches, and recovered interrupted streams instead of skipping."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.VolumeUp,
            title = "Bundled 64-Bit Audio Engine & Sound Recovery",
            description = "Ships with bundled 64-bit VLC audio runtime for clean PCs, forwards playback errors for auto-retry, removes fake 3:00 duration drift, and auto-reopens audio output lines on device switches."
        ),
        WhatsNewFeature(
            icon = Icons.Filled.SystemUpdate,
            title = "Same-Version Build Update Detection (vc77)",
            description = "Detects newer versionCode builds under the same versionName (e.g. v7.5-vc77), disambiguates cached installer filenames, and tracks snooze per build."
        )
    )
}

@Composable
fun WhatsNewDialog(
    onDismiss: () -> Unit,
    features: List<WhatsNewFeature> = WhatsNewRepository.getCurrentFeatures(),
    versionName: String = BuildConfig.VERSION_NAME
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 460.dp, max = 560.dp)
                .wrapContentHeight()
                .padding(vertical = 24.dp)
                .clip(themeShape(28.dp))
                .border(
                    width = if (ThemeState.isCrimsonTheme) 2.dp else 1.dp,
                    color = if (ThemeState.isCrimsonTheme) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = themeShape(28.dp)
                ),
            shape = themeShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = themeShape(8.dp)
                    ) {
                        val displayVersion = if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName"
                        Text(
                            text = "$displayVersion WINDOWS UPDATE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "What's New in MyPlayer Windows",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = "4-Stem AI Stage, Recordable 3D Paths, Artist Hub, Color Picker, and stability upgrades.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(18.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(features) { feature ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(themeCircleOrSquare())
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = feature.icon,
                                    contentDescription = feature.title,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = feature.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = feature.description,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = themeShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = "Awesome, Got It!",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    )
                }
            }
        }
    }
}

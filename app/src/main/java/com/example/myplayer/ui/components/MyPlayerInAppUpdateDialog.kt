package com.example.myplayer.ui.components

import com.example.myplayer.ui.theme.*

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myplayer.BuildConfig
import com.example.myplayer.R
import com.example.myplayer.data.update.InAppDownloadState
import com.example.myplayer.data.update.InAppUpdateManager
import com.example.myplayer.data.update.UpdateChecker
import com.example.myplayer.data.update.UpdateInfo
import com.example.myplayer.ui.theme.themeShape
import java.awt.Desktop
import java.net.URI

/**
 * Desktop-optimized In-App Auto-Update Dialog for MyPlayer Windows
 * (FilmCraft-style automatic download, silent in-place install, install-on-exit, and auto-reopen).
 */
@Composable
fun MyPlayerInAppUpdateDialog(
    updateInfo: UpdateInfo,
    inAppUpdateManager: InAppUpdateManager,
    onDismiss: () -> Unit,
    onSnooze24h: () -> Unit
) {
    val downloadState by inAppUpdateManager.downloadState.collectAsStateWithLifecycle()
    var autoUpdateEnabled by remember { mutableStateOf(inAppUpdateManager.autoUpdateEnabled) }

    val colorScheme = MaterialTheme.colorScheme
    val sheetBg = colorScheme.surface
    val cardBg = colorScheme.surfaceVariant
    val cardBorder = colorScheme.outlineVariant
    val onSurface = colorScheme.onSurface
    val onSurfaceMuted = colorScheme.onSurfaceVariant
    val accentPrimary = colorScheme.primary
    val onAccentPrimary = colorScheme.onPrimary
    val accentSecondary = colorScheme.secondary

    LaunchedEffect(updateInfo.updateKey, updateInfo.apkUrl) {
        inAppUpdateManager.syncExistingDownloadState(updateInfo)
    }

    Dialog(
        onDismissRequest = {
            if (downloadState !is InAppDownloadState.Installing) {
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 460.dp, max = 580.dp)
                .wrapContentHeight()
                .clip(themeShape(24.dp))
                .border(1.dp, cardBorder, themeShape(24.dp)),
            color = sheetBg,
            tonalElevation = 12.dp,
            shadowElevation = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
                    .animateContentSize()
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(themeShape(12.dp))
                                .background(accentPrimary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = accentPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (updateInfo.isSameVersionBuildUpdate) {
                                        "New v${BuildConfig.VERSION_NAME} Build"
                                    } else {
                                        "Update Available"
                                    },
                                    color = onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = if (updateInfo.isPreRelease) {
                                        Color(0xFFFFB74D).copy(alpha = 0.22f)
                                    } else {
                                        accentPrimary.copy(alpha = 0.18f)
                                    },
                                    shape = themeShape(6.dp)
                                ) {
                                    Text(
                                        text = if (updateInfo.isPreRelease) "BETA" else "STABLE",
                                        color = if (updateInfo.isPreRelease) Color(0xFFFFB74D) else accentPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (updateInfo.isSameVersionBuildUpdate && updateInfo.versionCode != null) {
                                    val remoteLabel = if (updateInfo.versionName.contains(updateInfo.versionCode.toString())) {
                                        updateInfo.versionName
                                    } else {
                                        "${updateInfo.versionName} (Build ${updateInfo.versionCode})"
                                    }
                                    "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})  →  $remoteLabel"
                                } else {
                                    "v${BuildConfig.VERSION_NAME}  →  ${updateInfo.versionName}"
                                },
                                color = onSurfaceMuted,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    if (downloadState !is InAppDownloadState.Installing) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = onSurfaceMuted)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Package Info Card
                Surface(
                    color = cardBg,
                    shape = themeShape(16.dp),
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.app_icon_spark),
                            contentDescription = "MyPlayer",
                            modifier = Modifier
                                .size(44.dp)
                                .clip(themeShape(10.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = inAppUpdateManager.installerFileFor(updateInfo).name,
                                color = onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Windows x64 • ${InAppUpdateManager.formatBytes(updateInfo.apkSizeBytes)} • Silent Auto-Install",
                                color = onSurfaceMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (updateInfo.releaseNotes.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = cardBg,
                        shape = themeShape(16.dp),
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "What's Changed",
                                color = accentSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = updateInfo.releaseNotes.take(650),
                                color = onSurface.copy(alpha = 0.88f),
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Primary Animated Action Area
                when (val state = downloadState) {
                    is InAppDownloadState.Downloading -> {
                        val animProgress by animateFloatAsState(
                            targetValue = state.progress.coerceIn(0f, 1f),
                            animationSpec = tween(180),
                            label = "downloadProgress"
                        )
                        val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(themeShape(14.dp))
                                    .background(cardBg)
                                    .border(1.dp, accentPrimary.copy(alpha = 0.45f), themeShape(14.dp))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(animProgress)
                                        .background(accentPrimary.copy(alpha = 0.25f))
                                )
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Downloading update… $pct%",
                                        color = accentPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "${InAppUpdateManager.formatBytes(state.downloadedBytes)} / ${InAppUpdateManager.formatBytes(state.totalBytes)}",
                                        color = onSurfaceMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { animProgress },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(themeCircleOrSquare()),
                                color = accentPrimary,
                                trackColor = cardBorder
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Will auto-install & reopen when ready",
                                    color = onSurfaceMuted,
                                    fontSize = 11.5.sp
                                )
                                TextButton(onClick = { inAppUpdateManager.cancelDownload() }) {
                                    Text("Cancel", color = colorScheme.error)
                                }
                            }
                        }
                    }

                    is InAppDownloadState.Installing -> {
                        Surface(
                            color = accentPrimary.copy(alpha = 0.14f),
                            shape = themeShape(14.dp),
                            border = BorderStroke(1.dp, accentPrimary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp,
                                    color = accentPrimary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Installing ${state.versionName} automatically…",
                                        color = onSurface,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = state.message,
                                        color = onSurfaceMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    is InAppDownloadState.ScheduledOnExit -> {
                        Surface(
                            color = accentPrimary.copy(alpha = 0.14f),
                            shape = themeShape(14.dp),
                            border = BorderStroke(1.dp, accentPrimary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = accentPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Scheduled for Exit",
                                        color = onSurface,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                    Text(
                                        text = "${state.versionName} will install silently as soon as you close MyPlayer.",
                                        color = onSurfaceMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                inAppUpdateManager.installSilentlyAndRelaunch(
                                    installerFile = state.installerFile,
                                    versionName = state.versionName,
                                    relaunchAfterInstall = true
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = themeShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentPrimary,
                                contentColor = onAccentPrimary
                            )
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install & Reopen Now Instead", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }

                    is InAppDownloadState.ReadyToInstall -> {
                        Button(
                            onClick = {
                                inAppUpdateManager.installSilentlyAndRelaunch(
                                    installerFile = state.installerFile,
                                    versionName = state.versionName,
                                    relaunchAfterInstall = true
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = themeShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentPrimary,
                                contentColor = onAccentPrimary
                            )
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Auto-Install & Reopen MyPlayer", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    inAppUpdateManager.schedulePendingUpdateOnExit(
                                        installerFile = state.installerFile,
                                        versionName = state.versionName
                                    )
                                },
                                modifier = Modifier.weight(1f).height(40.dp),
                                shape = themeShape(12.dp),
                                border = BorderStroke(1.dp, cardBorder)
                            ) {
                                Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = onSurface)
                                Spacer(Modifier.width(6.dp))
                                Text("Install on Exit", color = onSurface, fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    inAppUpdateManager.launchInteractiveInstaller(
                                        installerFile = state.installerFile,
                                        versionName = state.versionName
                                    )
                                },
                                modifier = Modifier.weight(1f).height(40.dp),
                                shape = themeShape(12.dp),
                                border = BorderStroke(1.dp, cardBorder)
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = onSurfaceMuted)
                                Spacer(Modifier.width(6.dp))
                                Text("Manual Setup", color = onSurfaceMuted, fontSize = 12.5.sp)
                            }
                        }
                    }

                    is InAppDownloadState.Error -> {
                        Surface(
                            color = colorScheme.errorContainer.copy(alpha = 0.4f),
                            shape = themeShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(state.message, color = onSurface, fontSize = 12.sp)
                            }
                        }
                        Button(
                            onClick = { inAppUpdateManager.startDownloadAndInstall(updateInfo, autoInstallOnFinish = true) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = themeShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentPrimary,
                                contentColor = onAccentPrimary
                            )
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Retry Auto-Update", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }

                    is InAppDownloadState.Idle -> {
                        Button(
                            onClick = { inAppUpdateManager.startDownloadAndInstall(updateInfo, autoInstallOnFinish = true) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = themeShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentPrimary,
                                contentColor = onAccentPrimary
                            )
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download, Auto-Install & Reopen", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Auto-Update preference toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Auto-download & install future updates",
                        color = onSurfaceMuted,
                        fontSize = 12.sp
                    )
                    Switch(
                        checked = autoUpdateEnabled,
                        onCheckedChange = { enabled ->
                            autoUpdateEnabled = enabled
                            inAppUpdateManager.autoUpdateEnabled = enabled
                            inAppUpdateManager.autoInstallOnDownload = enabled
                        }
                    )
                }

                Spacer(Modifier.height(4.dp))

                // Secondary Actions: Website & 24h Snooze
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            runCatching {
                                if (Desktop.isDesktopSupported()) {
                                    Desktop.getDesktop().browse(URI(updateInfo.releaseUrl.ifBlank { UpdateChecker.UPDATE_WEBSITE_URL }))
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = accentSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Website", color = accentSecondary, fontSize = 13.sp)
                    }

                    if (downloadState !is InAppDownloadState.Installing) {
                        TextButton(onClick = onSnooze24h) {
                            Text("Remind in 24h", color = onSurfaceMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

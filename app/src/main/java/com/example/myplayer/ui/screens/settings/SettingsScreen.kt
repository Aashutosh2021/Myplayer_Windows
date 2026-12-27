package com.example.myplayer.ui.screens.settings

import com.example.myplayer.ui.theme.*



import android.content.ClipData

import android.content.ClipboardManager

import android.content.Context

import android.content.Intent

import android.net.Uri

import android.os.Build

import android.widget.Toast

import androidx.activity.compose.rememberLauncherForActivityResult

import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.background

import androidx.compose.foundation.clickable

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material.icons.Icons

import androidx.compose.material.icons.automirrored.filled.ArrowBack

import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.MenuBook

import androidx.compose.material3.*

import androidx.compose.runtime.*

import androidx.compose.ui.Alignment

import androidx.compose.ui.Modifier

import androidx.compose.ui.draw.clip

import androidx.compose.ui.geometry.CornerRadius

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.geometry.Size

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.ui.unit.dp

import androidx.compose.ui.unit.sp

import androidx.hilt.navigation.compose.hiltViewModel

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.myplayer.data.local.entity.PlayedSongHistoryEntity
import com.example.myplayer.data.update.UpdateChecker

import com.example.myplayer.ui.components.WhatsNewDialog

import com.example.myplayer.ui.myplayer.*

import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.brutalistShadow
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.CrimsonDayInk
import androidx.compose.ui.graphics.RectangleShape
import com.example.myplayer.ui.theme.UiThemePickerSection
import com.example.myplayer.ui.theme.DualUiTourPrefs
import com.example.myplayer.ui.theme.LiquidGlassBackdrop
import com.example.myplayer.ui.screens.main.DesktopFloatingWidgetStyle
import com.example.myplayer.ui.theme.DualUiInteractiveTourOverlay
import com.example.myplayer.ui.theme.CrimsonColorCustomizerSection



@Composable

fun SettingsScreen(

    onBack: () -> Unit,

    onNavigateToDualBud: () -> Unit = {},

    onNavigateToSyncPlay: () -> Unit = {},

    onNavigateToAudioPlayback: (() -> Unit)? = null,

    myplayerState: MyPlayerUiStateHolder? = null,

    onNavigateToPlayerStyles: () -> Unit = {},

    onNavigateToMyPlayerAppearance: () -> Unit = {},

    onNavigateToMyPlayerAudioLab: () -> Unit = {},
    onNavigateToStemStudio: () -> Unit = {},
    onNavigateToRemoteNotifications: () -> Unit = {},

    bottomPadding: androidx.compose.ui.unit.Dp = 120.dp,

    viewModel: SettingsViewModel = hiltViewModel()

) {

    val isAutoplayEnabled by viewModel.isAutoplayEnabled.collectAsStateWithLifecycle()
    val zeroVolumeAutoPause by viewModel.zeroVolumeAutoPause.collectAsStateWithLifecycle()
    val resumeOnBtConnect by viewModel.resumeOnBluetoothConnect.collectAsStateWithLifecycle()
    val sleepFadeSec by viewModel.sleepTimerFadeSeconds.collectAsStateWithLifecycle()
    val sleepStopAfterSong by viewModel.sleepTimerStopAfterSong.collectAsStateWithLifecycle()
    val sleepScheduleEnabled by viewModel.sleepTimerScheduleEnabled.collectAsStateWithLifecycle()
    val sleepScheduleMode by viewModel.sleepTimerScheduleMode.collectAsStateWithLifecycle()
    val sleepScheduleTime by viewModel.sleepTimerScheduleTime.collectAsStateWithLifecycle()
    val sleepScheduleMinutes by viewModel.sleepTimerScheduleMinutes.collectAsStateWithLifecycle()
    val floatingWidgetStyle by viewModel.floatingWidgetStyle.collectAsStateWithLifecycle()
    val floatingWidgetPinned by viewModel.floatingWidgetPinned.collectAsStateWithLifecycle()
    val minimizeToTray by viewModel.minimizeToTray.collectAsStateWithLifecycle()
    var showSleepScheduleDialog by remember { mutableStateOf(false) }

    val downloadFolderUri by viewModel.downloadFolderUri.collectAsStateWithLifecycle()
    val localFolders by viewModel.localFolders.collectAsStateWithLifecycle()
    val localSongsCount by viewModel.localSongsCount.collectAsStateWithLifecycle()
    val isScanningLocal by viewModel.isScanningLocal.collectAsStateWithLifecycle()
    var showManualFolderDialog by remember { mutableStateOf(false) }
    var manualFolderPathInput by remember { mutableStateOf(java.io.File(System.getProperty("user.home") ?: ".", "Music").absolutePath) }

    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val userEmail by com.example.myplayer.telemetry.MyPlayerTelemetry.userEmail.collectAsStateWithLifecycle()
    var showEmailDialog by remember { mutableStateOf(false) }
    var editEmailInput by remember { mutableStateOf("") }
    val playedHistory by viewModel.playedHistory.collectAsStateWithLifecycle()



    val backupState by viewModel.backupState.collectAsStateWithLifecycle()

    val restoreState by viewModel.restoreState.collectAsStateWithLifecycle()

    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val context = androidx.compose.ui.platform.LocalContext.current



    var showDialogText by remember { mutableStateOf<String?>(null) }

    var isLoadingDialog by remember { mutableStateOf(false) }



    val isSpotifyLoggedIn by viewModel.isSpotifyLoggedIn.collectAsStateWithLifecycle()

    val spotifyUsername by viewModel.spotifyUsername.collectAsStateWithLifecycle()

    val isSpotifySyncing by viewModel.isSpotifySyncing.collectAsStateWithLifecycle()

    val spotifySyncMessage by viewModel.spotifySyncMessage.collectAsStateWithLifecycle()

    var showSpotifyDialog by remember { mutableStateOf(false) }

    val isYouTubeLoggedIn by viewModel.isYouTubeLoggedIn.collectAsStateWithLifecycle()

    val youtubeUsername by viewModel.youtubeUsername.collectAsStateWithLifecycle()

    val isYouTubeSyncing by viewModel.isYouTubeSyncing.collectAsStateWithLifecycle()

    var showYouTubeDialog by remember { mutableStateOf(false) }
    var youtubeDialogInitialTab by remember { mutableIntStateOf(0) }



    LaunchedEffect(spotifySyncMessage) {

        spotifySyncMessage?.let {

            showDialogText = it

            viewModel.clearSpotifySyncMessage()

        }

    }



    var showNameDialog by remember { mutableStateOf(false) }

    var editNameInput by remember { mutableStateOf("") }

    var showWhatsNewDialog by remember { mutableStateOf(false) }

    var showUserManualDialog by remember { mutableStateOf(false) }
    var showDonateDialog by remember { mutableStateOf(false) }
    var showInteractiveTour by remember { mutableStateOf(false) }
    var showDualUiTour by remember { mutableStateOf(false) }
    var showSongHistoryDialog by remember { mutableStateOf(false) }

    if (showSongHistoryDialog) {
        SongHistoryDialog(
            playedHistory = playedHistory,
            onPlaySong = { viewModel.playHistorySong(it) },
            onDeleteSong = { viewModel.deletePlayedHistoryItem(it) },
            onClearHistory = { viewModel.clearPlayedHistory() },
            onDismiss = { showSongHistoryDialog = false }
        )
    }

    if (showSleepScheduleDialog) {
        AlertDialog(
            onDismissRequest = { showSleepScheduleDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = themeShape(24.dp),
            icon = { Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Sleep Timer Fade & Schedule", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Smooth Fade-Out Duration", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(0, 30, 45, 60).forEach { sec ->
                            FilterChip(
                                selected = sleepFadeSec == sec,
                                onClick = { viewModel.setSleepTimerFadeSeconds(sec) },
                                label = { Text(if (sec == 0) "Off" else "${sec}s") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Finish playing current song", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = sleepStopAfterSong,
                            onCheckedChange = { viewModel.setSleepTimerStopAfterSong(it) }
                        )
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Scheduled Nightly Timer", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = sleepScheduleEnabled,
                            onCheckedChange = { viewModel.setSleepTimerScheduleEnabled(it) }
                        )
                    }
                    if (sleepScheduleEnabled) {
                        Text("Schedule Cadence", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("daily" to "Daily", "weekdays" to "Weekdays", "weekends" to "Weekends").forEach { (key, label) ->
                                FilterChip(
                                    selected = sleepScheduleMode.equals(key, ignoreCase = true),
                                    onClick = { viewModel.setSleepTimerScheduleMode(key) },
                                    label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text("Start Time", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("22:30", "23:00", "23:30", "00:00").forEach { timeStr ->
                                FilterChip(
                                    selected = sleepScheduleTime == timeStr,
                                    onClick = { viewModel.setSleepTimerScheduleTime(timeStr) },
                                    label = { Text(timeStr, fontSize = 11.sp, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text("Auto-Pause After", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(15, 30, 45, 60).forEach { mins ->
                                FilterChip(
                                    selected = sleepScheduleMinutes == mins,
                                    onClick = { viewModel.setSleepTimerScheduleMinutes(mins) },
                                    label = { Text("${mins}m", fontSize = 11.sp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepScheduleDialog = false }) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showInteractiveTour && myplayerState != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showInteractiveTour = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            MyPlayerInteractiveFeatureTour(
                myplayerState = myplayerState,
                onApplyEqToEngine = { enabled, gains, preamp ->
                    MyPlayerAudioFxDspBridge.setEq(enabled, gains, preamp)
                },
                onFinishTour = {
                    myplayerState.completeFeatureTour()
                    showInteractiveTour = false
                }
            )
        }
    }



    val audioConfig by viewModel.audioConfig.collectAsStateWithLifecycle()

    var showAudioSettingsDialog by remember { mutableStateOf(false) }

    var showAudioPlaybackScreen by remember { mutableStateOf(false) }



    if (showAudioPlaybackScreen) {

        com.example.myplayer.ui.settings.AudioAndPlaybackScreen(

            store = viewModel.audioPlaybackStore,

            featureManagers = viewModel.audioFeatureManagers,

            onBack = { showAudioPlaybackScreen = false },

            myplayerState = myplayerState

        )

        return

    }



    if (showAudioSettingsDialog) {

        com.example.myplayer.ui.settings.AudioPlaybackSettingsDialog(

            config = audioConfig,

            onDismiss = { showAudioSettingsDialog = false },

            onWifiQualityChange = { viewModel.updateWifiQuality(it) },

            onMobileQualityChange = { viewModel.updateMobileQuality(it) },

            onClarityChange = { viewModel.updateClarityPreset(it) },

            onDolbyToggle = { enabled, width -> viewModel.updateTrueDolby(enabled, width) },

            onLoudnessToggle = { enabled, gain -> viewModel.updateLoudness(enabled, gain) },

            onSkipSilenceToggle = { viewModel.updateSkipSilence(it) }

        )

    }



    if (showDualUiTour) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {
                DualUiTourPrefs.markCompleted(context)
                showDualUiTour = false
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DualUiInteractiveTourOverlay(
                onComplete = {
                    DualUiTourPrefs.markCompleted(context)
                    showDualUiTour = false
                }
            )
        }
    }

    if (showWhatsNewDialog) {

        WhatsNewDialog(onDismiss = { showWhatsNewDialog = false })

    }



    if (showUserManualDialog) {

        UserManualDialog(

            onDismiss = { showUserManualDialog = false },

            onNavigateToPlayerStyles = onNavigateToPlayerStyles,

            onNavigateToAudioPlayback = {

                if (onNavigateToAudioPlayback != null) {

                    onNavigateToAudioPlayback()

                } else {

                    showAudioPlaybackScreen = true

                }

            },

            onNavigateToAudioLab = onNavigateToMyPlayerAudioLab,

            onNavigateToDualBud = onNavigateToDualBud,

            onNavigateToSyncPlay = onNavigateToSyncPlay,

            onConnectSpotify = { showSpotifyDialog = true },

            onConnectYouTube = { showYouTubeDialog = true }

        )

    }



    if (showSpotifyDialog) {

        SpotifyLoginDialog(

            spotifyManager = viewModel.spotifyManager,

            onDismiss = { showSpotifyDialog = false },

            onLoginSuccess = { user ->

                showDialogText = "Connected to Spotify as $user! Taste profile synced into AI recommendations."

            }

        )

    }



    if (showYouTubeDialog) {

        YouTubeLoginDialog(

            youtubeManager = viewModel.youtubeManager,

            initialTab = youtubeDialogInitialTab,

            onDismiss = { showYouTubeDialog = false },

            onLoginSuccess = { info ->

                showDialogText = if (youtubeDialogInitialTab == 1) {
                    "Imported YouTube playlist: $info!"
                } else {
                    "YouTube Music connected ($info)! Playlists & personalized recommendations synced into AI."
                }

            }

        )

    }



    val backupLauncher = rememberLauncherForActivityResult(

        contract = ActivityResultContracts.CreateDocument("application/json")

    ) { uri ->

        uri?.let { viewModel.exportBackup(it) }

    }



    val restoreLauncher = rememberLauncherForActivityResult(

        contract = ActivityResultContracts.OpenDocument()

    ) { uri ->

        uri?.let { viewModel.importBackup(it) }

    }

    val localMusicFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val cleanPath = uri.path ?: uri.toString()
            val folderName = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)?.name
                ?: cleanPath.substringAfterLast('/').substringAfterLast('\\')
                .ifBlank { "Local Music" }
            viewModel.addLocalMusicFolder(cleanPath, folderName)
        }
    }

    val customDownloadFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val cleanPath = uri.path ?: uri.toString()
            viewModel.setDownloadFolder(cleanPath)
            showDialogText = "Download folder updated to: $cleanPath"
        }
    }

    if (showManualFolderDialog) {
        AlertDialog(
            onDismissRequest = { showManualFolderDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Set Local Music Folder Path", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter the folder path on your PC containing your local MP3 / M4A / FLAC / WAV songs, or click 'Open System Folder Picker' to browse:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = manualFolderPathInput,
                        onValueChange = { manualFolderPathInput = it },
                        singleLine = true,
                        label = { Text("Local Folder Path") },
                        placeholder = { Text("C:\\Users\\YourName\\Music") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            showManualFolderDialog = false
                            localMusicFolderLauncher.launch(null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = themeShape(12.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open System Folder Picker")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = manualFolderPathInput.trim()
                        if (cleaned.isNotBlank()) {
                            val name = cleaned.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifBlank { "Local Music" }
                            viewModel.addLocalMusicFolder(cleaned, name)
                            showManualFolderDialog = false
                        }
                    },
                    shape = themeShape(12.dp)
                ) {
                    Text("Save & Scan Path", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualFolderDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }



    LaunchedEffect(backupState) {

        when (val state = backupState) {

            is BackupRestoreState.Loading -> {

                isLoadingDialog = true

                showDialogText = "Creating backup file..."

            }

            is BackupRestoreState.Success -> {

                isLoadingDialog = false

                showDialogText = state.message

            }

            is BackupRestoreState.Error -> {

                isLoadingDialog = false

                showDialogText = com.example.myplayer.playback.userErrorMessage("Backup failed. Please try again.", state.error)

            }

            BackupRestoreState.Idle -> {}

        }

    }



    LaunchedEffect(restoreState) {

        when (val state = restoreState) {

            is BackupRestoreState.Loading -> {

                isLoadingDialog = true

                showDialogText = "Restoring database & downloads..."

            }

            is BackupRestoreState.Success -> {

                isLoadingDialog = false

                showDialogText = state.message

            }

            is BackupRestoreState.Error -> {

                isLoadingDialog = false

                showDialogText = com.example.myplayer.playback.userErrorMessage("Restore failed. Please check the backup file and try again.", state.error)

            }

            BackupRestoreState.Idle -> {}

        }

    }



    if (showDonateDialog) {
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showDonateDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = themeShape(24.dp),
            icon = {
                Icon(
                    Icons.Filled.LocalCafe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    "Buy Me a Coffee",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "MyPlayer is 100% free and open with zero ads. If you enjoy using the app, consider supporting its development with a small contribution!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = themeShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "UPI ID (GPay / PhonePe / Paytm)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    DEVELOPER_UPI_ID,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(DEVELOPER_UPI_ID))
                                Toast.makeText(context, "UPI ID copied: $DEVELOPER_UPI_ID", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "Copy UPI ID",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val upiUri = Uri.parse("upi://pay?pa=$DEVELOPER_UPI_ID&pn=Ashutosh%20Gupta&cu=INR&tn=Support%20MyPlayer")
                        val upiIntent = Intent(Intent.ACTION_VIEW, upiUri)
                        try {
                            context.startActivity(Intent.createChooser(upiIntent, "Pay with UPI"))
                        } catch (e: Exception) {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(DEVELOPER_UPI_ID))
                            Toast.makeText(context, "No UPI app found. UPI ID copied to clipboard!", Toast.LENGTH_LONG).show()
                        }
                        showDonateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Pay with UPI (GPay)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDonateDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showEmailDialog) {
        val isEmailValid = com.example.myplayer.telemetry.MyPlayerTelemetry.isValidEmail(editEmailInput)
        AlertDialog(
            onDismissRequest = { showEmailDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Account Email", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Used to associate crash & diagnostic telemetry logs with your account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = editEmailInput,
                        onValueChange = { editEmailInput = it },
                        singleLine = true,
                        isError = editEmailInput.isNotBlank() && !isEmailValid,
                        placeholder = { Text("you@example.com") },
                        shape = themeShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = isEmailValid,
                    onClick = {
                        com.example.myplayer.telemetry.MyPlayerTelemetry.registerUser(
                            name = userName,
                            email = editEmailInput.trim()
                        )
                        showEmailDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = themeShape(12.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmailDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showNameDialog) {

        AlertDialog(

            onDismissRequest = { showNameDialog = false },

            containerColor = MaterialTheme.colorScheme.surface,

            titleContentColor = MaterialTheme.colorScheme.onSurface,

            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,

            shape = themeShape(24.dp),

            icon = { Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },

            title = { Text("Set Display Name", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },

            text = {

                Column {

                    Text("Enter your name to show on the Home Screen:", color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(

                        value = editNameInput,

                        onValueChange = { editNameInput = it },

                        singleLine = true,

                        colors = OutlinedTextFieldDefaults.colors(

                            focusedBorderColor = MaterialTheme.colorScheme.onSurface,

                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,

                            focusedTextColor = MaterialTheme.colorScheme.onSurface,

                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,

                            cursorColor = MaterialTheme.colorScheme.onSurface

                        ),

                        modifier = Modifier.fillMaxWidth(),

                        placeholder = { Text("Your Name", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)) },

                        shape = themeShape(12.dp)

                    )

                }

            },

            confirmButton = {

                Button(

                    onClick = {

                        if (editNameInput.isNotBlank()) {

                            val trimmed = editNameInput.trim()

                            viewModel.setUserName(trimmed)

                            myplayerState?.completeOnboarding(trimmed, myplayerState.pickedArtists)

                            com.example.myplayer.telemetry.MyPlayerTelemetry.registerUser(
                                name = trimmed,
                                email = userEmail
                            )

                        }

                        showNameDialog = false

                    },

                    colors = ButtonDefaults.buttonColors(

                        containerColor = MaterialTheme.colorScheme.primary,

                        contentColor = MaterialTheme.colorScheme.onPrimary

                    ),

                    shape = themeShape(12.dp)

                ) {

                    Text("Save", fontWeight = FontWeight.Bold)

                }

            },

            dismissButton = {

                TextButton(

                    onClick = { showNameDialog = false },

                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)

                ) {

                    Text("Cancel")

                }

            }

        )

    }



    if (showDialogText != null) {

        AlertDialog(

            onDismissRequest = {

                if (!isLoadingDialog) {

                    showDialogText = null

                    viewModel.resetStates()

                }

            },

            containerColor = MaterialTheme.colorScheme.surface,

            titleContentColor = MaterialTheme.colorScheme.onSurface,

            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,

            shape = themeShape(24.dp),

            title = {

                Text(if (isLoadingDialog) "Please Wait" else "Backup & Restore", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)

            },

            text = {

                Row(verticalAlignment = Alignment.CenterVertically) {

                    if (isLoadingDialog) {

                        CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))

                        Spacer(Modifier.width(16.dp))

                    }

                    Text(showDialogText!!, color = MaterialTheme.colorScheme.onSurfaceVariant)

                }

            },

            confirmButton = {

                if (!isLoadingDialog) {

                    TextButton(

                        onClick = {

                            showDialogText = null

                            viewModel.resetStates()

                        },

                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)

                    ) {

                        Text("OK", fontWeight = FontWeight.Bold)

                    }

                }

            }

        )

    }



    when (val state = updateState) {

        ManualUpdateState.Idle -> {}

        ManualUpdateState.Checking -> {

            AlertDialog(

                onDismissRequest = {},

                containerColor = MaterialTheme.colorScheme.surface,

                titleContentColor = MaterialTheme.colorScheme.onSurface,

                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,

                shape = themeShape(24.dp),

                title = { Text("Checking for Updates", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },

                text = {

                    Row(verticalAlignment = Alignment.CenterVertically) {

                        CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))

                        Spacer(Modifier.width(16.dp))

                        Text("Connecting to GitHub...", color = MaterialTheme.colorScheme.onSurfaceVariant)

                    }

                },

                confirmButton = {}

            )

        }

        is ManualUpdateState.Available -> {
            com.example.myplayer.ui.components.MyPlayerInAppUpdateDialog(
                updateInfo = state.updateInfo,
                inAppUpdateManager = viewModel.inAppUpdateManager,
                onDismiss = { viewModel.resetUpdateState() },
                onSnooze24h = {
                    viewModel.updateChecker.snoozeUpdateFor24Hours(state.updateInfo.updateKey)
                    viewModel.resetUpdateState()
                }
            )
        }

        ManualUpdateState.UpToDate -> {

            AlertDialog(

                onDismissRequest = { viewModel.resetUpdateState() },

                containerColor = MaterialTheme.colorScheme.surface,

                titleContentColor = MaterialTheme.colorScheme.onSurface,

                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,

                shape = themeShape(24.dp),

                title = { Text("Up to Date", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },

                text = {

                    Text(

                        "You're using the latest version of MyPlayer v${com.example.myplayer.BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")} (Build ${com.example.myplayer.BuildConfig.VERSION_CODE}).",

                        color = MaterialTheme.colorScheme.onSurfaceVariant

                    )

                },

                confirmButton = {

                    TextButton(

                        onClick = { viewModel.resetUpdateState() },

                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)

                    ) {

                        Text("OK", fontWeight = FontWeight.Bold)

                    }

                }

            )

        }

        is ManualUpdateState.NoInternet -> {

            AlertDialog(

                onDismissRequest = { viewModel.resetUpdateState() },

                containerColor = MaterialTheme.colorScheme.surface,

                titleContentColor = MaterialTheme.colorScheme.onSurface,

                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,

                shape = themeShape(24.dp),

                icon = {

                    Icon(

                        Icons.Filled.CloudOff,

                        contentDescription = null,

                        tint = MaterialTheme.colorScheme.onSurface,

                        modifier = Modifier.size(32.dp)

                    )

                },

                title = { Text("No Internet Connection", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },

                text = {

                    Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)

                },

                confirmButton = {

                    TextButton(

                        onClick = { viewModel.resetUpdateState() },

                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)

                    ) {

                        Text("OK", fontWeight = FontWeight.Bold)

                    }

                }

            )

        }

        is ManualUpdateState.Error -> {

            AlertDialog(

                onDismissRequest = { viewModel.resetUpdateState() },

                containerColor = MaterialTheme.colorScheme.surface,

                titleContentColor = MaterialTheme.colorScheme.onSurface,

                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,

                shape = themeShape(24.dp),

                title = { Text("Update Check", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },

                text = {

                    Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)

                },

                confirmButton = {

                    TextButton(

                        onClick = { viewModel.resetUpdateState() },

                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)

                    ) {

                        Text("OK", fontWeight = FontWeight.Bold)

                    }

                }

            )

        }

    }



    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val isDonateHighlighted = com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationManager.highlightDonateSection

    LaunchedEffect(isDonateHighlighted) {
        if (isDonateHighlighted) {
            kotlinx.coroutines.delay(200)
            listState.animateScrollToItem(15)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomPadding + 32.dp)
    ) {

        // MyPlayer Style Top Header

        item {

            Row(

                modifier = Modifier

                    .fillMaxWidth()

                    .padding(horizontal = 20.dp, vertical = 20.dp),

                verticalAlignment = Alignment.CenterVertically

            ) {

                Box(

                    modifier = Modifier

                        .size(42.dp)

                        .clip(themeCircleOrSquare())

                        .background(MaterialTheme.colorScheme.surface)

                        .clickable(onClick = onBack),

                    contentAlignment = Alignment.Center

                ) {

                    Icon(

                        Icons.AutoMirrored.Filled.ArrowBack,

                        contentDescription = "Back",

                        tint = MaterialTheme.colorScheme.onSurface,

                        modifier = Modifier.size(20.dp)

                    )

                }



                Column(

                    modifier = Modifier

                        .weight(1f)

                        .padding(start = 16.dp, end = 8.dp)

                ) {

                    Text(

                        text = "MYPLAYER",

                        style = MaterialTheme.typography.labelSmall.copy(

                            fontWeight = FontWeight.Bold,

                            letterSpacing = 1.5.sp

                        ),

                        color = MaterialTheme.colorScheme.onSurfaceVariant

                    )

                    Text(

                        text = "Settings",

                        style = MaterialTheme.typography.headlineLarge.copy(

                            fontWeight = FontWeight.Black,

                            letterSpacing = (-0.5).sp

                        ),

                        color = MaterialTheme.colorScheme.onSurface

                    )

                }

                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(themeCircleOrSquare())
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable(onClick = onNavigateToRemoteNotifications),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Notifications,
                        contentDescription = "Notifications",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                    if (com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationManager.unreadCount > 0 || com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationManager.notificationHistory.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 9.dp, end = 9.dp)
                                .size(8.dp)
                                .clip(themeCircleOrSquare())
                                .background(com.example.myplayer.ui.myplayer.MyPlayerAccentGreen)
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Floating Status Card (Screenshot Matching)

                Card(

                    shape = themeShape(20.dp),

                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),

                    modifier = Modifier.size(width = 92.dp, height = 74.dp)

                ) {

                    Column(

                        modifier = Modifier

                            .fillMaxSize()

                            .padding(horizontal = 10.dp, vertical = 8.dp),

                        verticalArrangement = Arrangement.SpaceBetween

                    ) {

                        Row(

                            modifier = Modifier.fillMaxWidth(),

                            horizontalArrangement = Arrangement.SpaceBetween,

                            verticalAlignment = Alignment.CenterVertically

                        ) {

                            Text(

                                text = "v${com.example.myplayer.BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")}",

                                color = MaterialTheme.colorScheme.onSurfaceVariant,

                                fontSize = 9.sp,

                                fontWeight = FontWeight.Medium

                            )

                            Text(

                                text = "1 of 1",

                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),

                                fontSize = 9.sp

                            )

                        }

                        Text(

                            text = "MYPLAYER",

                            color = MaterialTheme.colorScheme.onSurface,

                            fontSize = 11.sp,

                            fontWeight = FontWeight.Black,

                            letterSpacing = 0.5.sp

                        )

                        val barColor = MaterialTheme.colorScheme.onSurfaceVariant

                        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {

                            val barWidth = 3.dp.toPx()

                            val count = 7

                            val gap = (size.width - (count * barWidth)) / (count - 1).toFloat()

                            val heights = listOf(0.4f, 0.75f, 0.5f, 1.0f, 0.65f, 0.85f, 0.45f)

                            heights.forEachIndexed { index, fraction ->

                                val x = index * (barWidth + gap)

                                val barHeight = size.height * fraction

                                val y = size.height - barHeight

                                drawRoundRect(

                                    color = barColor,

                                    topLeft = Offset(x, y),

                                    size = Size(barWidth, barHeight),

                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

                                )

                            }

                        }

                    }

                }

            }

        }



        // Section: Profile

        item { MyPlayerSectionHeader(title = "Profile") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Person,

                    title = "Display Name",

                    subtitle = userName.ifBlank { "Tap to set your name" },

                    onClick = {

                        editNameInput = userName

                        showNameDialog = true

                    }

                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.Email,
                    title = "Account Email",
                    subtitle = userEmail?.takeIf { it.isNotBlank() } ?: "Tap to add email for telemetry & sync",
                    onClick = {
                        editEmailInput = userEmail.orEmpty()
                        showEmailDialog = true
                    }
                )

            }

        }



        // Section: Appearance & Dual UI Theme
        item { MyPlayerSectionHeader(title = "Appearance & UI Theme") }
        item {
            MyPlayerSettingsCard {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    UiThemePickerSection(
                        selectedTheme = ThemeState.uiTheme,
                        onSelectTheme = { nextTheme ->
                            ThemeState.setUiTheme(nextTheme)
                        }
                    )
                }
                if (ThemeState.isCrimsonTheme) {
                    MyPlayerSettingsDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        CrimsonColorCustomizerSection(
                            palette = ThemeState.crimsonPalette
                        )
                    }
                }
                MyPlayerSettingsDivider()
                MyPlayerSettingsToggleRow(
                    icon = Icons.Filled.DarkMode,
                    title = "Dark Mode",
                    subtitle = when {
                        ThemeState.isCrimsonTheme -> "Light Mode locked (Crimson UI is Light Mode only)"
                        ThemeState.isLiquidGlassTheme && ThemeState.LIQUID_GLASS_UI_ENABLED -> "Dark translucent glass locked (Liquid Glass UI)"
                        ThemeState.isLiquidGlassTheme -> "Dark translucent glass locked (Glass Shaders UI)"
                        ThemeState.isDarkMode -> "Dark theme active"
                        else -> "Light theme active"
                    },
                    checked = ThemeState.effectiveDarkMode,
                    onCheckedChange = { enabled ->
                        if (ThemeState.isCrimsonTheme || ThemeState.isLiquidGlassTheme) {
                            val msg = if (ThemeState.isLiquidGlassTheme) {
                                "Liquid Glass UI is Dark Mode only — select Original UI above to switch"
                            } else {
                                "Crimson UI is Light Mode only — select Original UI above for Dark Mode"
                            }
                            Toast.makeText(
                                context,
                                msg,
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            ThemeState.setDark(enabled)
                        }
                    }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.Palette,
                    title = "Appearance & Player Styles",
                    subtitle = "Active: ${myplayerState?.playerStyle?.title ?: "Radial (MyPlayer)"} • Styles, Lyrics Shader, Bloom, Blur & Themes",
                    onClick = onNavigateToMyPlayerAppearance
                )
            }
        }

        // Section: Playback & Audio
        item { MyPlayerSectionHeader(title = "Playback & Audio") }
        item {
            MyPlayerSettingsCard {
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.HighQuality,
                    title = "Audio & Streaming Output",
                    subtitle = "Equalizer, Audio FX Lab, Streaming & Download Quality, Bit-Perfect DAC & Hardware Output",
                    onClick = {
                        if (onNavigateToAudioPlayback != null) {
                            onNavigateToAudioPlayback()
                        } else {
                            showAudioPlaybackScreen = true
                        }
                    }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.AutoAwesome,
                    title = "AI 4-Stem Studio (On-Device)",
                    subtitle = "Isolate Vocals, Drums, Bass & Background Music offline on your Windows PC",
                    onClick = onNavigateToStemStudio
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsToggleRow(
                    icon = Icons.Filled.AutoAwesome,
                    title = "Autoplay Recommendations",
                    subtitle = "Automatically play similar songs when the queue ends",
                    checked = isAutoplayEnabled,
                    onCheckedChange = { viewModel.setAutoplayEnabled(it) }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsToggleRow(
                    icon = Icons.Filled.VolumeOff,
                    title = "Zero-Volume Auto-Pause & Resume",
                    subtitle = "Auto-pause when volume reaches 0% and resume cleanly when turned back up",
                    checked = zeroVolumeAutoPause,
                    onCheckedChange = { viewModel.setZeroVolumeAutoPause(it) }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsToggleRow(
                    icon = Icons.Filled.BluetoothAudio,
                    title = "Resume on Bluetooth Connect",
                    subtitle = "Automatically resume paused playback when BT headphones or speakers connect",
                    checked = resumeOnBtConnect,
                    onCheckedChange = { viewModel.setResumeOnBluetoothConnect(it) }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.Timer,
                    title = "Sleep Timer Fade & Schedule",
                    subtitle = if (sleepScheduleEnabled) {
                        "Scheduled $sleepScheduleMode @ $sleepScheduleTime (${sleepScheduleMinutes}m • ${sleepFadeSec}s fade)"
                    } else {
                        "Smooth ${sleepFadeSec}s fade-out • Finish current track & daily schedule"
                    },
                    onClick = { showSleepScheduleDialog = true }
                )
            }
        }

        // Section: Desktop Floating Widget & System Tray
        item { MyPlayerSectionHeader(title = "Desktop Floating Widget & Tray") }
        item {
            MyPlayerSettingsCard {
                val curWidgetStyle = DesktopFloatingWidgetStyle.fromKey(floatingWidgetStyle)
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.Widgets,
                    title = "Floating Mini-Player Style",
                    subtitle = "Active: ${curWidgetStyle.label} • Click to switch Pill 4×1 / Square 2×2 / Wide 4×2",
                    onClick = {
                        val all = DesktopFloatingWidgetStyle.entries
                        val next = all[(all.indexOf(curWidgetStyle) + 1) % all.size]
                        viewModel.setFloatingWidgetStyle(next.key)
                    }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsToggleRow(
                    icon = Icons.Filled.PushPin,
                    title = "Pin Floating Widget Always Visible",
                    subtitle = "Keep the adaptive art floating widget on top even while the main window is open",
                    checked = floatingWidgetPinned,
                    onCheckedChange = { viewModel.setFloatingWidgetPinned(it) }
                )
                MyPlayerSettingsDivider()
                MyPlayerSettingsToggleRow(
                    icon = Icons.Filled.VerticalAlignBottom,
                    title = "Minimize to System Tray on Close",
                    subtitle = "Keep playback alive in the Windows tray & show the floating widget when closing",
                    checked = minimizeToTray,
                    onCheckedChange = { viewModel.setMinimizeToTray(it) }
                )
            }
        }

        // Section: Listening history & Replay
        item { MyPlayerSectionHeader(title = "Listening history & Replay") }
        item {
            MyPlayerSettingsCard {
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.History,
                    title = "Song History",
                    subtitle = if (playedHistory.isEmpty()) "No songs played in the last 15 days" else "${playedHistory.size} songs played in the last 15 days",
                    onClick = { showSongHistoryDialog = true }
                )
            }
        }

        // Desi Mood Vibe-Check Card in Settings
        if (myplayerState != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MyPlayerFunnyVibeCheckSettingsCard(myplayerState = myplayerState)
                }
            }
        }



        // Section: Help & User Manual

        item { MyPlayerSectionHeader(title = "Help & User Manual") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = "User Manual & Feature Guide",
                    subtitle = "Complete guide to gestures, audio engine, equalizer, styles & access paths",
                    onClick = { showUserManualDialog = true }
                )
                if (myplayerState != null) {
                    MyPlayerSettingsDivider()
                    MyPlayerSettingsNavigationRow(
                        icon = Icons.Filled.Explore,
                        title = "Interactive Feature Tour",
                        subtitle = "Replay the step-by-step click-through tour of Player Styles, EQ, Audio FX & Crossfade",
                        onClick = {
                            myplayerState.startFeatureTour()
                            showInteractiveTour = true
                        }
                    )
                }
                MyPlayerSettingsDivider()
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.Palette,
                    title = "Dual UI & Crimson Color Studio Tour",
                    subtitle = "Replay the 5-step interactive walkthrough for Original UI, Crimson UI & Color Studio",
                    onClick = { showDualUiTour = true }
                )

            }

        }



        // Section: Local Music & Download Storage

        item { MyPlayerSectionHeader(title = "Local Music & Download Storage") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.FolderOpen,

                    title = "Select Local Music Folder",

                    subtitle = "Choose any folder on your PC to play local MP3, M4A, FLAC & WAV songs",

                    onClick = { localMusicFolderLauncher.launch(null) }

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.CreateNewFolder,

                    title = "Set Local Folder Path Manually",

                    subtitle = "Type or paste a local directory path (e.g. C:\\Users\\...\\Music)",

                    onClick = { showManualFolderDialog = true }

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.LibraryMusic,

                    title = if (isScanningLocal) "Scanning Local Audio Files..." else "Scan All Local Songs ($localSongsCount songs)",

                    subtitle = "Index all local audio files from your configured folders into Library > Local Files",

                    onClick = {

                        if (!isScanningLocal) {

                            viewModel.rescanLocalMusic()

                        }

                    }

                )

                localFolders.forEach { folder ->

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.Folder,

                        title = "Folder: ${folder.name}",

                        subtitle = "${folder.uri} • Click to remove",

                        onClick = { viewModel.removeLocalMusicFolder(folder) }

                    )

                }

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Download,

                    title = "Set Download Folder Path",

                    subtitle = if (downloadFolderUri.isNullOrBlank()) {

                        "Default: Downloads/MyPlayer & Music/MyPlayer (Click to choose custom folder)"

                    } else {

                        "Custom Folder: $downloadFolderUri"

                    },

                    onClick = { customDownloadFolderLauncher.launch(null) }

                )

                if (!downloadFolderUri.isNullOrBlank()) {

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.Restore,

                        title = "Reset Download Folder to Default",

                        subtitle = "Save MP3 / M4A files to Downloads/MyPlayer & Music/MyPlayer",

                        onClick = {

                            viewModel.setDownloadFolder(null)

                            showDialogText = "Download folder reset to Downloads/MyPlayer."

                        }

                    )

                }

            }

        }



        // Section: Spotify & AI Taste

        item { MyPlayerSectionHeader(title = "Spotify & AI Taste") }

        item {

            MyPlayerSettingsCard {

                if (!isSpotifyLoggedIn) {

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.MusicNote,

                        title = "Connect Spotify",

                        subtitle = "Import your Spotify top tracks, playlists & taste profile",

                        onClick = { showSpotifyDialog = true }

                    )

                } else {

                    MyPlayerSettingsInfoRow(

                        icon = Icons.Filled.CheckCircle,

                        title = "Spotify Connected",

                        subtitle = "Logged in as @$spotifyUsername • AI Taste Profile Synced"

                    )

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.Sync,

                        title = if (isSpotifySyncing) "Syncing Spotify Library..." else "Sync Spotify Playlists & Taste Now",

                        subtitle = "Refresh your Spotify playlists, liked songs & AI recommendations",

                        onClick = {

                            if (!isSpotifySyncing) {

                                viewModel.syncSpotify()

                            }

                        }

                    )

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.Delete,

                        title = "Disconnect Spotify",

                        subtitle = "Clear Spotify session cookies and tokens",

                        onClick = {

                            viewModel.logoutSpotify()

                            showDialogText = "Disconnected from Spotify."

                        }

                    )

                }

            }

        }



        // Section: YouTube Music & AI Taste

        item { MyPlayerSectionHeader(title = "YouTube Music & AI Taste") }

        item {

            MyPlayerSettingsCard {

                if (!isYouTubeLoggedIn) {

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.PlayCircleFilled,

                        title = "Connect YouTube Music",

                        subtitle = "Sign in or paste a playlist link to import YouTube playlists & personalized recommendations",

                        onClick = {
                            youtubeDialogInitialTab = 0
                            showYouTubeDialog = true
                        }

                    )

                } else {

                    MyPlayerSettingsInfoRow(

                        icon = Icons.Filled.CheckCircle,

                        title = "YouTube Music Connected",

                        subtitle = "Logged in as $youtubeUsername • Playlists & AI Recommendations Synced"

                    )

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.Sync,

                        title = if (isYouTubeSyncing) "Syncing YouTube Music..." else "Sync YouTube Playlists & Recommendations",

                        subtitle = "Import your YouTube Music playlists, liked songs & home mix into AI",

                        onClick = {

                            if (!isYouTubeSyncing) {

                                viewModel.syncYouTube()

                            }

                        }

                    )

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.PlaylistAdd,

                        title = "Import YouTube Playlist by Link",

                        subtitle = "Paste any YouTube or YouTube Music playlist URL to import tracks",

                        onClick = {
                            youtubeDialogInitialTab = 1
                            showYouTubeDialog = true
                        }

                    )

                    MyPlayerSettingsDivider()

                    MyPlayerSettingsNavigationRow(

                        icon = Icons.Filled.Delete,

                        title = "Disconnect YouTube Music",

                        subtitle = "Clear YouTube Music session cookies and tokens",

                        onClick = {

                            viewModel.logoutYouTube()

                            showDialogText = "Disconnected from YouTube Music."

                        }

                    )

                }

            }

        }



        // Section: Backup & Restore

        item { MyPlayerSectionHeader(title = "Backup & Restore") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Backup,

                    title = "Create Backup",

                    subtitle = "Export library, playlists, and settings to JSON. Downloads re-fetch automatically on restore.",

                    onClick = { backupLauncher.launch("myplayer_backup.json") }

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.SettingsBackupRestore,

                    title = "Restore Backup",

                    subtitle = "Import playlists and auto-restore downloaded music",

                    onClick = { restoreLauncher.launch(arrayOf("application/json")) }

                )

            }

        }



        // Section: Experimental Features

        item { MyPlayerSectionHeader(title = "Experimental Features") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.GroupWork,

                    title = "Sync Play",

                    subtitle = "Synchronize playback with nearby phones over local Wi-Fi",

                    onClick = onNavigateToSyncPlay

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Headphones,

                    title = "Dual Bud Mode",

                    subtitle = "Play two independent songs simultaneously in left & right earbuds",

                    onClick = onNavigateToDualBud

                )

            }

        }



        // Section: Support Development

        item { MyPlayerSectionHeader(title = "Support Development") }

        if (isDonateHighlighted) {
            item {
                Surface(
                    shape = themeShape(20.dp),
                    color = com.example.myplayer.ui.theme.NeonLimePrimary.copy(alpha = 0.16f),
                    border = BorderStroke(1.5.dp, com.example.myplayer.ui.theme.NeonLimePrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("☕", fontSize = 24.sp)
                            Column {
                                Text(
                                    text = "Support MyPlayer Here!",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "100% free app • Zero ads • Donate via UPI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = {
                                com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationManager.highlightDonateSection = false
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = com.example.myplayer.ui.theme.NeonLimePrimary,
                                contentColor = Color.Black
                            ),
                            shape = themeShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Got It 👍", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            MyPlayerSettingsCard(
                border = if (isDonateHighlighted) BorderStroke(2.dp, com.example.myplayer.ui.theme.NeonLimePrimary) else null
            ) {
                MyPlayerSettingsNavigationRow(
                    icon = Icons.Filled.LocalCafe,
                    title = "Buy Me a Coffee",
                    subtitle = "Support MyPlayer development via GPay, PhonePe, or UPI (0% fees)",
                    onClick = {
                        com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationManager.highlightDonateSection = false
                        showDonateDialog = true
                    }
                )
            }
        }

        // Section: Contact Developer

        item { MyPlayerSectionHeader(title = "Contact Developer") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Feedback,

                    title = "Complaint & Bug Report",

                    subtitle = "Send complaints, bugs, or feedback to $DEVELOPER_EMAIL",

                    onClick = {

                        sendEmail(

                            context = context,

                            recipient = DEVELOPER_EMAIL,

                            subject = "[MyPlayer Complaint / Bug Report] v${com.example.myplayer.BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")}",

                            body = """

                                Hi Developer,



                                --- Complaint / Bug Details ---

                                [Please describe your complaint, bug, or feedback here]



                                --- Device & System Diagnostics ---

                                App Version: ${com.example.myplayer.BuildConfig.VERSION_NAME} (${com.example.myplayer.BuildConfig.VERSION_CODE})

                                OS: ${System.getProperty("os.name") ?: "Windows"} ${System.getProperty("os.version") ?: ""} (${System.getProperty("os.arch") ?: "x64"})

                                Java Runtime: ${System.getProperty("java.version") ?: "21"}

                            """.trimIndent()

                        )

                    }

                )

            }

        }



        // Section: About

        item { MyPlayerSectionHeader(title = "About") }

        item {

            MyPlayerSettingsCard {

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.SystemUpdate,

                    title = "Check for Updates",

                    subtitle = "Check official website & GitHub for updates",

                    onClick = { viewModel.checkForUpdates() }

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Language,

                    title = "Official Website",

                    subtitle = UpdateChecker.UPDATE_WEBSITE_URL,

                    onClick = {

                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.UPDATE_WEBSITE_URL)).apply {

                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                        }

                        context.startActivity(intent)

                    }

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsNavigationRow(

                    icon = Icons.Filled.Info,

                    title = "What's New in v${com.example.myplayer.BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")}",

                    subtitle = "See new features and improvements in this release",

                    onClick = { showWhatsNewDialog = true }

                )

                MyPlayerSettingsDivider()

                MyPlayerSettingsInfoRow(

                    icon = Icons.Filled.MusicNote,

                    title = "Powered By",

                    subtitle = "FlexFly Company Pvt Ltd"

                )

            }

        }

    }

}



@Composable

private fun MyPlayerSectionHeader(title: String) {
    val isCrimson = ThemeState.isCrimsonTheme
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = if (isCrimson) FontWeight.Black else FontWeight.Bold,
            letterSpacing = if (isCrimson) 1.6.sp else 1.2.sp
        ),
        color = if (isCrimson) CrimsonDayInk else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 6.dp)
    )
}



@Composable

private fun MyPlayerSettingsCard(
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val resolvedShape = if (isCrimson) RectangleShape else themeShape(24.dp)
    val resolvedBorder = border ?: if (isCrimson) BorderStroke(2.dp, CrimsonDayInk) else null
    Surface(
        shape = resolvedShape,
        color = if (isCrimson) CrimsonDaySurface else MaterialTheme.colorScheme.surface,
        border = resolvedBorder,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = if (isCrimson) 6.dp else 4.dp)
            .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
    ) {

        Column(content = content)

    }

}



@Composable

private fun MyPlayerSettingsToggleRow(

    icon: ImageVector,

    title: String,

    subtitle: String,

    checked: Boolean,

    onCheckedChange: (Boolean) -> Unit

) {

    Row(

        modifier = Modifier

            .fillMaxWidth()

            .clickable { onCheckedChange(!checked) }

            .padding(horizontal = 16.dp, vertical = 14.dp),

        verticalAlignment = Alignment.CenterVertically

    ) {

        Box(

            modifier = Modifier

                .size(40.dp)

                .clip(themeShape(12.dp))

                .background(MaterialTheme.colorScheme.surfaceVariant),

            contentAlignment = Alignment.Center

        ) {

            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))

        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {

            Text(

                title,

                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),

                color = MaterialTheme.colorScheme.onSurface

            )

            Spacer(Modifier.height(2.dp))

            Text(

                subtitle,

                style = MaterialTheme.typography.bodySmall,

                color = MaterialTheme.colorScheme.onSurfaceVariant,

                maxLines = 2,

                overflow = TextOverflow.Ellipsis

            )

        }

        Spacer(Modifier.width(8.dp))

        Switch(

            checked = checked,

            onCheckedChange = onCheckedChange,

            colors = SwitchDefaults.colors(

                checkedThumbColor = MaterialTheme.colorScheme.surface,

                checkedTrackColor = MaterialTheme.colorScheme.onSurface,

                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),

                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,

                uncheckedBorderColor = Color.Transparent,

                checkedBorderColor = Color.Transparent

            )

        )

    }

}



@Composable

private fun MyPlayerSettingsNavigationRow(

    icon: ImageVector,

    title: String,

    subtitle: String,

    onClick: () -> Unit

) {

    Row(

        modifier = Modifier

            .fillMaxWidth()

            .clickable(onClick = onClick)

            .padding(horizontal = 16.dp, vertical = 14.dp),

        verticalAlignment = Alignment.CenterVertically

    ) {

        Box(

            modifier = Modifier

                .size(40.dp)

                .clip(themeShape(12.dp))

                .background(MaterialTheme.colorScheme.surfaceVariant),

            contentAlignment = Alignment.Center

        ) {

            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))

        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {

            Text(

                title,

                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),

                color = MaterialTheme.colorScheme.onSurface

            )

            Spacer(Modifier.height(2.dp))

            Text(

                subtitle,

                style = MaterialTheme.typography.bodySmall,

                color = MaterialTheme.colorScheme.onSurfaceVariant,

                maxLines = 2,

                overflow = TextOverflow.Ellipsis

            )

        }

        Icon(

            Icons.Filled.ChevronRight,

            contentDescription = null,

            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),

            modifier = Modifier.size(20.dp)

        )

    }

}



@Composable

private fun MyPlayerSettingsInfoRow(

    icon: ImageVector,

    title: String,

    subtitle: String

) {

    Row(

        modifier = Modifier

            .fillMaxWidth()

            .padding(horizontal = 16.dp, vertical = 14.dp),

        verticalAlignment = Alignment.CenterVertically

    ) {

        Box(

            modifier = Modifier

                .size(40.dp)

                .clip(themeShape(12.dp))

                .background(MaterialTheme.colorScheme.surfaceVariant),

            contentAlignment = Alignment.Center

        ) {

            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))

        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {

            Text(

                title,

                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),

                color = MaterialTheme.colorScheme.onSurface

            )

            Spacer(Modifier.height(2.dp))

            Text(

                subtitle,

                style = MaterialTheme.typography.bodySmall,

                color = MaterialTheme.colorScheme.onSurfaceVariant

            )

        }

    }

}



@Composable

private fun MyPlayerSettingsDivider() {

    HorizontalDivider(

        modifier = Modifier.padding(start = 70.dp, end = 16.dp),

        color = MaterialTheme.colorScheme.surfaceVariant,

        thickness = 0.8.dp

    )

}



private const val DEVELOPER_EMAIL = "flexflycompany.in@gmail.com"
private const val DEVELOPER_UPI_ID = "gaashutoshgupta52-2@okaxis"



private fun sendEmail(

    context: Context,

    recipient: String,

    subject: String,

    body: String = ""

) {

    try {

        val mailtoUri = Uri.parse("mailto:$recipient?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")

        val emailIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {

            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))

            putExtra(Intent.EXTRA_SUBJECT, subject)

            putExtra(Intent.EXTRA_TEXT, body)

            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        }

        val chooserIntent = Intent.createChooser(emailIntent, "Send Email via...").apply {

            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        }

        context.startActivity(chooserIntent)

    } catch (e: Exception) {

        try {

            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

            clipboard?.setPrimaryClip(ClipData.newPlainText("Developer Email", recipient))

            Toast.makeText(

                context,

                "No email app found. Email copied to clipboard: $recipient",

                Toast.LENGTH_LONG

            ).show()

        } catch (_: Exception) {

            Toast.makeText(

                context,

                "Please contact: $recipient",

                Toast.LENGTH_LONG

            ).show()

        }

    }

}

@Composable
private fun SongHistoryDialog(
    playedHistory: List<PlayedSongHistoryEntity>,
    onPlaySong: (PlayedSongHistoryEntity) -> Unit,
    onDeleteSong: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Clear Listening History?") },
            text = { Text("This will clear your played songs history from the last 15 days.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearHistory()
                        showClearConfirmDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 480.dp, max = 680.dp)
                .fillMaxHeight(0.84f),
            shape = themeShape(24.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Song History",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Surface(
                                    shape = themeShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = "${playedHistory.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Played in last 15 days",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { showClearConfirmDialog = true },
                            enabled = playedHistory.isNotEmpty()
                        ) {
                            Text(
                                text = "Clear all",
                                color = if (playedHistory.isNotEmpty()) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }

                if (playedHistory.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No songs played in the last 15 days",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Songs you play or download will appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(playedHistory.size, key = { i -> "settings_history_${playedHistory[i].id}" }) { i ->
                            val song = playedHistory[i]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (ThemeState.isCrimsonTheme) Modifier.brutalistShadow(offsetX = 4.dp, offsetY = 4.dp) else Modifier)
                                    .clip(themeShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .clickable { onPlaySong(song) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(themeShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!song.thumbnailUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = song.thumbnailUrl,
                                            contentDescription = song.title,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.MusicNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (!song.isOnline) {
                                            Surface(
                                                shape = themeShape(4.dp),
                                                color = (if (ThemeState.isDarkMode) Color(0xFF66BB6A) else Color(0xFF2E7D32)).copy(alpha = 0.15f)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.FileDownloadDone,
                                                        contentDescription = null,
                                                        tint = if (ThemeState.isDarkMode) Color(0xFF66BB6A) else Color(0xFF2E7D32),
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Spacer(Modifier.width(2.dp))
                                                    Text(
                                                        text = "Downloaded",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                        color = if (ThemeState.isDarkMode) Color(0xFF66BB6A) else Color(0xFF2E7D32),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        } else {
                                            Surface(
                                                shape = themeShape(4.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Cloud,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Spacer(Modifier.width(2.dp))
                                                    Text(
                                                        text = "Online",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            text = "${song.artist.ifBlank { "Unknown" }} • ${formatRelativeTime(song.playedAt)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onPlaySong(song) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Play",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onDeleteSong(song.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove from history",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = (now - timestamp).coerceAtLeast(0L)
    val minutes = diff / (60 * 1000)
    val hours = diff / (60 * 60 * 1000)
    val days = diff / (24 * 60 * 60 * 1000)

    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days == 1L -> "Yesterday"
        days < 15 -> "${days}d ago"
        else -> "15d ago"
    }
}
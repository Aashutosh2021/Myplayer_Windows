package com.example.myplayer.stems.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.myplayer.stems.model.SeparatedStemTrack
import com.example.myplayer.ui.myplayer.MyPlayerAccentGreen
import com.example.myplayer.ui.myplayer.MyPlayerBlack
import com.example.myplayer.ui.myplayer.MyPlayerCardBorder
import com.example.myplayer.ui.myplayer.MyPlayerSurface
import com.example.myplayer.ui.myplayer.MyPlayerSurfaceHigh
import com.example.myplayer.ui.myplayer.MyPlayerTextPrimary
import com.example.myplayer.ui.myplayer.MyPlayerTextSecondary
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.themeCircleOrSquare
import com.example.myplayer.ui.theme.themeShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

private val SUPPORTED_AUDIO_EXTENSIONS = setOf(
    "mp3", "wav", "wave", "flac", "m4a", "aac", "ogg", "opus", "wma", "aiff", "aif"
)

/**
 * Full-screen Local AI 4-Stem Studio Screen (`Screen.StemStudio`) for Windows Desktop.
 * Lets the user:
 * 1. Separate the currently playing track in 1 click, OR
 * 2. Pick any local audio file from Windows Explorer via native FileDialog, OR
 * 3. Reload / manage previously separated tracks from Saved Separated Tracks,
 * then mix Vocals, Drums, Bass, and Music & BG live with 8D Spatial Audio & WAV Export.
 */
@Composable
fun StemStudioScreen(
    currentTrackId: String?,
    currentTrackTitle: String?,
    currentTrackArtist: String?,
    currentSourceUri: String?,
    onPauseMainPlayer: () -> Unit,
    onBack: () -> Unit,
    viewModel: StemViewModel = hiltViewModel()
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val scope = rememberCoroutineScope()

    val savedTracks by viewModel.savedTracks.collectAsState()
    var pickedTrackId by remember { mutableStateOf<String?>(null) }
    var pickedTitle by remember { mutableStateOf<String?>(null) }
    var pickedArtist by remember { mutableStateOf<String?>(null) }
    var pickedUri by remember { mutableStateOf<String?>(null) }
    var pendingDeleteTrack by remember { mutableStateOf<SeparatedStemTrack?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var savedSongsExpanded by remember { mutableStateOf(false) }

    val activeTrackId = pickedTrackId ?: currentTrackId.orEmpty()
    val activeTitle = pickedTitle ?: currentTrackTitle?.takeIf { it.isNotBlank() } ?: "No song selected"
    val activeArtist = pickedArtist ?: currentTrackArtist?.takeIf { it.isNotBlank() } ?: "Pick a local audio file below"
    val activeSourceUri = pickedUri ?: currentSourceUri.orEmpty()

    fun openWindowsAudioPicker() {
        scope.launch {
            val selectedFile = withContext(Dispatchers.IO) {
                runCatching {
                    val dialog = FileDialog(null as Frame?, "Select Audio File for 4-Stem Separation", FileDialog.LOAD).apply {
                        setFilenameFilter { _, name ->
                            val ext = name.substringAfterLast('.', "").lowercase()
                            ext in SUPPORTED_AUDIO_EXTENSIONS
                        }
                        file = "*.mp3;*.wav;*.flac;*.m4a;*.aac;*.ogg;*.opus"
                        isVisible = true
                    }
                    val dir = dialog.directory
                    val name = dialog.file
                    dialog.dispose()
                    if (!dir.isNullOrBlank() && !name.isNullOrBlank()) File(dir, name) else null
                }.getOrNull()
            }
            if (selectedFile != null && selectedFile.exists()) {
                pickedTrackId = "picked_${selectedFile.absolutePath.hashCode()}"
                pickedTitle = selectedFile.nameWithoutExtension.ifBlank { selectedFile.name }
                pickedArtist = "Local PC Audio"
                pickedUri = selectedFile.absolutePath
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MyPlayerBlack)
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MyPlayerTextPrimary
                    )
                }
                Column {
                    Text(
                        text = if (isCrimson) "AI 4-STEM STUDIO" else "AI 4-Stem Studio",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MyPlayerTextPrimary
                    )
                    Text(
                        text = "On-Device \u2022 Vocals, Drums, Bass & Music",
                        fontSize = 12.sp,
                        color = MyPlayerTextSecondary
                    )
                }
            }
            if (savedTracks.isNotEmpty()) {
                IconButton(
                    onClick = { showClearAllDialog = true },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear All Saved Stems",
                        tint = MyPlayerTextSecondary
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Source Song Card + "Pick Song File" button
                Surface(
                    shape = themeShape(20.dp),
                    color = MyPlayerSurface,
                    border = BorderStroke(if (isCrimson) 2.dp else 1.dp, if (isCrimson) CrimsonDayInk else MyPlayerCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(themeCircleOrSquare())
                                    .background(MyPlayerAccentGreen.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = MyPlayerAccentGreen,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeTitle,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = MyPlayerTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeArtist,
                                    fontSize = 12.sp,
                                    color = MyPlayerTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { openWindowsAudioPicker() },
                                shape = themeShape(14.dp),
                                border = BorderStroke(1.dp, MyPlayerAccentGreen),
                                modifier = Modifier
                                    .weight(1f)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AudioFile,
                                    contentDescription = null,
                                    tint = MyPlayerAccentGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Pick Song File", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MyPlayerTextPrimary)
                            }
                            if (pickedUri != null && !currentSourceUri.isNullOrBlank()) {
                                Button(
                                    onClick = {
                                        pickedTrackId = null
                                        pickedTitle = null
                                        pickedArtist = null
                                        pickedUri = null
                                    },
                                    shape = themeShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MyPlayerSurfaceHigh,
                                        contentColor = MyPlayerTextPrimary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                ) {
                                    Text("Use Now Playing", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Text(
                            text = "Supports MP3, M4A, WAV, FLAC, OGG & OPUS audio files",
                            fontSize = 11.sp,
                            color = MyPlayerTextSecondary
                        )
                    }
                }

                // Dedicated Saved Separated Songs Collapsible Dropdown (1-click instant load + individual delete)
                if (savedTracks.isNotEmpty()) {
                    val selectedSavedTrack = savedTracks.firstOrNull { it.trackId == activeTrackId }
                    Surface(
                        shape = themeShape(20.dp),
                        color = MyPlayerSurface,
                        border = BorderStroke(
                            if (isCrimson) 2.dp else 1.dp,
                            if (isCrimson) CrimsonDayInk else MyPlayerCardBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { savedSongsExpanded = !savedSongsExpanded }
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isCrimson) "SAVED SEPARATED SONGS (${savedTracks.size})" else "Saved Separated Songs (${savedTracks.size})",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MyPlayerTextPrimary
                                    )
                                    Text(
                                        text = when {
                                            selectedSavedTrack != null && !savedSongsExpanded ->
                                                "Loaded: ${selectedSavedTrack.title}"
                                            savedSongsExpanded ->
                                                "Click any song to load 4 stems \u2022 Delete individually"
                                            else ->
                                                "Click to choose from ${savedTracks.size} saved song${if (savedTracks.size == 1) "" else "s"}"
                                        },
                                        fontSize = 11.sp,
                                        color = if (selectedSavedTrack != null && !savedSongsExpanded) MyPlayerAccentGreen else MyPlayerTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = if (savedSongsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = if (savedSongsExpanded) "Collapse saved songs" else "Expand saved songs",
                                    tint = MyPlayerTextPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            AnimatedVisibility(
                                visible = savedSongsExpanded,
                                enter = expandVertically(),
                                exit = shrinkVertically()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    savedTracks.forEach { saved ->
                                        val isSelected = activeTrackId == saved.trackId
                                        val sizeMb = viewModel.trackSizeMb(saved)
                                        val sizeLabel = if (sizeMb >= 1f) String.format("%.1f MB", sizeMb) else "< 1 MB"
                                        Surface(
                                            shape = themeShape(14.dp),
                                            color = if (isSelected) MyPlayerAccentGreen.copy(alpha = 0.16f) else MyPlayerSurfaceHigh,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) MyPlayerAccentGreen else MyPlayerCardBorder
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable {
                                                    pickedTrackId = saved.trackId
                                                    pickedTitle = saved.title
                                                    pickedArtist = saved.artist.ifBlank { "Saved Stems" }
                                                    pickedUri = saved.stemFiles.values.firstOrNull()?.absolutePath
                                                        ?: "saved://${saved.trackId}"
                                                    savedSongsExpanded = false
                                                    viewModel.loadSavedTrack(saved)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(themeCircleOrSquare())
                                                        .background(MyPlayerAccentGreen.copy(alpha = 0.18f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = MyPlayerAccentGreen,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = saved.title,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MyPlayerTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${saved.artist.ifBlank { "Saved Stems" }} \u2022 4 Stems \u2022 $sizeLabel",
                                                        fontSize = 11.sp,
                                                        color = MyPlayerTextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { pendingDeleteTrack = saved },
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .pointerHoverIcon(PointerIcon.Hand)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DeleteOutline,
                                                        contentDescription = "Delete ${saved.title}",
                                                        tint = Color(0xFFE53935),
                                                        modifier = Modifier.size(20.dp)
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

                if (activeSourceUri.isBlank()) {
                    Surface(
                        shape = themeShape(20.dp),
                        color = MyPlayerSurface,
                        border = BorderStroke(1.dp, MyPlayerCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MyPlayerAccentGreen,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "Play any song or click \"Pick Song File\"",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MyPlayerTextPrimary
                            )
                            Text(
                                text = "Isolate Vocals, Drums, Bass, and Background Music 100% offline on your Windows PC.",
                                fontSize = 12.sp,
                                color = MyPlayerTextSecondary
                            )
                        }
                    }
                } else {
                    StemMixerBottomSheet(
                        trackId = activeTrackId.ifBlank { "track_${activeSourceUri.hashCode()}" },
                        trackTitle = activeTitle,
                        trackArtist = activeArtist,
                        sourceUri = activeSourceUri,
                        onPauseMainPlayer = onPauseMainPlayer,
                        onDismiss = onBack,
                        viewModel = viewModel
                    )
                }

                Spacer(Modifier.height(96.dp))
            }
        }
    }

    pendingDeleteTrack?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTrack = null },
            containerColor = MyPlayerSurface,
            title = {
                Text(
                    text = "Delete Saved Stems?",
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextPrimary
                )
            },
            text = {
                Text(
                    text = "Only \"${target.title}\" will be removed from saved separated tracks. Your other saved songs will stay untouched.",
                    color = MyPlayerTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSavedTrack(target.trackId)
                        if (pickedTrackId == target.trackId) {
                            pickedTrackId = null
                            pickedTitle = null
                            pickedArtist = null
                            pickedUri = null
                        }
                        pendingDeleteTrack = null
                    }
                ) {
                    Text("Delete", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTrack = null }) {
                    Text("Cancel", color = MyPlayerTextSecondary)
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = MyPlayerSurface,
            title = {
                Text(
                    text = "Clear All Saved Stems?",
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextPrimary
                )
            },
            text = {
                Text(
                    text = "This will delete all ${savedTracks.size} saved separated tracks. To remove just one song, use the delete icon next to it.",
                    color = MyPlayerTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllSavedTracks()
                        pickedTrackId = null
                        pickedTitle = null
                        pickedArtist = null
                        pickedUri = null
                        showClearAllDialog = false
                    }
                ) {
                    Text("Delete All", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Cancel", color = MyPlayerTextSecondary)
                }
            }
        )
    }
}

package com.example.myplayer.ui.screens.settings
import com.example.myplayer.ui.theme.themeShape
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.CrimsonDayInk
import com.example.myplayer.ui.theme.CrimsonDaySurface
import com.example.myplayer.ui.theme.brutalistShadow

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myplayer.data.auth.DesktopBrowserCookieCapture
import com.example.myplayer.data.youtube.YouTubeIntegrationManager
import com.example.myplayer.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.awt.Desktop
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun YouTubeLoginDialog(
    youtubeManager: YouTubeIntegrationManager,
    onDismiss: () -> Unit,
    onLoginSuccess: (String) -> Unit,
    initialTab: Int = 0
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) } // 0 = Auto Sign-In, 1 = Import Playlist Link, 2 = Paste Cookie
    var statusText by remember { mutableStateOf<String?>(null) }
    val tokenFetchStarted = remember { AtomicBoolean(false) }
    var activeCaptureJob by remember { mutableStateOf<Job?>(null) }

    var loginError by remember { mutableStateOf<String?>(null) }
    var lastCookieAttempt by remember { mutableStateOf<String?>(null) }
    var browserLaunchFailed by remember { mutableStateOf(false) }

    var cookieInput by remember { mutableStateOf("") }
    var delegatedSessionIdInput by remember { mutableStateOf("") }
    var sessionIndexInput by remember { mutableStateOf("0") }
    var playlistUrlInput by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current

    val ytRed = Color(0xFFFF0033)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface

    DisposableEffect(Unit) {
        onDispose {
            activeCaptureJob?.cancel()
            activeCaptureJob = null
        }
    }

    fun startCookieLogin(
        rawCookies: String,
        loadingMessage: String,
        delegatedSessionId: String? = delegatedSessionIdInput.trim().ifBlank { null },
        sessionIndex: String? = sessionIndexInput.trim().ifBlank { null }
    ) {
        if (!tokenFetchStarted.compareAndSet(false, true)) return
        loginError = null
        statusText = loadingMessage
        scope.launch {
            try {
                youtubeManager.completeLoginWithCookies(
                    rawCookieInput = rawCookies,
                    delegatedSessionId = delegatedSessionId,
                    sessionIndex = sessionIndex
                )
                    .onSuccess { accountName ->
                        Toast.makeText(
                            context,
                            "YouTube Music Connected ($accountName)! Syncing playlists & AI recommendations...",
                            Toast.LENGTH_LONG
                        ).show()
                        onLoginSuccess(accountName)
                        onDismiss()
                    }
                    .onFailure { err ->
                        statusText = null
                        val userMsg = com.example.myplayer.playback.userErrorMessage(
                            "Couldn't sign in to YouTube Music. Please try again.",
                            err
                        )
                        loginError = userMsg
                        Toast.makeText(
                            context,
                            userMsg,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            } catch (e: Exception) {
                statusText = null
                loginError = com.example.myplayer.playback.userErrorMessage(
                    "Couldn't sign in to YouTube Music. Please try again.",
                    e
                )
            } finally {
                tokenFetchStarted.set(false)
            }
        }
    }

    fun startPlaylistUrlImport(urlOrId: String) {
        if (!tokenFetchStarted.compareAndSet(false, true)) return
        loginError = null
        statusText = "Importing YouTube playlist & training AI..."
        scope.launch {
            try {
                youtubeManager.importPlaylistByUrl(urlOrId)
                    .onSuccess { (title, count) ->
                        Toast.makeText(
                            context,
                            "Imported '$title' ($count songs) from YouTube!",
                            Toast.LENGTH_LONG
                        ).show()
                        onLoginSuccess("$title ($count songs)")
                        onDismiss()
                    }
                    .onFailure { err ->
                        statusText = null
                        loginError = com.example.myplayer.playback.userErrorMessage(
                            "Couldn't import YouTube playlist. Check the link and try again.",
                            err
                        )
                    }
            } catch (e: Exception) {
                statusText = null
                loginError = com.example.myplayer.playback.userErrorMessage(
                    "Couldn't import YouTube playlist. Check the link and try again.",
                    e
                )
            } finally {
                tokenFetchStarted.set(false)
            }
        }
    }

    fun openLoginInBrowser() {
        scope.launch(Dispatchers.IO) {
            val opened = try {
                val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
                if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
                    desktop.browse(URI(YouTubeIntegrationManager.LOGIN_URL))
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
            if (!opened) {
                withContext(Dispatchers.Main) { browserLaunchFailed = true }
            }
        }
    }

    fun startAutoBrowserLogin() {
        if (activeCaptureJob?.isActive == true || tokenFetchStarted.get()) return
        loginError = null
        statusText = "Starting automatic browser sign-in..."
        val client = runCatching { AppContainer.get(OkHttpClient::class.java) }.getOrNull()
        activeCaptureJob = scope.launch {
            try {
                DesktopBrowserCookieCapture.captureYouTubeSession(
                    okHttpClient = client,
                    onStatus = { statusText = it }
                ).onSuccess { captured ->
                    lastCookieAttempt = captured.cookieHeader
                    statusText = null
                    startCookieLogin(
                        rawCookies = captured.cookieHeader,
                        loadingMessage = "Session captured! Connecting YouTube Music..."
                    )
                }.onFailure { err ->
                    statusText = null
                    loginError = err.message ?: "Automatic browser sign-in did not complete. Try again or use Paste Cookie."
                }
            } catch (_: CancellationException) {
                statusText = null
            } finally {
                activeCaptureJob = null
            }
        }
    }

    fun cancelAutoBrowserLogin() {
        activeCaptureJob?.cancel()
        activeCaptureJob = null
        statusText = null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .width(540.dp)
                .padding(8.dp)
                .clip(themeShape(24.dp))
                .background(surfaceColor)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Connect YouTube Music",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = onSurfaceColor
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = onSurfaceColor)
                }
            }

            // Mode Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0; loginError = null },
                    label = { Text("Auto Sign-In", fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ytRed,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { cancelAutoBrowserLogin(); selectedTab = 1; loginError = null },
                    label = { Text("Playlist Link", fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ytRed,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = selectedTab == 2,
                    onClick = { cancelAutoBrowserLogin(); selectedTab = 2; loginError = null },
                    label = { Text("Paste Cookie", fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ytRed,
                        selectedLabelColor = Color.White
                    )
                )
            }

            if (statusText != null) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = ytRed
                )
            }

            when (selectedTab) {
                0 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = themeShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "Automatic 1-Click Browser Sign-In:",
                                    fontWeight = FontWeight.Bold,
                                    color = onSurfaceColor,
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "1. Click 'Sign In Automatically' — a clean browser popup opens Google / YouTube Music.\n" +
                                    "2. Sign in to your Google account and wait for YouTube Music to load.\n" +
                                    "3. MyPlayer automatically captures your session cookies and syncs your playlists & AI recommendations!",
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { startAutoBrowserLogin() },
                                enabled = statusText == null,
                                modifier = Modifier.weight(1f),
                                shape = themeShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ytRed,
                                    contentColor = Color.White
                                )
                            ) {
                                Text(
                                    if (activeCaptureJob?.isActive == true) "Waiting for Sign-In..." else "Sign In Automatically",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }

                            if (activeCaptureJob?.isActive == true) {
                                OutlinedButton(
                                    onClick = { cancelAutoBrowserLogin() },
                                    shape = themeShape(12.dp)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Using Brand Account or manual cookie?",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    cancelAutoBrowserLogin()
                                    selectedTab = 2
                                    loginError = null
                                }
                            ) {
                                Text("Paste Cookie Manually", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (statusText != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                CircularProgressIndicator(color = ytRed, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(statusText!!, fontSize = 12.sp, color = onSurfaceColor)
                            }
                        }

                        loginError?.let { errMsg ->
                            Surface(
                                shape = themeShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Login failed: $errMsg",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (lastCookieAttempt != null) {
                                        TextButton(
                                            onClick = {
                                                lastCookieAttempt?.let { raw ->
                                                    startCookieLogin(raw, "Syncing YouTube Music profile...")
                                                }
                                            }
                                        ) { Text("Try Again", fontSize = 12.sp, color = ytRed) }
                                    }
                                    TextButton(onClick = { loginError = null }) {
                                        Text("Close", fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            shape = themeShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "Import Any YouTube or YouTube Music Playlist:",
                                    fontWeight = FontWeight.Bold,
                                    color = onSurfaceColor,
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "1. Copy any playlist link from YouTube or YouTube Music (e.g. https://music.youtube.com/playlist?list=PL...).\n" +
                                    "2. Paste it below and click 'Import Playlist'.\n" +
                                    "3. All songs will be imported into your Library Playlists & used to train your AI recommendations!",
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = playlistUrlInput,
                            onValueChange = { playlistUrlInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("YouTube / YT Music Playlist URL or ID") },
                            placeholder = { Text("https://music.youtube.com/playlist?list=PL...") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ytRed,
                                cursorColor = ytRed
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboardManager.getText()?.text?.let { text ->
                                        playlistUrlInput = text.trim()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = themeShape(12.dp)
                            ) {
                                Text("Paste Link")
                            }

                            Button(
                                onClick = {
                                    if (playlistUrlInput.isNotBlank()) {
                                        startPlaylistUrlImport(playlistUrlInput.trim())
                                    }
                                },
                                enabled = playlistUrlInput.isNotBlank() && statusText == null,
                                colors = ButtonDefaults.buttonColors(containerColor = ytRed),
                                modifier = Modifier.weight(1f),
                                shape = themeShape(12.dp)
                            ) {
                                Text("Import Playlist", fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }

                        if (statusText != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                CircularProgressIndicator(color = ytRed, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(statusText!!, fontSize = 12.sp, color = onSurfaceColor)
                            }
                        }

                        loginError?.let { errMsg ->
                            Surface(
                                shape = themeShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        errMsg,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { loginError = null }) {
                                        Text("Close", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            shape = themeShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "How to get your YouTube Music cookie:",
                                    fontWeight = FontWeight.Bold,
                                    color = onSurfaceColor,
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "1. Open music.youtube.com in your browser and log in.\n" +
                                    "2. Open Developer Tools (F12) > Application > Cookies > https://music.youtube.com.\n" +
                                    "3. Copy the value of 'SAPISID' (or the full Cookie header from Network tab) and paste it below.",
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { openLoginInBrowser() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = themeShape(12.dp)
                        ) {
                            Text("Open YouTube Music in Browser", fontWeight = FontWeight.SemiBold)
                        }

                        if (browserLaunchFailed) {
                            Text(
                                "Browser could not be opened automatically. Open this URL in your browser:",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SelectionContainer {
                                Text(
                                    text = YouTubeIntegrationManager.LOGIN_URL,
                                    fontSize = 12.sp,
                                    color = ytRed,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        OutlinedTextField(
                            value = cookieInput,
                            onValueChange = { cookieInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("YouTube Cookie or SAPISID") },
                            placeholder = { Text("SAPISID=...; __Secure-3PAPISID=...") },
                            singleLine = false,
                            maxLines = 4,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ytRed,
                                cursorColor = ytRed
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = delegatedSessionIdInput,
                                onValueChange = { delegatedSessionIdInput = it },
                                modifier = Modifier.weight(1.4f),
                                label = { Text("Brand Account Page ID (optional)") },
                                placeholder = { Text("X-Goog-PageId") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ytRed,
                                    cursorColor = ytRed
                                )
                            )
                            OutlinedTextField(
                                value = sessionIndexInput,
                                onValueChange = { sessionIndexInput = it },
                                modifier = Modifier.weight(0.6f),
                                label = { Text("Auth User Index") },
                                placeholder = { Text("0") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ytRed,
                                    cursorColor = ytRed
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboardManager.getText()?.text?.let { text ->
                                        cookieInput = text.trim()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = themeShape(12.dp)
                            ) {
                                Text("Paste from Clipboard")
                            }

                            Button(
                                onClick = {
                                    val clean = cookieInput.trim()
                                    if (clean.isNotBlank()) {
                                        lastCookieAttempt = clean
                                        startCookieLogin(clean, "Validating cookie & training AI Brain...")
                                    }
                                },
                                enabled = cookieInput.isNotBlank() && statusText == null,
                                colors = ButtonDefaults.buttonColors(containerColor = ytRed),
                                modifier = Modifier.weight(1f),
                                shape = themeShape(12.dp)
                            ) {
                                Text("Connect", fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }

                        if (statusText != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                CircularProgressIndicator(color = ytRed, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(statusText!!, fontSize = 12.sp, color = onSurfaceColor)
                            }
                        }

                        loginError?.let { errMsg ->
                            Surface(
                                shape = themeShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Validation failed: $errMsg",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { loginError = null }) {
                                        Text("Close", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

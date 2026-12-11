package com.example.myplayer.ui.screens.settings

import android.content.Context
import java.io.IOException
import java.net.UnknownHostException
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myplayer.data.backup.BackupRestoreManager
import com.example.myplayer.data.local.datastore.SettingsDataStore
import com.example.myplayer.data.local.prefs.PreferencesManager
import com.example.myplayer.data.update.NoInternetException
import com.example.myplayer.data.update.UpdateChecker
import com.example.myplayer.data.update.UpdateInfo
import com.example.myplayer.data.preferences.AudioPlaybackConfig
import com.example.myplayer.data.preferences.AudioSettingsRepository
import com.example.myplayer.data.preferences.ClarityPreset
import com.example.myplayer.data.preferences.StreamQuality
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface BackupRestoreState {
    object Idle : BackupRestoreState
    object Loading : BackupRestoreState
    data class Success(val message: String) : BackupRestoreState
    data class Error(val error: String) : BackupRestoreState
}

sealed interface ManualUpdateState {
    object Idle : ManualUpdateState
    object Checking : ManualUpdateState
    data class Available(val updateInfo: UpdateInfo) : ManualUpdateState
    object UpToDate : ManualUpdateState
    data class NoInternet(val message: String) : ManualUpdateState
    data class Error(val message: String) : ManualUpdateState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore,
    private val musicRepository: com.example.myplayer.data.repository.MusicRepository,
    private val preferencesManager: PreferencesManager,
    private val backupRestoreManager: BackupRestoreManager,
    val updateChecker: UpdateChecker,
    val inAppUpdateManager: com.example.myplayer.data.update.InAppUpdateManager,
    val sponsorBlockManager: com.example.myplayer.data.sponsorblock.SponsorBlockManager,
    val autoEqManager: com.example.myplayer.playback.dsp.AutoEqManager,
    val localCastManager: com.example.myplayer.cast.LocalCastManager,
    val spotifyManager: com.example.myplayer.data.spotify.SpotifyIntegrationManager,
    val youtubeManager: com.example.myplayer.data.youtube.YouTubeIntegrationManager,
    private val audioSettingsRepository: AudioSettingsRepository,
    val audioPlaybackStore: com.example.myplayer.data.preferences.AudioPlaybackStore,
    val audioFeatureManagers: com.example.myplayer.playback.AudioFeatureManagers,
    val musicController: com.example.myplayer.playback.MusicController,
    private val innertubeApi: com.example.myplayer.data.online.InnertubeApi,
    private val playedSongHistoryDao: com.example.myplayer.data.local.dao.PlayedSongHistoryDao,
    private val downloadedSongDao: com.example.myplayer.data.local.dao.DownloadedSongDao
) : ViewModel() {

    val audioConfig = audioSettingsRepository.configFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AudioPlaybackConfig())

    private val fifteenDaysCutoff = System.currentTimeMillis() - 15L * 24 * 60 * 60 * 1000L

    val playedHistory: kotlinx.coroutines.flow.StateFlow<List<com.example.myplayer.data.local.entity.PlayedSongHistoryEntity>> =
        playedSongHistoryDao
            .getPlayedHistory(fifteenDaysCutoff)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                playedSongHistoryDao.pruneOldHistory(fifteenDaysCutoff)
                val downloads = downloadedSongDao.getAllDownloadsSync()
                downloads.filter { it.downloadedAt >= fifteenDaysCutoff }.forEach { dl ->
                    playedSongHistoryDao.insertOrUpdate(
                        com.example.myplayer.data.local.entity.PlayedSongHistoryEntity(
                            id = dl.id,
                            title = dl.title,
                            artist = dl.artist,
                            thumbnailUrl = dl.thumbnailUrl,
                            durationMs = dl.durationMs,
                            isOnline = false,
                            playedAt = dl.downloadedAt
                        )
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("SettingsViewModel", "Failed to sync initial played history", e)
            }
        }
    }

    fun deletePlayedHistoryItem(id: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            playedSongHistoryDao.deleteById(id)
        }
    }

    fun clearPlayedHistory() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            playedSongHistoryDao.clearHistory()
        }
    }

    fun playHistorySong(song: com.example.myplayer.data.local.entity.PlayedSongHistoryEntity) {
        viewModelScope.launch {
            try {
                val dl = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    downloadedSongDao.getById(song.id)?.takeIf { java.io.File(it.localPath).exists() }
                }
                if (dl != null) {
                    val localEntity = com.example.myplayer.data.local.entity.SongEntity(
                        id = dl.id,
                        title = dl.title,
                        artist = dl.artist,
                        album = dl.album.ifBlank { "Downloaded" },
                        duration = dl.durationMs,
                        path = dl.localPath,
                        albumArt = dl.thumbnailUrl,
                        dateAdded = dl.downloadedAt,
                        videoId = dl.id
                    )
                    musicController.playSongs(listOf(localEntity), 0)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        playedSongHistoryDao.insertOrUpdate(
                            song.copy(playedAt = System.currentTimeMillis(), isOnline = false)
                        )
                    }
                } else {
                    val url = innertubeApi.getStreamUrl(song.id)
                    if (url != null) {
                        val onlineSong = com.example.myplayer.data.online.model.OnlineSong(
                            videoId = song.id,
                            title = song.title,
                            artist = song.artist,
                            thumbnailUrl = song.thumbnailUrl ?: "https://img.youtube.com/vi/${song.id}/hqdefault.jpg",
                            durationMs = song.durationMs,
                            streamUrl = url
                        )
                        musicController.playOnlineSong(onlineSong)
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            playedSongHistoryDao.insertOrUpdate(
                                song.copy(playedAt = System.currentTimeMillis(), isOnline = true)
                            )
                        }
                    } else {
                        _spotifySyncMessage.value = com.example.myplayer.playback.userErrorMessage(
                            "Couldn't play '${song.title}'.",
                            "Could not resolve stream URL"
                        )
                    }
                }
            } catch (e: Exception) {
                _spotifySyncMessage.value = com.example.myplayer.playback.userErrorMessage(
                    "Couldn't play this song. Please try again.",
                    e
                )
            }
        }
    }

    val isSpotifyLoggedIn = spotifyManager.isLoggedIn
    val spotifyUsername = spotifyManager.username
    val isSpotifySyncing = spotifyManager.isSyncing

    private val _spotifySyncMessage = MutableStateFlow<String?>(null)
    val spotifySyncMessage = _spotifySyncMessage.asStateFlow()

    fun clearSpotifySyncMessage() {
        _spotifySyncMessage.value = null
    }

    fun syncSpotify() {
        viewModelScope.launch {
            val res = spotifyManager.syncAllSpotifyLibraryAndPlaylists()
            res.onSuccess { result ->
                _spotifySyncMessage.value = "Synced ${result.playlistsCount} playlists & ${result.totalTracksSynced} songs from Spotify!"
            }.onFailure { e ->
                _spotifySyncMessage.value = "Spotify sync failed: ${e.message}"
            }
        }
    }

    fun syncSpotifyTaste() {
        syncSpotify()
    }

    fun importSpotifyPlaylist(urlOrId: String) {
        viewModelScope.launch {
            _spotifySyncMessage.value = "Importing Spotify playlist..."
            val res = spotifyManager.importPlaylistByUrl(urlOrId)
            res.onSuccess { (title, count) ->
                _spotifySyncMessage.value = "Imported '$title' ($count songs) from Spotify!"
            }.onFailure { e ->
                _spotifySyncMessage.value = "Failed to import playlist: ${e.message}"
            }
        }
    }

    val isYouTubeLoggedIn = youtubeManager.isLoggedIn
    val youtubeUsername = youtubeManager.username
    val isYouTubeSyncing = youtubeManager.isSyncing

    fun logoutSpotify() {
        spotifyManager.logout()
    }

    fun syncYouTube() {
        viewModelScope.launch {
            val res = youtubeManager.syncAllYouTubeLibraryAndPlaylists()
            res.onSuccess { result ->
                _spotifySyncMessage.value =
                    "Synced ${result.playlistsCount} YouTube playlists, ${result.likedSongsCount} liked songs & ${result.recommendationsCount} AI recommendations!"
            }.onFailure { e ->
                _spotifySyncMessage.value = "YouTube sync failed: ${e.message}"
            }
        }
    }

    fun importYouTubePlaylist(urlOrId: String) {
        viewModelScope.launch {
            _spotifySyncMessage.value = "Importing YouTube playlist..."
            val res = youtubeManager.importPlaylistByUrl(urlOrId)
            res.onSuccess { (title, count) ->
                _spotifySyncMessage.value = "Imported '$title' ($count songs) from YouTube!"
            }.onFailure { e ->
                _spotifySyncMessage.value = "Failed to import YouTube playlist: ${e.message}"
            }
        }
    }

    fun logoutYouTube() {
        youtubeManager.logout()
    }

    private val _backupState = MutableStateFlow<BackupRestoreState>(BackupRestoreState.Idle)
    val backupState = _backupState.asStateFlow()

    private val _restoreState = MutableStateFlow<BackupRestoreState>(BackupRestoreState.Idle)
    val restoreState = _restoreState.asStateFlow()

    private val _updateState = MutableStateFlow<ManualUpdateState>(ManualUpdateState.Idle)
    val updateState = _updateState.asStateFlow()

    val isAutoplayEnabled = settingsDataStore.isAutoplayEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val downloadFolderUri = preferencesManager.downloadFolderUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val localFolders = musicRepository.getAllFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localSongsCount = musicRepository.getAllSongs().map { songs ->
        songs.count { !it.path.startsWith("online://") && !it.id.startsWith("spotify:") }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _isScanningLocal = MutableStateFlow(false)
    val isScanningLocal = _isScanningLocal.asStateFlow()

    fun addLocalMusicFolder(uri: String, name: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _isScanningLocal.value = true
            try {
                musicRepository.addFolder(uri, name)
                _spotifySyncMessage.value = "Added local music folder '$name' & scanned audio files!"
            } catch (e: Exception) {
                _spotifySyncMessage.value = "Failed to scan folder: ${e.message}"
            } finally {
                _isScanningLocal.value = false
            }
        }
    }

    fun removeLocalMusicFolder(folder: com.example.myplayer.data.local.entity.FolderEntity) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            musicRepository.removeFolder(folder)
            _spotifySyncMessage.value = "Removed folder '${folder.name}'."
        }
    }

    fun rescanLocalMusic() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _isScanningLocal.value = true
            try {
                musicRepository.rescanAllFolders()
                _spotifySyncMessage.value = "Scanned local storage for audio files! Open Library > Local Files to play."
            } catch (e: Exception) {
                _spotifySyncMessage.value = "Local scan failed: ${e.message}"
            } finally {
                _isScanningLocal.value = false
            }
        }
    }

    val userName = settingsDataStore.userName
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Alex Rivera")

    // Smart Playback Essentials & Desktop Widget/Tray Preferences
    val zeroVolumeAutoPause = settingsDataStore.zeroVolumeAutoPause
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val resumeOnBluetoothConnect = settingsDataStore.resumeOnBluetoothConnect
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val sleepTimerFadeSeconds = settingsDataStore.sleepTimerFadeSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 45)
    val sleepTimerStopAfterSong = settingsDataStore.sleepTimerStopAfterSong
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val sleepTimerScheduleEnabled = settingsDataStore.sleepTimerScheduleEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val sleepTimerScheduleMode = settingsDataStore.sleepTimerScheduleMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "daily")
    val sleepTimerScheduleTime = settingsDataStore.sleepTimerScheduleTime
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "23:00")
    val sleepTimerScheduleMinutes = settingsDataStore.sleepTimerScheduleMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 30)
    val floatingWidgetStyle = settingsDataStore.floatingWidgetStyle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "wide")
    val floatingWidgetPinned = settingsDataStore.floatingWidgetPinned
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val minimizeToTray = settingsDataStore.minimizeToTray
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setZeroVolumeAutoPause(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setZeroVolumeAutoPause(enabled) }
    }

    fun setResumeOnBluetoothConnect(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setResumeOnBluetoothConnect(enabled) }
    }

    fun setSleepTimerFadeSeconds(seconds: Int) {
        viewModelScope.launch { settingsDataStore.setSleepTimerFadeSeconds(seconds) }
    }

    fun setSleepTimerStopAfterSong(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setSleepTimerStopAfterSong(enabled) }
    }

    fun setSleepTimerScheduleEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setSleepTimerScheduleEnabled(enabled) }
    }

    fun setSleepTimerScheduleMode(mode: String) {
        viewModelScope.launch { settingsDataStore.setSleepTimerScheduleMode(mode) }
    }

    fun setSleepTimerScheduleTime(timeHHmm: String) {
        viewModelScope.launch { settingsDataStore.setSleepTimerScheduleTime(timeHHmm) }
    }

    fun setSleepTimerScheduleMinutes(minutes: Int) {
        viewModelScope.launch { settingsDataStore.setSleepTimerScheduleMinutes(minutes) }
    }

    fun setFloatingWidgetStyle(style: String) {
        viewModelScope.launch { settingsDataStore.setFloatingWidgetStyle(style) }
    }

    fun setFloatingWidgetPinned(pinned: Boolean) {
        viewModelScope.launch { settingsDataStore.setFloatingWidgetPinned(pinned) }
    }

    fun setMinimizeToTray(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setMinimizeToTray(enabled) }
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setAutoplayEnabled(enabled)
        }
    }

    fun setUserName(name: String) {
        viewModelScope.launch {
            settingsDataStore.setUserName(name)
        }
    }

    fun setDownloadFolder(uri: String?) {
        viewModelScope.launch {
            preferencesManager.setDownloadFolderUri(uri)
        }
    }

    fun updateWifiQuality(quality: StreamQuality) {
        viewModelScope.launch { audioSettingsRepository.updateWifiQuality(quality) }
    }

    fun updateMobileQuality(quality: StreamQuality) {
        viewModelScope.launch { audioSettingsRepository.updateMobileQuality(quality) }
    }

    fun updateClarityPreset(preset: ClarityPreset) {
        viewModelScope.launch { audioSettingsRepository.updateClarityPreset(preset) }
    }

    fun updateTrueDolby(enabled: Boolean, width: Float = 0.45f) {
        viewModelScope.launch { audioSettingsRepository.updateTrueDolby(enabled, width) }
    }

    fun updateLoudness(enabled: Boolean, gainMb: Int = 600) {
        viewModelScope.launch { audioSettingsRepository.updateLoudness(enabled, gainMb) }
    }

    fun updateSkipSilence(enabled: Boolean) {
        viewModelScope.launch { audioSettingsRepository.updateSkipSilence(enabled) }
    }

    fun resetStates() {
        _backupState.value = BackupRestoreState.Idle
        _restoreState.value = BackupRestoreState.Idle
    }

    fun checkForUpdates() {
        _updateState.value = ManualUpdateState.Checking
        viewModelScope.launch {
            try {
                if (!updateChecker.isOnline()) {
                    _updateState.value = ManualUpdateState.NoInternet(
                        "No internet connection. Please turn off Airplane Mode or connect to Wi-Fi / mobile data and try again."
                    )
                    return@launch
                }
                val update = updateChecker.checkForUpdate()
                if (update != null) {
                    _updateState.value = ManualUpdateState.Available(update)
                } else {
                    _updateState.value = ManualUpdateState.UpToDate
                }
            } catch (e: NoInternetException) {
                _updateState.value = ManualUpdateState.NoInternet(
                    e.message ?: "No internet connection detected."
                )
            } catch (e: UnknownHostException) {
                _updateState.value = ManualUpdateState.NoInternet(
                    "Unable to reach GitHub. Please check your internet connection or turn off Airplane Mode."
                )
            } catch (e: Exception) {
                val errorMsg = when {
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
                        "No internet connection. Please turn off Airplane Mode or check your network."
                    e.message?.contains("rate limit", ignoreCase = true) == true ->
                        "GitHub rate limit reached. Please try again later."
                    else ->
                        e.message ?: "Failed to check for updates. Please try again later."
                }
                _updateState.value = ManualUpdateState.Error(errorMsg)
            }
        }
    }

    fun resetUpdateState() {
        _updateState.value = ManualUpdateState.Idle
    }

    fun exportBackup(uri: Uri) {
        _backupState.value = BackupRestoreState.Loading
        viewModelScope.launch {
            try {
                val json = backupRestoreManager.generateBackup()
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(json.toByteArray(Charsets.UTF_8))
                }
                _backupState.value = BackupRestoreState.Success("Backup created successfully!")
            } catch (e: Exception) {
                _backupState.value = BackupRestoreState.Error(e.message ?: "Failed to write backup file")
            }
        }
    }

    fun importBackup(uri: Uri) {
        _restoreState.value = BackupRestoreState.Loading
        viewModelScope.launch {
            try {
                val json = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader().use { it.readText() }
                } ?: throw IOException("Could not read backup file")
                
                backupRestoreManager.restoreBackup(json)
                _restoreState.value = BackupRestoreState.Success("Backup restored successfully!")
            } catch (e: Exception) {
                _restoreState.value = BackupRestoreState.Error(e.message ?: "Failed to restore backup file")
            }
        }
    }
}



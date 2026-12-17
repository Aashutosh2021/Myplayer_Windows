package com.example.myplayer.stems.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myplayer.stems.data.StemCacheManager
import com.example.myplayer.stems.data.StemGesturePresetStore
import com.example.myplayer.stems.data.StemModelDownloader
import com.example.myplayer.stems.engine.StemPlaybackMixer
import com.example.myplayer.stems.engine.StemSeparationCoordinator
import com.example.myplayer.stems.engine.StemSeparationService
import com.example.myplayer.stems.model.SeparatedStemTrack
import com.example.myplayer.stems.model.StemGestureLoopMode
import com.example.myplayer.stems.model.StemGesturePreset
import com.example.myplayer.stems.model.StemManualPath
import com.example.myplayer.stems.model.StemMixPreset
import com.example.myplayer.stems.model.StemMixState
import com.example.myplayer.stems.model.StemModelTier
import com.example.myplayer.stems.model.StemRecordedGesture
import com.example.myplayer.stems.model.StemSeparationState
import com.example.myplayer.stems.model.StemSpatial8dConfig
import com.example.myplayer.stems.model.StemSpatialMotionMode
import com.example.myplayer.stems.model.StemSpatialPoint
import com.example.myplayer.stems.model.StemSpatialTelemetry
import com.example.myplayer.stems.model.StemType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import javax.inject.Inject

/**
 * ViewModel connecting [StemStudioScreen] & [StemMixerBottomSheet] to
 * [StemSeparationCoordinator], [StemPlaybackMixer], [StemModelDownloader], and [StemCacheManager].
 */
@HiltViewModel
class StemViewModel @Inject constructor(
    private val context: Context,
    private val coordinator: StemSeparationCoordinator,
    private val mixer: StemPlaybackMixer,
    private val modelDownloader: StemModelDownloader,
    private val cacheManager: StemCacheManager,
    private val gesturePresetStore: StemGesturePresetStore
) : ViewModel() {

    val separationState: StateFlow<StemSeparationState> = coordinator.state
    val mixState: StateFlow<StemMixState> = mixer.mixState
    val spatial8dConfig: StateFlow<StemSpatial8dConfig> = mixer.spatial8dConfig
    val spatialTelemetry: StateFlow<StemSpatialTelemetry> = mixer.spatialTelemetry
    val isPlaying: StateFlow<Boolean> = mixer.isPlaying
    val positionMs: StateFlow<Long> = mixer.positionMs
    val durationMs: StateFlow<Long> = mixer.durationMs

    private val _selectedTier = MutableStateFlow(modelDownloader.recommendedTier())
    val selectedTier: StateFlow<StemModelTier> = _selectedTier.asStateFlow()

    private val _downloadedTiers = MutableStateFlow(scanDownloadedTiers())
    val downloadedTiers: StateFlow<Set<StemModelTier>> = _downloadedTiers.asStateFlow()

    private val _savedTracks = MutableStateFlow<List<SeparatedStemTrack>>(emptyList())
    val savedTracks: StateFlow<List<SeparatedStemTrack>> = _savedTracks.asStateFlow()

    private val _gesturePresets = MutableStateFlow<List<StemGesturePreset>>(emptyList())
    val gesturePresets: StateFlow<List<StemGesturePreset>> = _gesturePresets.asStateFlow()

    private var modelDownloadJob: Job? = null

    init {
        refreshSavedTracks()
        _gesturePresets.value = gesturePresetStore.loadPresets()
        gesturePresetStore.loadActiveState()?.let { saved ->
            mixer.restoreSavedManual3dState(saved.manualPositions, saved.recordedGestures)
        }
    }

    fun refreshSavedTracks() {
        _savedTracks.value = scanAllSavedTracks()
    }

    fun loadSavedTrack(track: SeparatedStemTrack) {
        coordinator.updateState(StemSeparationState.Ready(track))
        mixer.loadTrack(track, autoPlay = true)
    }

    /** Deletes ONLY the specified song's saved 4 stems without touching any other saved song. */
    fun deleteSavedTrack(trackId: String) {
        val currentReady = separationState.value as? StemSeparationState.Ready
        if (currentReady?.track?.trackId == trackId || mixer.activeTrack.value?.trackId == trackId) {
            mixer.stop()
            coordinator.reset()
        }
        cacheManager.deleteTrackCache(trackId)
        refreshSavedTracks()
    }

    fun clearAllSavedTracks() = clearCache()

    fun trackSizeMb(track: SeparatedStemTrack): Float {
        val bytes = track.stemFiles.values.sumOf { if (it.exists()) it.length() else 0L }
        return bytes / (1024f * 1024f)
    }

    private fun scanDownloadedTiers(): Set<StemModelTier> {
        return StemModelTier.entries.filter { modelDownloader.isModelDownloaded(it) }.toSet()
    }

    fun selectTier(tier: StemModelTier) {
        _selectedTier.value = tier
    }

    fun recommendedTier(): StemModelTier = modelDownloader.recommendedTier()
    fun isModelDownloaded(tier: StemModelTier): Boolean = tier in _downloadedTiers.value
    fun deviceRamMb(): Int = modelDownloader.getDeviceTotalRamMb()
    fun cacheSizeMb(): Float = cacheManager.totalCacheBytes() / (1024f * 1024f)

    fun downloadSelectedModel(tier: StemModelTier = _selectedTier.value) {
        if (modelDownloader.isModelDownloaded(tier)) {
            _downloadedTiers.value = scanDownloadedTiers()
            return
        }
        modelDownloadJob?.cancel()
        modelDownloadJob = viewModelScope.launch {
            try {
                coordinator.updateState(StemSeparationState.DownloadingModel(tier, 0f))
                modelDownloader.ensureModelDownloaded(tier) { progress ->
                    coordinator.updateState(StemSeparationState.DownloadingModel(tier, progress))
                }
                _downloadedTiers.value = scanDownloadedTiers()
                coordinator.reset()
            } catch (_: CancellationException) {
                coordinator.reset()
            } catch (e: Exception) {
                coordinator.updateState(
                    StemSeparationState.Error(
                        "Model download failed: ${e.message ?: "Check internet connection & hosted model URL."}"
                    )
                )
            }
        }
    }

    fun deleteModel(tier: StemModelTier) {
        modelDownloader.deleteModel(tier)
        _downloadedTiers.value = scanDownloadedTiers()
    }

    fun checkCachedOrStart(
        context: Context,
        trackId: String,
        title: String,
        artist: String,
        sourceUri: String
    ) {
        val cached = findCachedTrack(trackId, title, artist)
        if (cached != null) {
            coordinator.updateState(StemSeparationState.Ready(cached))
            mixer.loadTrack(cached, autoPlay = true)
            refreshSavedTracks()
            return
        }
        val tier = _selectedTier.value
        if (!modelDownloader.isModelDownloaded(tier)) {
            modelDownloadJob?.cancel()
            modelDownloadJob = viewModelScope.launch {
                try {
                    coordinator.updateState(StemSeparationState.DownloadingModel(tier, 0f))
                    modelDownloader.ensureModelDownloaded(tier) { progress ->
                        coordinator.updateState(StemSeparationState.DownloadingModel(tier, progress))
                    }
                    _downloadedTiers.value = scanDownloadedTiers()
                    StemSeparationService.startSeparation(
                        context = context,
                        trackId = trackId,
                        title = title,
                        artist = artist,
                        sourceUri = sourceUri,
                        tier = tier
                    )
                } catch (_: CancellationException) {
                    coordinator.reset()
                } catch (e: Exception) {
                    coordinator.updateState(
                        StemSeparationState.Error(
                            "Model download failed: ${e.message ?: "Check internet connection & hosted model URL."}"
                        )
                    )
                }
            }
            return
        }
        StemSeparationService.startSeparation(
            context = context,
            trackId = trackId,
            title = title,
            artist = artist,
            sourceUri = sourceUri,
            tier = tier
        )
    }

    fun onTrackReady() {
        val ready = separationState.value as? StemSeparationState.Ready ?: return
        refreshSavedTracks()
        if (mixer.activeTrack.value?.trackId != ready.track.trackId) {
            mixer.loadTrack(ready.track, autoPlay = true)
        }
    }

    fun syncSelectedTrack(trackId: String, title: String = "", artist: String = "") {
        refreshSavedTracks()
        if (trackId.isBlank() && title.isBlank()) return
        val matched = findCachedTrack(trackId, title, artist)
        when (val current = separationState.value) {
            is StemSeparationState.Ready -> {
                val sameCurrent = current.track.trackId == trackId ||
                    (matched != null && matched.trackId == current.track.trackId)
                if (!sameCurrent) {
                    mixer.stop()
                    if (matched != null) {
                        coordinator.updateState(StemSeparationState.Ready(matched))
                    } else {
                        coordinator.reset()
                    }
                }
            }
            is StemSeparationState.Idle, is StemSeparationState.Error -> {
                if (matched != null) {
                    coordinator.updateState(StemSeparationState.Ready(matched))
                }
            }
            else -> Unit
        }
    }

    fun cancelSeparation(context: Context) {
        modelDownloadJob?.cancel()
        modelDownloadJob = null
        StemSeparationService.cancelSeparation(context)
        coordinator.reset()
    }

    fun togglePlayPause() = mixer.togglePlayPause()
    fun seekTo(ms: Long) = mixer.seekTo(ms)
    fun setStemGain(type: StemType, gain: Float) = mixer.setStemGain(type, gain)
    fun toggleMute(type: StemType) = mixer.toggleMute(type)
    fun toggleSolo(type: StemType) = mixer.toggleSolo(type)
    fun applyPreset(preset: StemMixPreset) = mixer.applyPreset(preset)

    fun setSpatial8dEnabled(enabled: Boolean) = mixer.setSpatial8dEnabled(enabled)
    fun setSpatial8dMode(mode: StemSpatialMotionMode) = mixer.setSpatial8dMode(mode)
    fun setSpatial8dSpeed(speedHz: Float) = mixer.setSpatial8dSpeed(speedHz)
    fun setSpatial8dDepth(depth: Float) = mixer.setSpatial8dDepth(depth)
    fun setSpatial8dRoomAmbience(roomAmbience: Float) = mixer.setSpatial8dRoomAmbience(roomAmbience)
    fun setSpatial8dSwapLeftRight(swap: Boolean) = mixer.setSpatial8dSwapLeftRight(swap)
    fun setStemManualPath(stem: StemType, path: StemManualPath) = mixer.setStemManualPath(stem, path)
    fun resetManualSpatialPaths() = mixer.resetManualSpatialPaths()

    private fun persistActiveManual3dState() {
        val cfg = mixer.spatial8dConfig.value
        gesturePresetStore.saveActiveState(cfg.manualPositions, cfg.recordedGestures)
    }

    fun setStemManualPosition(stem: StemType, point: StemSpatialPoint) {
        mixer.setStemManualPosition(stem, point)
        persistActiveManual3dState()
    }

    fun captureAndMoveStem(stem: StemType, point: StemSpatialPoint) {
        mixer.captureAndMoveStem(stem, point)
        persistActiveManual3dState()
    }

    fun resetManualSpatialPositions() {
        mixer.resetManualSpatialPositions()
        persistActiveManual3dState()
    }

    fun setStemRecordedGesture(stem: StemType, gesture: StemRecordedGesture) {
        mixer.setStemRecordedGesture(stem, gesture)
        persistActiveManual3dState()
    }

    fun updateStemGestureSettings(
        stem: StemType,
        loopMode: StemGestureLoopMode? = null,
        speedMultiplier: Float? = null
    ) {
        mixer.updateStemGestureSettings(stem, loopMode, speedMultiplier)
        persistActiveManual3dState()
    }

    fun clearStemRecordedGesture(stem: StemType) {
        mixer.clearStemRecordedGesture(stem)
        persistActiveManual3dState()
    }

    fun saveCurrentAsGesturePreset(name: String) {
        val cfg = mixer.spatial8dConfig.value
        _gesturePresets.value = gesturePresetStore.savePreset(
            name = name,
            manualPositions = cfg.manualPositions,
            recordedGestures = cfg.recordedGestures
        )
    }

    fun applyGesturePreset(preset: StemGesturePreset) {
        mixer.applyGesturePreset(preset)
        persistActiveManual3dState()
    }

    fun deleteGesturePreset(presetId: String) {
        _gesturePresets.value = gesturePresetStore.deletePreset(presetId)
    }

    /**
     * Exports a single separated stem WAV file to `~/Music/MyPlayer_Stems/` on Windows Desktop.
     */
    fun exportStemToMusic(
        trackId: String,
        trackTitle: String,
        stem: StemType,
        onResult: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val track = findCachedTrack(trackId, trackTitle)
                        ?: throw IllegalStateException("Separated stem not found in cache.")
                    val srcFile = track.stemFiles[stem]
                        ?.takeIf { it.exists() && it.length() > 44L }
                        ?: throw IllegalStateException("${stem.label} stem file is missing.")

                    val cleanTitle = trackTitle
                        .replace(Regex("[^a-zA-Z0-9._ -]"), "")
                        .trim()
                        .take(40)
                        .ifBlank { "MyPlayer_Track" }
                    val fileName = "${cleanTitle}_${stem.shortLabel}.wav"
                    val outDir = File(System.getProperty("user.home"), "Music/MyPlayer_Stems").apply { mkdirs() }
                    val dest = File(outDir, fileName)
                    srcFile.copyTo(dest, overwrite = true)
                    dest.absolutePath
                }
            }
            onResult(result)
        }
    }

    fun clearCache() {
        mixer.stop()
        cacheManager.clearAll()
        coordinator.reset()
        refreshSavedTracks()
    }

    private fun scanAllSavedTracks(): List<SeparatedStemTrack> {
        val stemsRoot = File(context.cacheDir, "stems")
        val dirs = stemsRoot.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        val results = ArrayList<Pair<Long, SeparatedStemTrack>>()
        for (dir in dirs) {
            val metaFile = File(dir, "meta.json")
            if (!metaFile.exists()) continue
            val track = runCatching {
                val json = JSONObject(metaFile.readText(Charsets.UTF_8))
                if (json.optInt("pipelineVersion", 1) < 2) return@runCatching null
                val files = StemType.ORDERED.associateWith { File(dir, it.fileName) }
                val candidate = SeparatedStemTrack(
                    trackId = json.optString("trackId", dir.name),
                    title = json.optString("title", "Track"),
                    artist = json.optString("artist", ""),
                    durationMs = json.optLong("durationMs", 0L),
                    sampleRateHz = json.optInt("sampleRateHz", 44100),
                    stemFiles = files
                )
                if (candidate.allFilesExist()) candidate else null
            }.getOrNull() ?: continue
            val ts = metaFile.lastModified().takeIf { it > 0L } ?: dir.lastModified()
            results.add(ts to track)
        }
        return results.sortedByDescending { it.first }.map { it.second }
    }

    private fun findCachedTrack(
        trackId: String,
        title: String = "",
        artist: String = ""
    ): SeparatedStemTrack? {
        if (trackId.isNotBlank()) {
            cacheManager.getCachedTrack(trackId)?.let { return it }
        }
        val normTitle = normalizeKey(title)
        if (normTitle.isBlank() || normTitle == "no song selected" || normTitle == "track") return null
        val normArtist = normalizeKey(artist)
        val genericArtists = setOf("", "local artist", "local pc audio", "device audio", "unknown", "unknown artist", "saved stems")
        val allSaved = scanAllSavedTracks()
        if (normArtist !in genericArtists) {
            allSaved.firstOrNull {
                normalizeKey(it.title) == normTitle && normalizeKey(it.artist) == normArtist
            }?.let { return it }
        }
        return allSaved.firstOrNull { normalizeKey(it.title) == normTitle }
    }

    private fun normalizeKey(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9\\u0900-\\u097F]+"), " ").trim()

    override fun onCleared() {
        modelDownloadJob?.cancel()
        mixer.pause()
        super.onCleared()
    }
}

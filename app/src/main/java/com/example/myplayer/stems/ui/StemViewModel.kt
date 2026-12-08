package com.example.myplayer.stems.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myplayer.stems.data.StemCacheManager
import com.example.myplayer.stems.data.StemModelDownloader
import com.example.myplayer.stems.engine.StemPlaybackMixer
import com.example.myplayer.stems.engine.StemSeparationCoordinator
import com.example.myplayer.stems.engine.StemSeparationService
import com.example.myplayer.stems.model.StemMixPreset
import com.example.myplayer.stems.model.StemMixState
import com.example.myplayer.stems.model.StemModelTier
import com.example.myplayer.stems.model.StemSeparationState
import com.example.myplayer.stems.model.StemType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel connecting [StemStudioScreen] & [StemMixerBottomSheet] to
 * [StemSeparationCoordinator], [StemPlaybackMixer], [StemModelDownloader], and [StemCacheManager].
 */
@HiltViewModel
class StemViewModel @Inject constructor(
    private val coordinator: StemSeparationCoordinator,
    private val mixer: StemPlaybackMixer,
    private val modelDownloader: StemModelDownloader,
    private val cacheManager: StemCacheManager
) : ViewModel() {

    val separationState: StateFlow<StemSeparationState> = coordinator.state
    val mixState: StateFlow<StemMixState> = mixer.mixState
    val isPlaying: StateFlow<Boolean> = mixer.isPlaying
    val positionMs: StateFlow<Long> = mixer.positionMs
    val durationMs: StateFlow<Long> = mixer.durationMs

    private val _selectedTier = MutableStateFlow(modelDownloader.recommendedTier())
    val selectedTier: StateFlow<StemModelTier> = _selectedTier.asStateFlow()

    private val _downloadedTiers = MutableStateFlow(scanDownloadedTiers())
    val downloadedTiers: StateFlow<Set<StemModelTier>> = _downloadedTiers.asStateFlow()

    private var modelDownloadJob: Job? = null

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
        val cached = cacheManager.getCachedTrack(trackId)
        if (cached != null) {
            coordinator.updateState(StemSeparationState.Ready(cached))
            mixer.loadTrack(cached, autoPlay = true)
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
        if (mixer.activeTrack.value?.trackId != ready.track.trackId) {
            mixer.loadTrack(ready.track, autoPlay = true)
        }
    }

    fun syncSelectedTrack(trackId: String) {
        if (trackId.isBlank()) return
        when (val current = separationState.value) {
            is StemSeparationState.Ready -> {
                if (current.track.trackId != trackId) {
                    mixer.stop()
                    val cached = cacheManager.getCachedTrack(trackId)
                    if (cached != null) {
                        coordinator.updateState(StemSeparationState.Ready(cached))
                    } else {
                        coordinator.reset()
                    }
                }
            }
            is StemSeparationState.Idle -> {
                cacheManager.getCachedTrack(trackId)?.let { cached ->
                    coordinator.updateState(StemSeparationState.Ready(cached))
                }
            }
            is StemSeparationState.Error -> {
                cacheManager.getCachedTrack(trackId)?.let { cached ->
                    coordinator.updateState(StemSeparationState.Ready(cached))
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

    fun clearCache() {
        mixer.stop()
        cacheManager.clearAll()
        coordinator.reset()
    }

    override fun onCleared() {
        modelDownloadJob?.cancel()
        mixer.pause()
        super.onCleared()
    }
}

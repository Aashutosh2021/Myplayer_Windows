package com.example.myplayer.stems.engine

import android.content.Context
import android.util.Log
import com.example.myplayer.di.AppContainer
import com.example.myplayer.stems.data.StemAudioDecoder
import com.example.myplayer.stems.data.StemCacheManager
import com.example.myplayer.stems.data.StemModelDownloader
import com.example.myplayer.stems.model.SeparatedStemTrack
import com.example.myplayer.stems.model.StemModelTier
import com.example.myplayer.stems.model.StemSeparationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared singleton state holder bridging [StemSeparationService] and the Compose Desktop UI.
 */
@Singleton
class StemSeparationCoordinator @Inject constructor() {
    private val _state = MutableStateFlow<StemSeparationState>(StemSeparationState.Idle)
    val state: StateFlow<StemSeparationState> = _state.asStateFlow()

    internal fun updateState(next: StemSeparationState) {
        _state.value = next
    }

    fun reset() {
        _state.value = StemSeparationState.Idle
    }
}

/**
 * Background coroutine runner executing local 4-Stem Separation on Windows Desktop
 * with streaming disk-backed OLA inference, RAM checks, and cancellation support.
 */
@Singleton
class StemSeparationService @Inject constructor(
    private val context: Context,
    private val coordinator: StemSeparationCoordinator,
    private val modelDownloader: StemModelDownloader,
    private val onnxSeparator: OnnxStemSeparator,
    private val cacheManager: StemCacheManager
) {
    companion object {
        private const val TAG = "StemSeparationService"

        fun startSeparation(
            @Suppress("UNUSED_PARAMETER") context: Context,
            trackId: String,
            title: String,
            artist: String,
            sourceUri: String,
            tier: StemModelTier
        ) {
            val service = AppContainer.get(StemSeparationService::class.java)
            if (service == null) {
                Log.e(TAG, "StemSeparationService not registered in AppContainer")
                return
            }
            service.start(trackId, title, artist, sourceUri, tier)
        }

        fun cancelSeparation(@Suppress("UNUSED_PARAMETER") context: Context) {
            AppContainer.get(StemSeparationService::class.java)?.cancel()
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null

    fun start(
        trackId: String,
        title: String,
        artist: String,
        sourceUri: String,
        tier: StemModelTier
    ) {
        if (trackId.isBlank() || sourceUri.isBlank()) {
            coordinator.updateState(StemSeparationState.Error("Cannot access audio stream for this track"))
            return
        }
        runPipeline(trackId, title.ifBlank { "Track" }, artist, sourceUri, tier)
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        coordinator.reset()
    }

    private fun runPipeline(
        trackId: String,
        title: String,
        artist: String,
        sourceUri: String,
        tier: StemModelTier
    ) {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            var decodedPcmFile: StemAudioDecoder.DecodedPcmFile? = null
            try {
                // 0. Check disk LRU cache first (0ms instant load)
                cacheManager.getCachedTrack(trackId)?.let { cached ->
                    coordinator.updateState(StemSeparationState.Ready(cached))
                    return@launch
                }

                // 1. Per-tier RAM safety check
                val availRamMb = modelDownloader.getAvailableRamMb()
                val minRequiredFreeMb = when (tier) {
                    StemModelTier.LITE_4GB -> 350
                    StemModelTier.BALANCED_6GB -> 850
                    StemModelTier.PRO_6GB_PLUS -> 1100
                }
                if (availRamMb < minRequiredFreeMb) {
                    val hint = if (tier != StemModelTier.LITE_4GB) {
                        " Switch to Lite 4-Stem (Compact) or close background apps."
                    } else {
                        " Close background apps and try again."
                    }
                    coordinator.updateState(
                        StemSeparationState.Error(
                            "Low free RAM (${availRamMb} MB available; ${tier.title} needs ~${minRequiredFreeMb} MB).$hint"
                        )
                    )
                    return@launch
                }

                // 2. Ensure ONNX model is downloaded & verified on disk
                val modelFile = modelDownloader.ensureModelDownloaded(tier) { p ->
                    coordinator.updateState(StemSeparationState.DownloadingModel(tier, p))
                }

                // 3. Stream-decode source audio to disk-backed 44.1 kHz Stereo Float32 PCM
                coordinator.updateState(StemSeparationState.Decoding(title, 0f))
                val pcmFile = StemAudioDecoder.decodeToStereoPcmFile(
                    context = context,
                    sourcePathOrUri = sourceUri,
                    targetSampleRateHz = tier.sampleRateHz
                ) { p ->
                    coordinator.updateState(StemSeparationState.Decoding(title, p))
                }
                decodedPcmFile = pcmFile

                // 4. Streaming disk-backed OLA 4-stem ONNX inference directly into 4 WAV files
                runCatching { System.gc() }
                coordinator.updateState(StemSeparationState.Separating(title, 0, 0, 0f))
                val outDir = cacheManager.trackDir(trackId)
                val freshAvailRamMb = modelDownloader.getAvailableRamMb()
                val separated = onnxSeparator.separateToWavFiles(
                    modelFile = modelFile,
                    tier = tier,
                    decodedPcm = pcmFile,
                    outputDir = outDir,
                    availRamMb = freshAvailRamMb
                ) { done, total ->
                    val frac = if (total > 0) done.toFloat() / total.toFloat() else 0f
                    coordinator.updateState(StemSeparationState.Separating(title, done, total, frac))
                }

                // 5. Commit LRU cache metadata & transition to Ready
                coordinator.updateState(StemSeparationState.SavingStems(title, 1f))
                val track = SeparatedStemTrack(
                    trackId = trackId,
                    title = title,
                    artist = artist,
                    durationMs = separated.durationMs,
                    sampleRateHz = separated.sampleRateHz,
                    stemFiles = separated.stemFiles
                )
                cacheManager.saveMetadata(track)
                coordinator.updateState(StemSeparationState.Ready(track))
            } catch (_: CancellationException) {
                Log.i(TAG, "Stem separation cancelled by user")
                coordinator.reset()
            } catch (oom: OutOfMemoryError) {
                Log.e(TAG, "OOM during stem separation", oom)
                val suggestion = if (tier != StemModelTier.LITE_4GB) {
                    "Switch to Lite 4-Stem (Compact ~91 MB) for low-memory separation."
                } else {
                    "Close background apps to free memory and try again."
                }
                coordinator.updateState(
                    StemSeparationState.Error("Not enough free memory for ${tier.title}. $suggestion")
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Stem separation failed", t)
                coordinator.updateState(
                    StemSeparationState.Error(t.message ?: "Stem separation failed on this PC")
                )
            } finally {
                runCatching { decodedPcmFile?.close() }
                runCatching { System.gc() }
            }
        }
    }
}

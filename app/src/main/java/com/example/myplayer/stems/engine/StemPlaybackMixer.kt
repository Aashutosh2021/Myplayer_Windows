package com.example.myplayer.stems.engine

import android.util.Log
import com.example.myplayer.stems.model.SeparatedStemTrack
import com.example.myplayer.stems.model.StemGestureLoopMode
import com.example.myplayer.stems.model.StemGesturePreset
import com.example.myplayer.stems.model.StemManualPath
import com.example.myplayer.stems.model.StemMixPreset
import com.example.myplayer.stems.model.StemMixState
import com.example.myplayer.stems.model.StemRecordedGesture
import com.example.myplayer.stems.model.StemSpatial8dConfig
import com.example.myplayer.stems.model.StemSpatialMotionMode
import com.example.myplayer.stems.model.StemSpatialPoint
import com.example.myplayer.stems.model.StemSpatialTelemetry
import com.example.myplayer.stems.model.StemType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sample-accurate, zero-drift 4-stem synchronized playback mixer for Windows Desktop.
 *
 * Reads all 4 separated stereo WAV files (32-bit IEEE Float or legacy 16-bit PCM) in lock-step
 * on a single Java Sound [SourceDataLine] clock so Vocals, Drums, Bass, and Music & BG stay
 * 100% phase-locked across play, pause, and seek. Applies 5 ms zipper-free gain smoothing, solo
 * presence makeup, subtle +1.25 dB @ 13.2 kHz high-shelf air restoration, a zero-THD 64-frame
 * lookahead peak envelope limiter, and TPDF-dithered 16-bit stereo output for universal Windows
 * WASAPI / DirectSound / USB DAC compatibility.
 */
@Singleton
class StemPlaybackMixer @Inject constructor() {

    companion object {
        private const val TAG = "StemPlaybackMixer"
        private const val WAV_HEADER_BYTES = 44L
        private const val BLOCK_FRAMES = 1024
        private const val LOOKAHEAD_FRAMES = 64
        private const val INV_PCM16_SCALE = 1f / 32768f
    }

    private data class WavFormatInfo(
        val audioFormat: Short,
        val sampleRate: Int,
        val blockAlign: Short,
        val bitsPerSample: Short
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeTrack = MutableStateFlow<SeparatedStemTrack?>(null)
    val activeTrack: StateFlow<SeparatedStemTrack?> = _activeTrack.asStateFlow()

    private val _mixState = MutableStateFlow(StemMixState())
    val mixState: StateFlow<StemMixState> = _mixState.asStateFlow()

    private val _spatial8dConfig = MutableStateFlow(StemSpatial8dConfig())
    val spatial8dConfig: StateFlow<StemSpatial8dConfig> = _spatial8dConfig.asStateFlow()

    private val _spatialTelemetry = MutableStateFlow(StemSpatialTelemetry())
    val spatialTelemetry: StateFlow<StemSpatialTelemetry> = _spatialTelemetry.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    @Volatile private var targetGainVocals = 1f
    @Volatile private var targetGainDrums = 1f
    @Volatile private var targetGainBass = 1f
    @Volatile private var targetGainOther = 1f
    @Volatile private var activeSpatialConfig = StemSpatial8dConfig()

    private val spatialEngine = StemSpatial8dEngine()

    private val pendingSeekFrame = AtomicLong(-1L)
    @Volatile private var currentFrame = 0L
    @Volatile private var totalFrames = 0L
    @Volatile private var sampleRateHz = 44100
    @Volatile private var bytesPerFrame = 8
    @Volatile private var isFloatWav = true

    private var playbackJob: Job? = null
    @Volatile private var soundLine: SourceDataLine? = null

    fun loadTrack(track: SeparatedStemTrack, autoPlay: Boolean = true) {
        stop()
        if (!track.allFilesExist()) {
            Log.w(TAG, "Cannot load track ${track.trackId}: stem files missing")
            return
        }
        _activeTrack.value = track
        val firstFile = track.stemFiles[StemType.VOCALS] ?: return
        val wavInfo = readWavFormatInfo(firstFile, track.sampleRateHz)
        isFloatWav = wavInfo.audioFormat == 3.toShort() || wavInfo.bitsPerSample == 32.toShort()
        bytesPerFrame = wavInfo.blockAlign.toInt().coerceIn(4, 8)
        sampleRateHz = (if (wavInfo.sampleRate >= 8000) wavInfo.sampleRate else track.sampleRateHz).coerceAtLeast(8000)
        val dataBytes = (firstFile.length() - WAV_HEADER_BYTES).coerceAtLeast(0L)
        totalFrames = dataBytes / bytesPerFrame
        currentFrame = 0L
        _durationMs.value = if (track.durationMs > 0L) track.durationMs else (totalFrames * 1000L / sampleRateHz)
        _positionMs.value = 0L
        syncTargetGains(_mixState.value)
        if (autoPlay) play()
    }

    fun play() {
        val track = _activeTrack.value ?: return
        if (_isPlaying.value && playbackJob?.isActive == true) return
        if (currentFrame >= totalFrames && totalFrames > 0L) {
            currentFrame = 0L
            _positionMs.value = 0L
        }
        _isPlaying.value = true
        startAudioLoop(track)
    }

    fun pause() {
        _isPlaying.value = false
        playbackJob?.cancel()
        playbackJob = null
        releaseSoundLine()
    }

    fun togglePlayPause() {
        if (_isPlaying.value) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        val clampedMs = positionMs.coerceIn(0L, _durationMs.value.coerceAtLeast(0L))
        val targetFrame = (clampedMs * sampleRateHz / 1000L).coerceIn(0L, totalFrames)
        currentFrame = targetFrame
        pendingSeekFrame.set(targetFrame)
        _positionMs.value = clampedMs
    }

    fun setStemGain(type: StemType, gain: Float) {
        val clamped = gain.coerceIn(0f, 1.5f)
        val current = _mixState.value
        val next = current.copy(
            gains = current.gains + (type to clamped),
            muted = if (clamped > 0.01f) current.muted - type else current.muted,
            activePreset = null
        )
        _mixState.value = next
        syncTargetGains(next)
    }

    fun toggleMute(type: StemType) {
        val current = _mixState.value
        val nextMuted = if (type in current.muted) current.muted - type else current.muted + type
        val next = current.copy(muted = nextMuted, activePreset = null)
        _mixState.value = next
        syncTargetGains(next)
    }

    fun toggleSolo(type: StemType) {
        val current = _mixState.value
        val nextSoloed = if (type in current.soloed) current.soloed - type else current.soloed + type
        val next = current.copy(soloed = nextSoloed, activePreset = null)
        _mixState.value = next
        syncTargetGains(next)
    }

    fun applyPreset(preset: StemMixPreset) {
        val next = StemMixState.forPreset(preset)
        _mixState.value = next
        syncTargetGains(next)
    }

    fun setSpatial8dEnabled(enabled: Boolean) {
        updateSpatial8dConfig(_spatial8dConfig.value.copy(enabled = enabled))
    }

    fun setSpatial8dMode(mode: StemSpatialMotionMode) {
        updateSpatial8dConfig(_spatial8dConfig.value.copy(mode = mode, enabled = true))
    }

    fun setSpatial8dSpeed(speedHz: Float) {
        updateSpatial8dConfig(_spatial8dConfig.value.copy(speedHz = speedHz.coerceIn(0.04f, 0.45f)))
    }

    fun setSpatial8dDepth(depth: Float) {
        updateSpatial8dConfig(_spatial8dConfig.value.copy(depth = depth.coerceIn(0.10f, 1.0f)))
    }

    fun setSpatial8dRoomAmbience(roomAmbience: Float) {
        updateSpatial8dConfig(_spatial8dConfig.value.copy(roomAmbience = roomAmbience.coerceIn(0f, 1.0f)))
    }

    fun setSpatial8dSwapLeftRight(swap: Boolean) {
        updateSpatial8dConfig(_spatial8dConfig.value.copy(swapLeftRight = swap))
    }

    fun setStemManualPath(stem: StemType, path: StemManualPath) {
        val current = _spatial8dConfig.value
        val prevPath = current.manualPathFor(stem)
        val sanitizedPath = path.copy(
            elevation = path.elevation.coerceIn(0f, 1.0f),
            speedMultiplier = path.speedMultiplier.coerceIn(0.25f, 2.5f)
        )
        if (prevPath.fromAnchor != sanitizedPath.fromAnchor || prevPath.style != sanitizedPath.style) {
            val stemIdx = StemType.ORDERED.indexOf(stem)
            if (stemIdx >= 0) spatialEngine.resetManualStemPhase(stemIdx)
        }
        updateSpatial8dConfig(
            current.copy(
                enabled = true,
                mode = StemSpatialMotionMode.MANUAL_CUSTOM,
                manualPaths = current.manualPaths + (stem to sanitizedPath)
            )
        )
    }

    fun resetManualSpatialPaths() {
        val current = _spatial8dConfig.value
        updateSpatial8dConfig(
            current.copy(
                manualPaths = StemSpatial8dConfig.defaultManualPaths()
            )
        )
    }

    fun restoreSavedManual3dState(
        manualPositions: Map<StemType, StemSpatialPoint>,
        recordedGestures: Map<StemType, StemRecordedGesture>
    ) {
        val current = _spatial8dConfig.value
        spatialEngine.resetGestureClock(-1)
        updateSpatial8dConfig(
            current.copy(
                manualPositions = manualPositions,
                recordedGestures = recordedGestures.filterValues { it.isValid() }
            )
        )
    }

    fun setStemManualPosition(stem: StemType, point: StemSpatialPoint) {
        val current = _spatial8dConfig.value
        val clamped = StemSpatialPoint(
            x = point.x.coerceIn(-1f, 1f),
            y = point.y.coerceIn(0f, 1f),
            z = point.z.coerceIn(-1f, 1f)
        )
        val nextPositions = current.manualPositions + (stem to clamped)
        val nextGestures = current.recordedGestures - stem
        updateSpatial8dConfig(
            current.copy(
                enabled = true,
                mode = StemSpatialMotionMode.MANUAL_3D,
                manualPositions = nextPositions,
                recordedGestures = nextGestures
            )
        )
    }

    /**
     * Captures the current live 3D positions of all 4 stems if switching from an auto-orbit mode,
     * then moves [stem] smoothly to [point] under the user's pointer.
     */
    fun captureAndMoveStem(stem: StemType, point: StemSpatialPoint) {
        val current = _spatial8dConfig.value
        val clamped = StemSpatialPoint(
            x = point.x.coerceIn(-1f, 1f),
            y = point.y.coerceIn(0f, 1f),
            z = point.z.coerceIn(-1f, 1f)
        )
        val basePositions = if (current.mode == StemSpatialMotionMode.MANUAL_3D) {
            current.manualPositions
        } else {
            val live = _spatialTelemetry.value.positions
            StemType.ORDERED.associateWith { s ->
                val p = live[s] ?: current.manualPositionFor(s)
                StemSpatialPoint(
                    x = p.x.coerceIn(-1f, 1f),
                    y = p.y.coerceIn(0f, 1f),
                    z = p.z.coerceIn(-1f, 1f)
                )
            }
        }
        updateSpatial8dConfig(
            current.copy(
                enabled = true,
                mode = StemSpatialMotionMode.MANUAL_3D,
                manualPositions = basePositions + (stem to clamped),
                recordedGestures = current.recordedGestures - stem
            )
        )
    }

    fun setStemRecordedGesture(stem: StemType, gesture: StemRecordedGesture) {
        if (!gesture.isValid()) return
        val current = _spatial8dConfig.value
        val stemIdx = StemType.ORDERED.indexOf(stem)
        if (stemIdx >= 0) spatialEngine.resetGestureClock(stemIdx)
        val first = gesture.keyframes.first()
        val startPt = StemSpatialPoint(first.x, first.y, first.z)
        updateSpatial8dConfig(
            current.copy(
                enabled = true,
                mode = StemSpatialMotionMode.MANUAL_3D,
                manualPositions = current.manualPositions + (stem to startPt),
                recordedGestures = current.recordedGestures + (stem to gesture)
            )
        )
    }

    fun updateStemGestureSettings(
        stem: StemType,
        loopMode: StemGestureLoopMode? = null,
        speedMultiplier: Float? = null
    ) {
        val current = _spatial8dConfig.value
        val existing = current.recordedGestureFor(stem) ?: return
        val updated = existing.copy(
            loopMode = loopMode ?: existing.loopMode,
            speedMultiplier = (speedMultiplier ?: existing.speedMultiplier).coerceIn(0.25f, 2.5f)
        )
        updateSpatial8dConfig(
            current.copy(
                recordedGestures = current.recordedGestures + (stem to updated)
            )
        )
    }

    fun clearStemRecordedGesture(stem: StemType) {
        val current = _spatial8dConfig.value
        if (stem !in current.recordedGestures) return
        val livePt = _spatialTelemetry.value.positions[stem] ?: current.manualPositionFor(stem)
        val stemIdx = StemType.ORDERED.indexOf(stem)
        if (stemIdx >= 0) spatialEngine.resetGestureClock(stemIdx)
        updateSpatial8dConfig(
            current.copy(
                manualPositions = current.manualPositions + (stem to livePt),
                recordedGestures = current.recordedGestures - stem
            )
        )
    }

    fun applyGesturePreset(preset: StemGesturePreset) {
        val current = _spatial8dConfig.value
        spatialEngine.resetGestureClock(-1)
        updateSpatial8dConfig(
            current.copy(
                enabled = true,
                mode = StemSpatialMotionMode.MANUAL_3D,
                manualPositions = preset.manualPositions,
                recordedGestures = preset.recordedGestures.filterValues { it.isValid() }
            )
        )
    }

    fun resetManualSpatialPositions() {
        val current = _spatial8dConfig.value
        spatialEngine.resetGestureClock(-1)
        updateSpatial8dConfig(
            current.copy(
                manualPositions = StemSpatial8dConfig.defaultManualPositions(),
                recordedGestures = emptyMap()
            )
        )
    }

    fun updateSpatial8dConfig(config: StemSpatial8dConfig) {
        val sanitized = config.copy(
            speedHz = config.speedHz.coerceIn(0.04f, 0.45f),
            depth = config.depth.coerceIn(0.10f, 1.0f),
            roomAmbience = config.roomAmbience.coerceIn(0f, 1.0f)
        )
        activeSpatialConfig = sanitized
        _spatial8dConfig.value = sanitized
        if (!sanitized.enabled) {
            _spatialTelemetry.value = StemSpatialTelemetry(directionLabel = "Off (Stereo)")
        } else if (sanitized.mode == StemSpatialMotionMode.MANUAL_3D) {
            val prevPositions = _spatialTelemetry.value.positions
            _spatialTelemetry.value = StemSpatialTelemetry(
                positions = StemType.ORDERED.associateWith { s ->
                    if (sanitized.recordedGestureFor(s) != null && _isPlaying.value) {
                        prevPositions[s] ?: sanitized.manualPositionFor(s)
                    } else {
                        sanitized.manualPositionFor(s)
                    }
                },
                directionLabel = if (sanitized.hasAnyRecordedGesture()) "Manual 3D \u2022 Auto" else "Manual 3D"
            )
        }
    }

    fun stop() {
        _isPlaying.value = false
        playbackJob?.cancel()
        playbackJob = null
        releaseSoundLine()
        currentFrame = 0L
        _positionMs.value = 0L
        spatialEngine.reset(resetPhase = true)
        _spatialTelemetry.value = StemSpatialTelemetry(
            directionLabel = if (activeSpatialConfig.enabled) "Ready" else "Off (Stereo)"
        )
    }

    private fun syncTargetGains(state: StemMixState) {
        val rawV = state.effectiveGain(StemType.VOCALS)
        val rawD = state.effectiveGain(StemType.DRUMS)
        val rawB = state.effectiveGain(StemType.BASS)
        val rawO = state.effectiveGain(StemType.OTHER)
        val activeCount = listOf(rawV, rawD, rawB, rawO).count { it > 0.005f }
        val soloMakeup = if (activeCount == 1) 1.16f else 1.0f
        targetGainVocals = rawV * soloMakeup
        targetGainDrums = rawD * soloMakeup
        targetGainBass = rawB * soloMakeup
        targetGainOther = rawO * soloMakeup
    }

    private fun startAudioLoop(track: SeparatedStemTrack) {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            val rafs = HashMap<StemType, RandomAccessFile>(4)
            var localLine: SourceDataLine? = null
            try {
                for (stem in StemType.ORDERED) {
                    val f = track.stemFiles[stem] ?: continue
                    rafs[stem] = RandomAccessFile(f, "r")
                }

                val sr = sampleRateHz
                val frameBytes = bytesPerFrame
                val floatSource = isFloatWav
                spatialEngine.configure(sr)

                val outFormat = AudioFormat(
                    sr.toFloat(),
                    16,
                    2,
                    true,
                    false
                )
                val line = AudioSystem.getSourceDataLine(outFormat)
                val lineBufBytes = (((sr * 4 * 120) / 1000) / 4) * 4
                line.open(outFormat, lineBufBytes.coerceAtLeast(BLOCK_FRAMES * 4 * 2))
                line.start()
                localLine = line
                soundLine = line

                seekAllFiles(rafs, currentFrame, frameBytes)

                val blockBytes = BLOCK_FRAMES * frameBytes
                val rawV = ByteArray(blockBytes)
                val rawD = ByteArray(blockBytes)
                val rawB = ByteArray(blockBytes)
                val rawO = ByteArray(blockBytes)

                val fV = FloatArray(BLOCK_FRAMES * 2)
                val fD = FloatArray(BLOCK_FRAMES * 2)
                val fB = FloatArray(BLOCK_FRAMES * 2)
                val fO = FloatArray(BLOCK_FRAMES * 2)
                val spatialMixBuf = FloatArray(BLOCK_FRAMES * 2)
                val pcmOutBytes = ByteArray(BLOCK_FRAMES * 4)

                val stemGains = floatArrayOf(
                    targetGainVocals,
                    targetGainDrums,
                    targetGainBass,
                    targetGainOther
                )
                val targetGains = FloatArray(4)
                val smoothAlpha = 1f / (sr * 0.005f).coerceAtLeast(1f)

                // RBJ High-Shelf Air Restoration (+1.25 dB @ 13.2 kHz)
                val shelfA = 10.0.pow(1.25 / 40.0)
                val w0 = 2.0 * Math.PI * minOf(13200.0, 0.36 * sr) / sr
                val cosW0 = cos(w0)
                val sinW0 = sin(w0)
                val alpha = sinW0 / sqrt(2.0)
                val twoSqrtAAlpha = 2.0 * sqrt(shelfA) * alpha
                val a0 = (shelfA + 1) - (shelfA - 1) * cosW0 + twoSqrtAAlpha
                val b0 = (shelfA * ((shelfA + 1) + (shelfA - 1) * cosW0 + twoSqrtAAlpha) / a0).toFloat()
                val b1 = (-2.0 * shelfA * ((shelfA - 1) + (shelfA + 1) * cosW0) / a0).toFloat()
                val b2 = (shelfA * ((shelfA + 1) + (shelfA - 1) * cosW0 - twoSqrtAAlpha) / a0).toFloat()
                val a1 = (2.0 * ((shelfA - 1) - (shelfA + 1) * cosW0) / a0).toFloat()
                val a2 = (((shelfA + 1) - (shelfA - 1) * cosW0 - twoSqrtAAlpha) / a0).toFloat()

                var z1L = 0f
                var z2L = 0f
                var z1R = 0f
                var z2R = 0f

                // Zero-THD 64-frame (1.45 ms) lookahead peak envelope limiter
                val lookL = FloatArray(LOOKAHEAD_FRAMES)
                val lookR = FloatArray(LOOKAHEAD_FRAMES)
                var lookIdx = 0
                var limGain = 1f
                val releaseAlpha = 1f / (sr * 0.080f).coerceAtLeast(1f)
                val attackAlpha = 0.12f

                // Fast xorshift32 PRNG for TPDF 16-bit dither
                var rng = 0x5A17C3E9
                var telemetryBlockCounter = 0

                while (isActive && _isPlaying.value) {
                    val seekTarget = pendingSeekFrame.getAndSet(-1L)
                    if (seekTarget >= 0L) {
                        currentFrame = seekTarget
                        seekAllFiles(rafs, currentFrame, frameBytes)
                        line.flush()
                        spatialEngine.reset(resetPhase = false)
                        z1L = 0f
                        z2L = 0f
                        z1R = 0f
                        z2R = 0f
                        lookL.fill(0f)
                        lookR.fill(0f)
                        lookIdx = 0
                        limGain = 1f
                    }

                    val rV = readFullyOrEof(rafs[StemType.VOCALS], rawV)
                    val rD = readFullyOrEof(rafs[StemType.DRUMS], rawD)
                    val rB = readFullyOrEof(rafs[StemType.BASS], rawB)
                    val rO = readFullyOrEof(rafs[StemType.OTHER], rawO)
                    val minBytes = minOf(rV, rD, rB, rO)
                    val framesRead = minBytes / frameBytes
                    if (framesRead <= 0) {
                        runCatching { line.drain() }
                        currentFrame = 0L
                        _positionMs.value = 0L
                        _isPlaying.value = false
                        break
                    }

                    decodeStemBlock(rawV, framesRead, frameBytes, floatSource, fV)
                    decodeStemBlock(rawD, framesRead, frameBytes, floatSource, fD)
                    decodeStemBlock(rawB, framesRead, frameBytes, floatSource, fB)
                    decodeStemBlock(rawO, framesRead, frameBytes, floatSource, fO)

                    targetGains[0] = targetGainVocals
                    targetGains[1] = targetGainDrums
                    targetGains[2] = targetGainBass
                    targetGains[3] = targetGainOther

                    val spatialCfg = activeSpatialConfig
                    val useSpatial = !spatialEngine.isFullyBypassed(spatialCfg)
                    if (useSpatial) {
                        spatialEngine.processBlock(
                            stemV = fV,
                            stemD = fD,
                            stemB = fB,
                            stemO = fO,
                            gains = stemGains,
                            targetGains = targetGains,
                            gainSmoothAlpha = smoothAlpha,
                            frames = framesRead,
                            config = spatialCfg,
                            outMix = spatialMixBuf
                        )
                        telemetryBlockCounter++
                        if (telemetryBlockCounter >= 2) {
                            telemetryBlockCounter = 0
                            _spatialTelemetry.value = spatialEngine.snapshotTelemetry(spatialCfg)
                        }
                    }

                    for (f in 0 until framesRead) {
                        val idxL = f * 2
                        val idxR = idxL + 1
                        val sumL: Float
                        val sumR: Float

                        if (useSpatial) {
                            sumL = spatialMixBuf[idxL]
                            sumR = spatialMixBuf[idxR]
                        } else {
                            stemGains[0] += (targetGains[0] - stemGains[0]) * smoothAlpha
                            stemGains[1] += (targetGains[1] - stemGains[1]) * smoothAlpha
                            stemGains[2] += (targetGains[2] - stemGains[2]) * smoothAlpha
                            stemGains[3] += (targetGains[3] - stemGains[3]) * smoothAlpha
                            sumL = fV[idxL] * stemGains[0] +
                                fD[idxL] * stemGains[1] +
                                fB[idxL] * stemGains[2] +
                                fO[idxL] * stemGains[3]
                            sumR = fV[idxR] * stemGains[0] +
                                fD[idxR] * stemGains[1] +
                                fB[idxR] * stemGains[2] +
                                fO[idxR] * stemGains[3]
                        }

                        val rawAirL = b0 * sumL + z1L
                        z1L = b1 * sumL - a1 * rawAirL + z2L
                        z2L = b2 * sumL - a2 * rawAirL

                        val rawAirR = b0 * sumR + z1R
                        z1R = b1 * sumR - a1 * rawAirR + z2R
                        z2R = b2 * sumR - a2 * rawAirR

                        val airL = if (rawAirL.isFinite()) rawAirL else 0f
                        val airR = if (rawAirR.isFinite()) rawAirR else 0f

                        val peak = maxOf(abs(airL), abs(airR))
                        val targetLim = if (peak > 0.985f) (0.996f / peak) else 1f
                        limGain += if (targetLim < limGain) {
                            (targetLim - limGain) * attackAlpha
                        } else {
                            (targetLim - limGain) * releaseAlpha
                        }

                        val outL = (lookL[lookIdx] * limGain).coerceIn(-0.999f, 0.999f)
                        val outR = (lookR[lookIdx] * limGain).coerceIn(-0.999f, 0.999f)
                        lookL[lookIdx] = airL
                        lookR[lookIdx] = airR
                        lookIdx = (lookIdx + 1) and (LOOKAHEAD_FRAMES - 1)

                        // TPDF dither -> signed 16-bit little-endian stereo
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r1 = (rng and 0xFFFF) / 65536f
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val r2 = (rng and 0xFFFF) / 65536f
                        val dither = (r1 - r2)

                        val sL = ((if (outL.isFinite()) outL else 0f) * 32767f + dither).roundToInt().coerceIn(-32768, 32767)
                        val sR = ((if (outR.isFinite()) outR else 0f) * 32767f + dither).roundToInt().coerceIn(-32768, 32767)

                        val bOff = f * 4
                        pcmOutBytes[bOff] = (sL and 0xFF).toByte()
                        pcmOutBytes[bOff + 1] = ((sL shr 8) and 0xFF).toByte()
                        pcmOutBytes[bOff + 2] = (sR and 0xFF).toByte()
                        pcmOutBytes[bOff + 3] = ((sR shr 8) and 0xFF).toByte()
                    }

                    line.write(pcmOutBytes, 0, framesRead * 4)
                    currentFrame += framesRead
                    _positionMs.value = (currentFrame * 1000L) / sr
                }
            } catch (e: Exception) {
                Log.e(TAG, "StemPlaybackMixer error", e)
            } finally {
                rafs.values.forEach { runCatching { it.close() } }
                releaseSpecificLine(localLine)
                if (soundLine === localLine) soundLine = null
            }
        }
    }

    private fun readWavFormatInfo(file: File, fallbackSampleRate: Int): WavFormatInfo {
        return runCatching {
            val hdr = ByteArray(WAV_HEADER_BYTES.toInt())
            RandomAccessFile(file, "r").use { raf ->
                val n = raf.read(hdr)
                if (n < hdr.size) {
                    return WavFormatInfo(
                        audioFormat = 3,
                        sampleRate = fallbackSampleRate,
                        blockAlign = 8,
                        bitsPerSample = 32
                    )
                }
            }
            val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            WavFormatInfo(
                audioFormat = bb.getShort(20),
                sampleRate = bb.getInt(24),
                blockAlign = bb.getShort(32),
                bitsPerSample = bb.getShort(34)
            )
        }.getOrElse {
            WavFormatInfo(
                audioFormat = 3,
                sampleRate = fallbackSampleRate,
                blockAlign = 8,
                bitsPerSample = 32
            )
        }
    }

    private fun decodeStemBlock(
        raw: ByteArray,
        framesRead: Int,
        frameBytes: Int,
        isFloat: Boolean,
        out: FloatArray
    ) {
        val sampleCount = framesRead * 2
        val bb = ByteBuffer.wrap(raw, 0, framesRead * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (isFloat) {
            bb.asFloatBuffer().get(out, 0, sampleCount)
        } else {
            val sb = bb.asShortBuffer()
            for (i in 0 until sampleCount) {
                out[i] = sb.get(i) * INV_PCM16_SCALE
            }
        }
    }

    private fun seekAllFiles(
        rafs: Map<StemType, RandomAccessFile>,
        frame: Long,
        frameBytes: Int = bytesPerFrame
    ) {
        val bytePos = WAV_HEADER_BYTES + (frame.coerceAtLeast(0L) * frameBytes)
        for (raf in rafs.values) {
            runCatching { raf.seek(bytePos.coerceAtMost(raf.length())) }
        }
    }

    private fun readFullyOrEof(raf: RandomAccessFile?, dest: ByteArray): Int {
        if (raf == null) return 0
        var total = 0
        while (total < dest.size) {
            val r = raf.read(dest, total, dest.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun releaseSoundLine() {
        val line = soundLine
        soundLine = null
        releaseSpecificLine(line)
    }

    private fun releaseSpecificLine(line: SourceDataLine?) {
        if (line != null) {
            runCatching { line.stop() }
            runCatching { line.flush() }
            runCatching { line.close() }
        }
    }
}

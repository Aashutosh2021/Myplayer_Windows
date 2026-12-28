package com.example.myplayer.myplayerfx

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.myplayer.di.AppContainer
import com.example.myplayer.myplayerfx.audio.AutoSenseLoudnessAudioProcessor
import com.example.myplayer.myplayerfx.audio.EightDAudioProcessor
import com.example.myplayer.myplayerfx.audio.LoudnessAudioProcessor
import com.example.myplayer.myplayerfx.audio.Multiband8d16dAudioProcessor
import com.example.myplayer.myplayerfx.audio.MyPlayerAudioTap
import com.example.myplayer.myplayerfx.audio.ReplayGainTags
import com.example.myplayer.myplayerfx.audio.ReverbAudioProcessor
import com.example.myplayer.myplayerfx.audio.SpatialAudioProcessor
import com.example.myplayer.myplayerfx.audio.StageAudioProcessor
import com.example.myplayer.myplayerfx.mixer.MixerAudioProcessor
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.playback.dsp.MasterAudioDspProcessor
import com.example.myplayer.playback.dsp.MyPlayerCrossmixAudioProcessor
import com.example.myplayer.playback.dsp.SpatialAudioProcessor as SurroundSpatialAudioProcessor
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Desktop replacement for Android's ExoPlayer `DefaultAudioSink` DSP chain (`di/PlayerModule.kt`).
 *
 * FIXED FOR WINDOWS DESKTOP:
 * 1. Feeds [MyPlayerAudioTap] on every PCM buffer so all 60fps Audio Lab live visualizers
 *    (`MyPlayerLoudnessPicture`, `MyPlayerSpatialPicture`, `MyPlayerAtmosPicture`, `MyPlayerReverbPicture`)
 *    animate in real time with the music!
 * 2. Implements a 110 Hz sub-bass Mud-Guard high-pass filter during Apple Music AutoMix / Crossfade
 *    transitions (`crossfadeBassCutFactor`) so overlapping basslines never boom or clip.
 * 3. Runs [MasterAudioDspProcessor] -> [SurroundSpatialAudioProcessor] -> [MixerAudioProcessor] ->
 *    [StageAudioProcessor] -> [Multiband8d16dAudioProcessor] -> [SpatialAudioProcessor] ->
 *    [ReverbAudioProcessor] -> [EightDAudioProcessor] -> [LoudnessAudioProcessor] ->
 *    Exponential Volume + Soft-Clip Limiter.
 */
object DesktopMyPlayerDspPipeline {

    /** True when VLC's audio callback output is live; falls back to VLC's own native output otherwise. */
    @get:Synchronized
    var isCallbackMode: Boolean = false
        private set

    @Synchronized
    fun markCallbackMode() {
        isCallbackMode = true
    }

    @Synchronized
    fun setCallbackMode(enabled: Boolean) {
        isCallbackMode = enabled
    }

    @Volatile private var installed = false
    @Volatile private var fx: AudioFxService? = null
    @Volatile private var installedMaster: MasterAudioDspProcessor? = null
    @Volatile private var installedSurroundSpatial: SurroundSpatialAudioProcessor? = null
    @Volatile private var installedMixerStore: MixerStore? = null
    @Volatile var crossmixProcessor: MyPlayerCrossmixAudioProcessor? = null
        private set
    @Volatile private var chain: List<AudioProcessor> = emptyList()
    private var configApplied = false
    private var configuredSampleRate = 48000
    private var configuredChannels = 2
    private var replayGain = ReplayGainTags()

    private var stagingBuffer: ByteBuffer = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder())
    private var reusableOutBuffer: ByteArray = ByteArray(0)
    private val dspProcessLock = Any()

    private const val INV_32768 = 1.0 / 32768.0
    private const val HPF_RC = 1.0 / (2.0 * PI * 110.0)
    private var cachedHpfSampleRate = -1
    private var cachedHpfAlpha = 0.0

    @Volatile private var volumeGain = 1f
    @Volatile private var lastVolume = 1f

    // Sub-bass mud-guard state during crossfade transitions (0f = normal, 1f = full 110 Hz HPF cut)
    @Volatile var crossfadeBassCutFactor: Float = 0f
    private var hpfPrevInL = 0.0
    private var hpfPrevOutL = 0.0
    private var hpfPrevInR = 0.0
    private var hpfPrevOutR = 0.0

    @Synchronized
    fun install() {
        install(
            AppContainer.resolveDependency(AudioFxService::class.java) as? AudioFxService,
            AppContainer.resolveDependency(MasterAudioDspProcessor::class.java) as? MasterAudioDspProcessor,
            AppContainer.resolveDependency(SurroundSpatialAudioProcessor::class.java) as? SurroundSpatialAudioProcessor,
            AppContainer.resolveDependency(MixerStore::class.java) as? MixerStore,
            (AppContainer.resolveDependency(Context::class.java) as? Context) ?: Context.DEFAULT
        )
    }

    @Synchronized
    fun install(
        audioFx: AudioFxService?,
        master: MasterAudioDspProcessor?,
        surroundSpatial: SurroundSpatialAudioProcessor? = null,
        mixerStore: MixerStore? = AppContainer.resolveDependency(MixerStore::class.java) as? MixerStore,
        context: Context = (AppContainer.resolveDependency(Context::class.java) as? Context) ?: Context.DEFAULT
    ) {
        val shouldRebuild = !installed || chain.isEmpty() ||
            (audioFx != null && audioFx !== fx) ||
            (master != null && installedMaster == null) ||
            (surroundSpatial != null && installedSurroundSpatial == null) ||
            (mixerStore != null && installedMixerStore == null)
        if (!shouldRebuild) return

        installed = true
        try {
            val resolvedFx = audioFx ?: fx ?: AudioFxService().also {
                AppContainer.register(AudioFxService::class.java, it)
            }
            val resolvedMaster = master ?: installedMaster
            val resolvedSurround = surroundSpatial ?: installedSurroundSpatial
            val resolvedMixer = mixerStore ?: installedMixerStore
            val newChain = buildChain(resolvedFx, resolvedMaster, resolvedSurround, resolvedMixer, context)
            synchronized(dspProcessLock) {
                fx = resolvedFx
                installedMaster = resolvedMaster
                installedSurroundSpatial = resolvedSurround
                installedMixerStore = resolvedMixer
                chain = newChain
                configApplied = false
            }
            println(
                "[DesktopMyPlayerDspPipeline] installed ${newChain.size} DSP stage(s); " +
                    "audioFx=true, master=${resolvedMaster != null}, spatial=${resolvedSurround != null}, mixer=${resolvedMixer != null}"
            )
            MyPlayerAudioFxDspBridge.attach(resolvedFx, resolvedMaster, resolvedMixer, context)
        } catch (t: Throwable) {
            println("[DesktopMyPlayerDspPipeline] install failed: ${t.message}")
            if (chain.isEmpty()) chain = emptyList()
        }
    }

    private fun buildChain(
        audioFx: AudioFxService?,
        master: MasterAudioDspProcessor?,
        surroundSpatial: SurroundSpatialAudioProcessor?,
        mixerStore: MixerStore?,
        context: Context
    ): List<AudioProcessor> = buildList {
        val crossmix = crossmixProcessor ?: MyPlayerCrossmixAudioProcessor().also { crossmixProcessor = it }
        add(crossmix)
        if (master != null) add(master)
        val fxService = audioFx ?: return@buildList
        if (surroundSpatial != null) add(surroundSpatial)
        if (mixerStore != null) add(MixerAudioProcessor(mixerStore, fxService))
        add(StageAudioProcessor(fxService, context))
        add(Multiband8d16dAudioProcessor(fxService))
        add(SpatialAudioProcessor(fxService))
        add(ReverbAudioProcessor(fxService))
        add(EightDAudioProcessor(fxService))
        add(AutoSenseLoudnessAudioProcessor(fxService))
        add(LoudnessAudioProcessor(fxService))
    }

    @Synchronized
    fun beginStream(sampleRate: Int, channels: Int) {
        if (!installed || chain.isEmpty()) install()
        val formatChanged = configuredSampleRate != sampleRate || configuredChannels != channels
        val format = AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT)
        for (processor in chain) {
            if (formatChanged || !configApplied || !processor.isActive()) {
                processor.flush()
                processor.configure(format)
                processor.flush()
            }
        }
        configuredSampleRate = if (sampleRate > 0) sampleRate else 48000
        configuredChannels = if (channels > 0) channels else 2
        configApplied = true
        computeGain()
    }

    @Synchronized
    fun onTrackChange() {
        synchronized(dspProcessLock) {
            hpfPrevInL = 0.0
            hpfPrevOutL = 0.0
            hpfPrevInR = 0.0
            hpfPrevOutR = 0.0
            for (processor in chain) {
                if (processor === crossmixProcessor &&
                    com.example.myplayer.playback.DesktopAudioBackend.isCrossfading
                ) {
                    continue
                }
                if (processor.isActive()) {
                    processor.flush()
                }
            }
        }
    }

    fun process(input: ByteArray, byteCount: Int, ptsUs: Long = Long.MIN_VALUE): ByteArray =
        processInternal(input, byteCount, ptsUs, reuseOutput = false)

    /** Zero-allocation real-time audio path for single-consumer callers that write immediately. */
    fun processReusable(input: ByteArray, byteCount: Int, ptsUs: Long = Long.MIN_VALUE): ByteArray =
        processInternal(input, byteCount, ptsUs, reuseOutput = true)

    private fun processInternal(input: ByteArray, byteCount: Int, ptsUs: Long, reuseOutput: Boolean): ByteArray {
        val safeBytes = (minOf(input.size, byteCount) / 4) * 4
        if (safeBytes <= 0) return ByteArray(0)

        // True zero-mutation bit-perfect bypass: skip all DSP processors, limiter, bass-cut, and gain scaling.
        val bitPerfect = fx?.bitPerfectBypass == true ||
            com.example.myplayer.playback.DesktopAudioBackend.bitPerfectActive
        if (bitPerfect) {
            val passthrough = if (reuseOutput && input.size >= safeBytes) {
                input
            } else {
                input.copyOfRange(0, safeBytes)
            }
            if (MyPlayerAudioTap.wanted) {
                try {
                    val tapBuf = ByteBuffer.wrap(passthrough, 0, safeBytes).asReadOnlyBuffer().order(ByteOrder.nativeOrder())
                    MyPlayerAudioTap.feed(tapBuf, configuredChannels.coerceAtLeast(2), configuredSampleRate.coerceAtLeast(48000))
                } catch (_: Throwable) {}
            }
            return passthrough
        }

        computeGain()
        synchronized(dspProcessLock) {
            if (stagingBuffer.capacity() < safeBytes) {
                stagingBuffer = ByteBuffer.allocateDirect(safeBytes * 2).order(ByteOrder.nativeOrder())
            }
            stagingBuffer.clear()
            stagingBuffer.put(input, 0, safeBytes)
            stagingBuffer.flip()

            var buffer: ByteBuffer = stagingBuffer
            for (processor in chain) {
                if (!processor.isActive()) continue
                if (processor is MyPlayerCrossmixAudioProcessor) {
                    if (processor.idle) continue
                    if (ptsUs != Long.MIN_VALUE) processor.onInputTimestamp(ptsUs)
                }
                val skip = when (processor) {
                    is MixerAudioProcessor -> processor.canBypass()
                    is StageAudioProcessor -> processor.canBypass()
                    is SpatialAudioProcessor -> processor.canBypass()
                    is EightDAudioProcessor -> processor.canBypass()
                    else -> false
                }
                if (skip) continue
                val currentRemaining = buffer.remaining()
                if (currentRemaining <= 0) break
                try {
                    processor.queueInput(buffer)
                    val outBuf = processor.getOutput()
                    if (outBuf.remaining() > 0) {
                        outBuf.order(ByteOrder.nativeOrder())
                        buffer = outBuf
                    } else {
                        buffer.position(0)
                    }
                } catch (t: Throwable) {
                    println("[DesktopMyPlayerDspPipeline] ${processor.javaClass.simpleName} threw: ${t.message}")
                    buffer.position(0)
                    continue
                }
            }

            // Always feed MyPlayerAudioTap so Audio Lab 60fps visualizers respond to live music
            if (MyPlayerAudioTap.wanted && buffer.remaining() > 0) {
                try {
                    MyPlayerAudioTap.feed(buffer, configuredChannels.coerceAtLeast(2), configuredSampleRate.coerceAtLeast(48000))
                } catch (_: Throwable) {}
            }

            val effectiveGain = volumeGain
            val effectiveBassCut = crossfadeBassCutFactor

            val remaining = (buffer.remaining() / 4) * 4
            if (remaining <= 0) {
                val fallback = if (reuseOutput) {
                    if (reusableOutBuffer.size < safeBytes) reusableOutBuffer = ByteArray(safeBytes)
                    System.arraycopy(input, 0, reusableOutBuffer, 0, safeBytes)
                    reusableOutBuffer
                } else {
                    input.copyOfRange(0, safeBytes)
                }
                applyPostStageAndLimiter(fallback, safeBytes, effectiveGain, effectiveBassCut)
                return fallback
            }
            val out = if (reuseOutput) {
                if (reusableOutBuffer.size < remaining) reusableOutBuffer = ByteArray(remaining)
                reusableOutBuffer
            } else {
                ByteArray(remaining)
            }
            buffer.get(out, 0, remaining)
            applyPostStageAndLimiter(out, remaining, effectiveGain, effectiveBassCut)
            return out
        }
    }

    @Synchronized
    fun setPlayerVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (lastVolume != clamped) {
            lastVolume = clamped
            computeGain()
        }
    }

    private fun computeGain() {
        val audioFx = fx
        if (audioFx == null) {
            volumeGain = lastVolume
            return
        }
        val sleepGain = audioFx.sleepTimerGainMultiplier.coerceIn(0f, 1f)
        if (audioFx.bitPerfectBypass || audioFx.hardwareVolumeBypass) {
            volumeGain = if (audioFx.bitPerfectBypass) 1f else sleepGain
            return
        }
        try {
            val rawGain = audioFx.volumeCurve.gain(lastVolume) *
                replayGain.linear(audioFx.replayGain, audioFx.normalize) *
                sleepGain
            volumeGain = rawGain.coerceIn(0f, 1.15f)
        } catch (_: Throwable) {
            volumeGain = lastVolume
        }
    }

    private fun applyPostStageAndLimiter(pcm: ByteArray, length: Int, gain: Float, bassCutAmount: Float) {
        val g = gain.toDouble()
        val cut = bassCutAmount.coerceIn(0f, 0.85f).toDouble()
        if (abs(g - 1.0) < 0.0005 && cut < 0.01) return

        // Cache 1-pole 110 Hz high-pass filter coefficient by sample rate (avoid PI division per buffer)
        val sr = configuredSampleRate.coerceAtLeast(44100)
        val alpha = if (sr == cachedHpfSampleRate) {
            cachedHpfAlpha
        } else {
            val dt = 1.0 / sr.toDouble()
            (HPF_RC / (HPF_RC + dt)).also {
                cachedHpfSampleRate = sr
                cachedHpfAlpha = it
            }
        }
        val limit = length - 4
        var i = 0
        while (i <= limit) {
            val sL = ((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
            val sR = ((pcm[i + 2].toInt() and 0xFF) or (pcm[i + 3].toInt() shl 8)).toShort().toInt()

            var inL = sL * INV_32768
            var inR = sR * INV_32768

            if (cut >= 0.01) {
                val hpfL = alpha * (hpfPrevOutL + inL - hpfPrevInL)
                val hpfR = alpha * (hpfPrevOutR + inR - hpfPrevInR)
                hpfPrevInL = inL
                hpfPrevOutL = hpfL
                hpfPrevInR = inR
                hpfPrevOutR = hpfR
                inL = inL * (1.0 - cut) + hpfL * cut
                inR = inR * (1.0 - cut) + hpfR * cut
            }

            val outL = softClipSample(inL * g)
            val outR = softClipSample(inR * g)

            pcm[i] = (outL and 0xFF).toByte()
            pcm[i + 1] = (outL shr 8).toByte()
            pcm[i + 2] = (outR and 0xFF).toByte()
            pcm[i + 3] = (outR shr 8).toByte()
            i += 4
        }
    }

    private fun softClipSample(normalizedInput: Double): Int {
        var normalized = normalizedInput
        if (normalized > 0.92 || normalized < -0.92) {
            val sign = if (normalized >= 0.0) 1.0 else -1.0
            val absVal = abs(normalized)
            normalized = sign * (0.92 + 0.075 * tanh((absVal - 0.92) / 0.075))
        }
        return (normalized * 32767.0).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
    }
}
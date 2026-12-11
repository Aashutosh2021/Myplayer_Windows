package com.example.myplayer.myplayerfx.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.myplayer.myplayerfx.AudioFxService
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Target loudness profile for [AutoSenseLoudnessAudioProcessor].
 */
enum class AutoSenseTargetMode(
    val id: String,
    val label: String,
    val defaultTargetLufs: Float,
    val subtitle: String
) {
    BALANCED(
        id = "balanced",
        label = "Balanced (-14)",
        defaultTargetLufs = -14.0f,
        subtitle = "Consistent studio loudness across quiet & loud songs"
    ),
    LOUD(
        id = "loud",
        label = "Loud (-11)",
        defaultTargetLufs = -11.0f,
        subtitle = "Punchier everyday level for earphones & noisy places"
    ),
    NIGHT(
        id = "night",
        label = "Night (-17)",
        defaultTargetLufs = -17.0f,
        subtitle = "Gentle, relaxed volume for late-night listening"
    ),
    USER_LOCK(
        id = "user_lock",
        label = "Locked Song",
        defaultTargetLufs = -14.0f,
        subtitle = "Matches every song to your locked reference track"
    );

    companion object {
        fun fromId(id: String?): AutoSenseTargetMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BALANCED
    }
}

/**
 * Real-time configuration for Auto-Sense Loudness Matching.
 *
 * When enabled, quiet songs are smoothly lifted (up to [maxBoostDb]) and overly loud songs
 * are smoothly attenuated (up to [maxCutDb]) so every track in a playlist plays at the exact
 * perceived loudness ([effectiveTargetLufs]) the listener wants—without touching the system
 * volume slider.
 */
data class AutoSenseLoudnessParams(
    val enabled: Boolean = true,
    val mode: AutoSenseTargetMode = AutoSenseTargetMode.BALANCED,
    val targetLufs: Float = -14.0f,
    val maxBoostDb: Float = 9.0f,
    val maxCutDb: Float = 12.0f,
    val lockedReferenceLabel: String? = null
) {
    fun effectiveTargetLufs(): Float = when (mode) {
        AutoSenseTargetMode.USER_LOCK -> targetLufs.coerceIn(-24.0f, -8.0f)
        else -> mode.defaultTargetLufs
    }
}

/**
 * Real-time ITU-R BS.1770 K-weighted Auto-Sense Loudness Normalizer (`AudioProcessor`).
 *
 * Works on every local and online track (even without ReplayGain tags) and runs identically on
 * both primary and crossfade decks:
 * 1. **K-Weighted Sidechain Measurement**: Dual-stage ITU-R BS.1770 pre-filter (+4 dB high-shelf
 *    + 38 Hz RLB high-pass) measures *perceived* human loudness on the sidechain only, leaving
 *    the music signal completely uncolored.
 * 2. **Silence & Intro Gating**: Ignores frames below `-46 LUFS` so silent gaps, soft intros,
 *    and fade-outs are never artificially pumped.
 * 3. **Dual-Speed Smart Gain Riding**: Locks onto a new track's loudness within ~1.2 s after
 *    track transition/flush, then switches to slow ~3.5 s integration so choruses and verses
 *    retain natural musical dynamics.
 * 4. **True-Peak Safety Limiter**: Stereo-linked `-1.0 dBTP` ceiling with soft-knee saturation
 *    prevents clipping whenever a quiet song is boosted.
 * 5. **Bit-Perfect Safe**: Automatically passes PCM untouched when [AudioFxService.bitPerfectBypass]
 *    is active.
 */
@UnstableApi
@Suppress("DEPRECATION")
class AutoSenseLoudnessAudioProcessor(
    private val service: AudioFxService
) : AudioProcessor {

    private var pendingFormat = AudioProcessor.AudioFormat.NOT_SET
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_PCM_16BIT

    private var buffer: ByteBuffer = EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    private var inputEnded = false

    private val core = AutoSenseLoudnessCore()

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supportedEncoding || inputAudioFormat.channelCount !in 1..2) {
            pendingFormat = AudioProcessor.AudioFormat.NOT_SET
            return AudioProcessor.AudioFormat.NOT_SET
        }
        pendingFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean = pendingFormat != AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (channels == 0 || sampleRate <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val params = service.autoSense
        val out = replaceOutputBuffer(bytes)
        if (service.bitPerfectBypass || (!params.enabled && core.toggleAmount <= 1e-4f)) {
            if (service.bitPerfectBypass) {
                service.autoSenseAppliedGainDb = 0f
            }
            out.put(inputBuffer)
            out.flip()
            return
        }

        val isFloat = encoding == C.ENCODING_PCM_FLOAT
        val frameBytes = (if (isFloat) 4 else 2) * channels
        val frames = bytes / frameBytes
        if (frames <= 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (isFloat) {
            core.processPcmFloatBuffer(
                input = inputBuffer,
                output = out,
                frames = frames,
                channels = channels,
                params = params
            )
        } else {
            core.processPcm16Buffer(
                input = inputBuffer,
                output = out,
                frames = frames,
                channels = channels,
                params = params
            )
        }
        service.autoSenseMeasuredLufs = core.measuredLufs
        service.autoSenseAppliedGainDb = core.appliedGainDb

        if (inputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
        }
        out.flip()
    }

    private fun replaceOutputBuffer(size: Int): ByteBuffer {
        if (buffer.capacity() < size) {
            buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        } else {
            buffer.clear()
        }
        outputBuffer = buffer
        return buffer
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === EMPTY_BUFFER

    @Deprecated("Deprecated in Java")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        val format = pendingFormat
        if (format != AudioProcessor.AudioFormat.NOT_SET) {
            sampleRate = format.sampleRate
            channels = format.channelCount
            encoding = format.encoding
            core.configure(sampleRate, service.autoSense.enabled)
        } else {
            core.resetForNewTrack(service.autoSense.enabled)
        }
    }

    override fun reset() {
        flush()
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_PCM_16BIT
    }

    companion object {
        private val EMPTY_BUFFER: ByteBuffer =
            ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}

/**
 * Pure-Kotlin DSP core for [AutoSenseLoudnessAudioProcessor], decoupled from Android/Media3
 * buffers so it can be deterministically verified in JVM unit tests.
 */
class AutoSenseLoudnessCore(sampleRateHz: Int = 44100) {

    companion object {
        private const val BLOCK_FRAMES = 32
        private const val INV_PCM16 = 1f / 32768f
        private const val TOGGLE_SECONDS = 0.12f
        private const val ABSOLUTE_GATE_LUFS = -46.0f
        private const val LIMITER_CEILING = 0.891f // -1.0 dBTP headroom
        private const val SOFT_KNEE = 0.94f
    }

    private var sampleRate = sampleRateHz.coerceAtLeast(8000)

    // ITU-R BS.1770 Stage 1: High-shelf (+4 dB @ ~1681 Hz) biquad coefficients
    private var hsB0 = 1f
    private var hsB1 = 0f
    private var hsB2 = 0f
    private var hsA1 = 0f
    private var hsA2 = 0f

    // ITU-R BS.1770 Stage 2: RLB High-pass (~38 Hz) biquad coefficients
    private var hpB0 = 1f
    private var hpB1 = 0f
    private var hpB2 = 0f
    private var hpA1 = 0f
    private var hpA2 = 0f

    // Per-channel K-weighting filter state (sidechain only)
    private var hsZ1L = 0f
    private var hsZ2L = 0f
    private var hsZ1R = 0f
    private var hsZ2R = 0f
    private var hpZ1L = 0f
    private var hpZ2L = 0f
    private var hpZ1R = 0f
    private var hpZ2R = 0f

    // Loudness estimation & gain riding state
    var toggleAmount: Float = 0f
        private set
    var measuredLufs: Float = -14.0f
        private set
    var appliedGainDb: Float = 0.0f
        private set

    private var smoothedMeanSq = 0.046f // ~ -14 LUFS nominal starting point
    private var currentGainDb = 0.0f
    private var activeFramesOnTrack = 0L
    private var limiterGain = 1.0f

    private var fastLufsAlpha = 0.05f
    private var slowLufsAlpha = 0.005f
    private var gainCutAlpha = 0.05f
    private var gainBoostAlpha = 0.015f
    private var limiterReleaseAlpha = 0.00025f

    init {
        configure(sampleRate, initiallyEnabled = false)
    }

    fun configure(sampleRateHz: Int, initiallyEnabled: Boolean) {
        sampleRate = sampleRateHz.coerceAtLeast(8000)
        computeKWeightingCoeffs(sampleRate.toDouble())
        val blockSec = BLOCK_FRAMES.toFloat() / sampleRate.toFloat()
        // Fast initial lock (~0.55 s) during first ~1.5 s of active music, then slow (~3.5 s) musical glide
        fastLufsAlpha = (1f - exp(-blockSec / 0.55f)).coerceIn(0.001f, 0.5f)
        slowLufsAlpha = (1f - exp(-blockSec / 3.50f)).coerceIn(0.0002f, 0.2f)
        // Asymmetric gain riding: faster cut on loud jumps (0.35 s), gentle boost on quiet songs (0.85 s)
        gainCutAlpha = (1f - exp(-blockSec / 0.35f)).coerceIn(0.001f, 0.5f)
        gainBoostAlpha = (1f - exp(-blockSec / 0.85f)).coerceIn(0.0005f, 0.3f)
        limiterReleaseAlpha = (1f - exp(-1f / (0.090f * sampleRate))).coerceIn(1e-5f, 0.1f)
        resetForNewTrack(initiallyEnabled)
    }

    fun resetForNewTrack(initiallyEnabled: Boolean) {
        hsZ1L = 0f; hsZ2L = 0f; hsZ1R = 0f; hsZ2R = 0f
        hpZ1L = 0f; hpZ2L = 0f; hpZ1R = 0f; hpZ2R = 0f
        smoothedMeanSq = 0.046f
        measuredLufs = -14.0f
        currentGainDb = 0.0f
        appliedGainDb = 0.0f
        activeFramesOnTrack = 0L
        limiterGain = 1.0f
        toggleAmount = if (initiallyEnabled) 1f else 0f
    }

    fun processPcm16Buffer(
        input: ByteBuffer,
        output: ByteBuffer,
        frames: Int,
        channels: Int,
        params: AutoSenseLoudnessParams
    ) {
        processBuffer(input, output, frames, channels, params, isFloat = false)
    }

    fun processPcmFloatBuffer(
        input: ByteBuffer,
        output: ByteBuffer,
        frames: Int,
        channels: Int,
        params: AutoSenseLoudnessParams
    ) {
        processBuffer(input, output, frames, channels, params, isFloat = true)
    }

    private fun processBuffer(
        input: ByteBuffer,
        output: ByteBuffer,
        frames: Int,
        channels: Int,
        params: AutoSenseLoudnessParams,
        isFloat: Boolean
    ) {
        val targetToggle = if (params.enabled) 1f else 0f
        val toggleStep = 1f / (sampleRate * TOGGLE_SECONDS).coerceAtLeast(1f)
        val targetLufs = params.effectiveTargetLufs()
        val maxBoost = params.maxBoostDb.coerceIn(0f, 12f)
        val maxCut = params.maxCutDb.coerceIn(0f, 18f)
        val fastLockLimitFrames = (sampleRate * 1.5f).toLong()

        var frame = 0
        while (frame < frames) {
            val block = min(BLOCK_FRAMES, frames - frame)
            val prevLinearGain = dbToLinear(currentGainDb)

            var blockSqSum = 0.0
            val blockInL = FloatArray(block)
            val blockInR = if (channels == 2) FloatArray(block) else blockInL

            for (b in 0 until block) {
                val l: Float
                val r: Float
                if (isFloat) {
                    val rawL = input.getFloat()
                    l = if (rawL.isFinite()) rawL.coerceIn(-1.5f, 1.5f) else 0f
                    r = if (channels == 2) {
                        val rawR = input.getFloat()
                        if (rawR.isFinite()) rawR.coerceIn(-1.5f, 1.5f) else 0f
                    } else l
                } else {
                    l = input.getShort() * INV_PCM16
                    r = if (channels == 2) input.getShort() * INV_PCM16 else l
                }
                blockInL[b] = l
                if (channels == 2) blockInR[b] = r

                val kwL = applyKWeightLeft(l)
                val kwR = if (channels == 2) applyKWeightRight(r) else kwL
                // ITU-R BS.1770 stereo channel sum of squares (G_L = G_R = 1.0)
                blockSqSum += (kwL * kwL + kwR * kwR).toDouble()
            }

            val blockMeanSq = (blockSqSum / block).toFloat()
            val momentaryLufs = -0.691f + 10f * log10(max(blockMeanSq, 1e-10f))

            // Gate silence & quiet intros so we never boost dead air or fade-outs
            val relativeGateLufs = measuredLufs - 12.0f
            if (momentaryLufs >= ABSOLUTE_GATE_LUFS && momentaryLufs >= relativeGateLufs) {
                val isInitialLock = activeFramesOnTrack < fastLockLimitFrames
                val alpha = if (isInitialLock) fastLufsAlpha else slowLufsAlpha
                if (activeFramesOnTrack == 0L) {
                    smoothedMeanSq = blockMeanSq
                } else {
                    smoothedMeanSq += (blockMeanSq - smoothedMeanSq) * alpha
                }
                if (!smoothedMeanSq.isFinite() || smoothedMeanSq < 1e-10f) {
                    smoothedMeanSq = 1e-10f
                }
                measuredLufs = (-0.691f + 10f * log10(smoothedMeanSq)).coerceIn(-48.0f, 0.0f)
                activeFramesOnTrack += block
            }

            val desiredGainDb = if (activeFramesOnTrack > 0L) {
                (targetLufs - measuredLufs).coerceIn(-maxCut, maxBoost)
            } else {
                0.0f
            }

            val gainAlpha = if (desiredGainDb < currentGainDb) gainCutAlpha else gainBoostAlpha
            currentGainDb += (desiredGainDb - currentGainDb) * gainAlpha
            if (!currentGainDb.isFinite()) currentGainDb = 0.0f

            val nextLinearGain = dbToLinear(currentGainDb)
            val gainStep = (nextLinearGain - prevLinearGain) / block
            var linGain = prevLinearGain

            for (b in 0 until block) {
                linGain += gainStep
                toggleAmount = when {
                    toggleAmount < targetToggle -> min(targetToggle, toggleAmount + toggleStep)
                    toggleAmount > targetToggle -> max(targetToggle, toggleAmount - toggleStep)
                    else -> toggleAmount
                }

                val inL = blockInL[b]
                val inR = blockInR[b]

                var procL = inL * linGain
                var procR = inR * linGain

                // Stereo-linked true-peak safety limiter (-1.0 dBTP ceiling)
                val peak = max(abs(procL), abs(procR)) * limiterGain
                limiterGain = if (peak > LIMITER_CEILING) {
                    (limiterGain * LIMITER_CEILING / peak).coerceAtLeast(0.15f)
                } else {
                    limiterGain + (1f - limiterGain) * limiterReleaseAlpha
                }
                if (!limiterGain.isFinite()) limiterGain = 1f

                procL *= limiterGain
                procR *= limiterGain

                val mixL = inL + (procL - inL) * toggleAmount
                val mixR = inR + (procR - inR) * toggleAmount

                if (isFloat) {
                    output.putFloat(softClipFloat(mixL))
                    if (channels == 2) {
                        output.putFloat(softClipFloat(mixR))
                    }
                } else {
                    output.putShort(toPcm16(mixL))
                    if (channels == 2) {
                        output.putShort(toPcm16(mixR))
                    }
                }
            }

            appliedGainDb = currentGainDb * toggleAmount
            frame += block
        }
    }

    /** Convenience float-array runner for unit tests (interleaved stereo). */
    fun processStereoFloat(
        stereoIn: FloatArray,
        params: AutoSenseLoudnessParams
    ): FloatArray {
        val frames = stereoIn.size / 2
        val inBuf = ByteBuffer.allocate(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames * 2) {
            val s = stereoIn[i]
            val safe = if (s.isFinite()) s.coerceIn(-1f, 1f) else 0f
            inBuf.putShort((safe * 32767f).roundToInt().toShort())
        }
        inBuf.flip()
        val outBuf = ByteBuffer.allocate(frames * 4).order(ByteOrder.nativeOrder())
        processPcm16Buffer(inBuf, outBuf, frames, 2, params)
        outBuf.flip()
        val outFloat = FloatArray(frames * 2)
        for (i in 0 until frames * 2) {
            outFloat[i] = outBuf.getShort() * INV_PCM16
        }
        return outFloat
    }

    private fun applyKWeightLeft(x: Float): Float {
        val y1 = hsB0 * x + hsZ1L
        hsZ1L = hsB1 * x - hsA1 * y1 + hsZ2L
        hsZ2L = hsB2 * x - hsA2 * y1

        val y2 = hpB0 * y1 + hpZ1L
        hpZ1L = hpB1 * y1 - hpA1 * y2 + hpZ2L
        hpZ2L = hpB2 * y1 - hpA2 * y2
        return if (y2.isFinite()) y2 else 0f
    }

    private fun applyKWeightRight(x: Float): Float {
        val y1 = hsB0 * x + hsZ1R
        hsZ1R = hsB1 * x - hsA1 * y1 + hsZ2R
        hsZ2R = hsB2 * x - hsA2 * y1

        val y2 = hpB0 * y1 + hpZ1R
        hpZ1R = hpB1 * y1 - hpA1 * y2 + hpZ2R
        hpZ2R = hpB2 * y1 - hpA2 * y2
        return if (y2.isFinite()) y2 else 0f
    }

    private fun computeKWeightingCoeffs(sr: Double) {
        // Stage 1: RBJ High-Shelf (+4.0 dB @ 1681.97 Hz, Q = 0.7071) matching ITU-R BS.1770-4
        val shelfGainDb = 4.0
        val a = 10.0.pow(shelfGainDb / 40.0)
        val w0Hs = 2.0 * PI * min(1681.97, 0.35 * sr) / sr
        val cosHs = cos(w0Hs)
        val sinHs = sin(w0Hs)
        val alphaHs = sinHs / sqrt(2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alphaHs
        val a0Hs = (a + 1.0) - (a - 1.0) * cosHs + twoSqrtAAlpha
        hsB0 = (a * ((a + 1.0) + (a - 1.0) * cosHs + twoSqrtAAlpha) / a0Hs).toFloat()
        hsB1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosHs) / a0Hs).toFloat()
        hsB2 = (a * ((a + 1.0) + (a - 1.0) * cosHs - twoSqrtAAlpha) / a0Hs).toFloat()
        hsA1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosHs) / a0Hs).toFloat()
        hsA2 = (((a + 1.0) - (a - 1.0) * cosHs - twoSqrtAAlpha) / a0Hs).toFloat()

        // Stage 2: 2nd-order Butterworth High-Pass (38.135 Hz, Q = 0.5003) matching BS.1770 RLB
        val w0Hp = 2.0 * PI * 38.135 / sr
        val cosHp = cos(w0Hp)
        val sinHp = sin(w0Hp)
        val alphaHp = sinHp / (2.0 * 0.5003)
        val a0Hp = 1.0 + alphaHp
        hpB0 = ((1.0 + cosHp) * 0.5 / a0Hp).toFloat()
        hpB1 = (-(1.0 + cosHp) / a0Hp).toFloat()
        hpB2 = ((1.0 + cosHp) * 0.5 / a0Hp).toFloat()
        hpA1 = (-2.0 * cosHp / a0Hp).toFloat()
        hpA2 = ((1.0 - alphaHp) / a0Hp).toFloat()
    }

    private fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)

    private fun softClipFloat(sample: Float): Float {
        if (!sample.isFinite()) return 0f
        val a = abs(sample)
        return if (a <= SOFT_KNEE) {
            sample
        } else {
            (SOFT_KNEE + (1f - SOFT_KNEE) * tanh((a - SOFT_KNEE) / (1f - SOFT_KNEE))) *
                if (sample < 0f) -1f else 1f
        }.coerceIn(-1f, 1f)
    }

    private fun toPcm16(sample: Float): Short {
        val shaped = softClipFloat(sample)
        return (shaped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
    }
}

package com.example.myplayer.myplayerfx.audio

import android.content.Context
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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class SpatialMode { Crossfeed, Speakers }

/**
 * Apple Music–inspired Dolby Atmos & Spatialize Stereo rendering profiles:
 * - [APPLE_VOCAL_360]: Anchors correlated lead vocals dead-center at 0° front (with 4.25 kHz concha
 *   presence) while separating backing vocals, harmonies, and call-and-response layers via
 *   Avendano–Jot–Vickers Inter-Channel Coherence (ICC) into a 360° revolving HRTF dome with rear
 *   7.8 kHz pinna notches and 9.6 kHz overhead elevation cues.
 * - [STUDIO_7_1_4]: Fixed-coordinate 7.1.4 virtual studio bed + overhead height array (no orbit LFO).
 * - [CONCERT_HALL]: Wide 7.1.4 concert dome with cross-coupled acoustic hall reflections and height air.
 */
enum class DolbyAtmosMode(val id: String, val label: String, val subtitle: String) {
    STUDIO_7_1_4(
        id = "studio_7_1_4",
        label = "Dolby 7.1.4",
        subtitle = "Lead vocals stay centered in crisp stereo while instruments spread across fixed 7.1.4 surround & height speakers (no revolving)"
    ),
    CONCERT_HALL(
        id = "concert_hall",
        label = "Concert Dome",
        subtitle = "Expansive 7.1.4 hall envelopment with deep rear reflections and elevated overhead air"
    ),
    APPLE_VOCAL_360(
        id = "apple_vocal_360",
        label = "Spatial 360° Orbit",
        subtitle = "Lead vocal locked at 0° front while backing vocals & harmonies revolve 360° around & behind you"
    );

    companion object {
        fun fromId(id: String?): DolbyAtmosMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) }
                ?: STUDIO_7_1_4
    }
}

/**
 * Desktop-safe status helper for Dolby Atmos 7.1.4 binaural rendering.
 * Avoids Android-only MediaCodecList / AudioManager.spatializer APIs on Windows.
 */
object AtmosPlatformSpatializer {
    fun hasHardwareDolbyDecoder(): Boolean = false

    fun isSystemSpatializerAvailable(@Suppress("UNUSED_PARAMETER") context: Context?): Boolean = false

    fun isSystemSpatializerEnabled(@Suppress("UNUSED_PARAMETER") context: Context?): Boolean = false

    fun isHeadTrackerAvailable(@Suppress("UNUSED_PARAMETER") context: Context?): Boolean = false

    fun decoderStatusLabel(active: Boolean): String =
        if (active) "7.1.4 Binaural Active" else "7.1.4 Ready"

    fun spatializerStatusLabel(
        @Suppress("UNUSED_PARAMETER") context: Context?,
        active: Boolean,
        mode: DolbyAtmosMode
    ): String = if (!active) "Off" else mode.label
}

data class SpatialParams(
    val enabled: Boolean = false,
    val mode: SpatialMode = SpatialMode.Crossfeed,
    /** crossfeed: where the other side's sound starts being shadowed by the head */
    val cutoffHz: Float = 700f,
    /** crossfeed: how much quieter the other side arrives */
    val feedDb: Float = 4.5f,
    /** virtual speakers: how far each one sits from straight ahead, degrees */
    val speakerAngle: Float = 30f,
    val amount: Float = 1f,
    /** 5.1 / 7.1 (atmos) streams & Apple-style stereo-to-7.1.4 binaural object upmixer */
    val surround: Boolean = false,
    val atmosMode: DolbyAtmosMode = DolbyAtmosMode.STUDIO_7_1_4,
    /** 0..1: How strongly backing vocals & ambient objects separate from the 0° lead vocal */
    val atmosObjectSeparation: Float = 0.82f,
    /** 0..1: 360° dome depth, rear 7.8 kHz pinna cues, and overhead height immersion */
    val atmosDomeImmersion: Float = 0.85f,
    /** both ears hear the whole mix (one earbud, hearing in one ear) */
    val mono: Boolean = false,
)

/**
 * Headphone Spatial Audio & Apple-grade Dolby Atmos 7.1.4 / 360° Vocal-Object Binaural Renderer:
 * - Multi-channel (3..8ch 5.1/7.1/E-AC-3 JOC): Spherical-head Woodworth ITD + head-shadow shelf
 *   + front 4.25 kHz concha presence + rear 7.8 kHz pinna notch disambiguation.
 * - Stereo (2ch): Coherence-guided Lead-Vocal 0° Front Lock + Backing-Vocal 360° Object Sphere
 *   + 7.1.4 decorrelated surround & overhead height bed with smooth click-free wet/dry crossfade.
 */
@UnstableApi
@Suppress("DEPRECATION")
class SpatialAudioProcessor(private val service: AudioFxService) : AudioProcessor {

    private var pendingFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingSurround = false
    private var sampleRate = 0
    private var inChannels = 0
    private var surround = false

    private var buffer: ByteBuffer = EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    private var inputEnded = false

    private var amount = 0f
    private var atmosAmount = 0f
    private var monoAmount = 0f
    private var crossfeed: Crossfeed? = null
    private var head: HeadRenderer? = null
    private var headAngle = Float.NaN
    private var headChannels = 0
    private var atmosUpmixer: AppleAtmosStereoUpmixer? = null

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val params = service.spatial
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return notSet()
        return when (inputAudioFormat.channelCount) {
            2 -> {
                pendingSurround = false
                pendingFormat = inputAudioFormat
                inputAudioFormat
            }
            // atmos and other surround streams are rendered to two ears when asked, whatever the stereo setting is
            in 3..8 -> if (params.surround) {
                pendingSurround = true
                pendingFormat = inputAudioFormat
                AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
            } else notSet()
            else -> notSet()
        }
    }

    private fun notSet(): AudioProcessor.AudioFormat {
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        return AudioProcessor.AudioFormat.NOT_SET
    }

    override fun isActive(): Boolean = pendingFormat != AudioProcessor.AudioFormat.NOT_SET

    // skips copying through spatial audio when atmos, stereo crossfeed/speakers, and mono fold-down are all off or bit-perfect bypass is active
    fun canBypass(): Boolean {
        if (inChannels > 2) return false
        if (service.bitPerfectBypass) return true
        if (surround || inChannels == 0) return false
        val params = service.spatial
        if (params.surround || atmosAmount > 0f) return false
        val target = if (params.enabled && !service.stage.enabled) params.amount.finiteOr(1f).coerceIn(0f, 1f) else 0f
        return target == 0f && amount == 0f && !params.mono && monoAmount == 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (inChannels == 0 || sampleRate <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        if (service.bitPerfectBypass) {
            passthroughOrDownmix(inputBuffer)
            return
        }
        val frames = bytes / (2 * inChannels)
        val params = service.spatial
        val scale = 1f / 32768f

        // 1. Multi-channel 5.1 / 7.1 / E-AC-3 JOC discrete surround bed -> 3D binaural with rear pinna cues
        if (inChannels > 2) {
            if (!surround) {
                passthroughOrDownmix(inputBuffer)
                return
            }
            val renderer = head?.takeIf { headChannels == inChannels }
                ?: HeadRenderer(sampleRate, surroundAzimuths(inChannels)).also {
                    head = it
                    headChannels = inChannels
                    headAngle = Float.NaN
                }
            val out = replaceOutputBuffer(frames * 4)
            val frame = FloatArray(inChannels)
            for (f in 0 until frames) {
                for (c in 0 until inChannels) frame[c] = inputBuffer.getShort() * scale
                renderer.render(frame)
                out.putShort(toPcm(renderer.left * SurroundGain))
                out.putShort(toPcm(renderer.right * SurroundGain))
            }
            if (inputBuffer.hasRemaining()) inputBuffer.position(inputBuffer.limit())
            out.flip()
            return
        }

        // 2. Stereo (2ch) pipeline: Apple-grade Dolby Atmos 7.1.4 + 360° Vocal-Object Upmixer & Stereo Spatial
        val atmosTarget = if (params.surround) 1f else 0f
        val spatialTarget = if (!params.surround && params.enabled && !service.stage.enabled) {
            params.amount.finiteOr(1f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val monoTarget = if (params.mono) 1f else 0f

        val out = replaceOutputBuffer(bytes)
        if (atmosTarget == 0f && atmosAmount == 0f &&
            spatialTarget == 0f && amount == 0f &&
            monoTarget == 0f && monoAmount == 0f
        ) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val step = 1f / (sampleRate * ToggleSeconds).coerceAtLeast(1f)
        val upmixer = if (atmosTarget > 0f || atmosAmount > 0f) {
            (atmosUpmixer?.takeIf { it.sampleRate == sampleRate }
                ?: AppleAtmosStereoUpmixer(sampleRate).also { atmosUpmixer = it }).apply {
                configure(
                    mode = params.atmosMode,
                    separation = params.atmosObjectSeparation.finiteOr(0.82f).coerceIn(0f, 1f),
                    immersion = params.atmosDomeImmersion.finiteOr(0.85f).coerceIn(0f, 1f)
                )
            }
        } else null

        val cf = if (params.mode == SpatialMode.Crossfeed && (spatialTarget > 0f || amount > 0f)) {
            val cHz = params.cutoffHz.finiteOr(700f)
            val fDb = params.feedDb.finiteOr(4.5f)
            crossfeed?.takeIf { it.matches(cHz, fDb) }
                ?: Crossfeed(sampleRate, cHz, fDb, crossfeed).also { crossfeed = it }
        } else null

        val spkRenderer = if (params.mode == SpatialMode.Speakers && (spatialTarget > 0f || amount > 0f)) {
            val angle = params.speakerAngle.finiteOr(30f).coerceIn(5f, 90f)
            head?.takeIf { headChannels == 2 && headAngle == angle }
                ?: HeadRenderer(sampleRate, floatArrayOf(-angle, angle)).also {
                    head = it
                    headChannels = 2
                    headAngle = angle
                }
        } else null
        val spkFrame = if (spkRenderer != null) FloatArray(2) else null

        for (f in 0 until frames) {
            val rawL = inputBuffer.getShort() * scale
            val rawR = inputBuffer.getShort() * scale

            var outL = rawL
            var outR = rawR

            // Smooth Crossfeed / Virtual Speakers when standard Spatial Audio is active
            amount = glide(amount, spatialTarget, step)
            if (amount > 0f) {
                if (cf != null) {
                    cf.process(rawL, rawR)
                    outL += (cf.left - rawL) * amount
                    outR += (cf.right - rawR) * amount
                } else if (spkRenderer != null && spkFrame != null) {
                    spkFrame[0] = rawL
                    spkFrame[1] = rawR
                    spkRenderer.render(spkFrame)
                    outL += (spkRenderer.left * SpeakerGain - rawL) * amount
                    outR += (spkRenderer.right * SpeakerGain - rawR) * amount
                }
            }

            // Apple-style Dolby Atmos 7.1.4 + Coherence Lead/Background Vocal 360° Upmixer
            atmosAmount = glide(atmosAmount, atmosTarget, step)
            if (atmosAmount > 0f && upmixer != null) {
                upmixer.processFrame(outL, outR)
                outL += (upmixer.outL - outL) * atmosAmount
                outR += (upmixer.outR - outR) * atmosAmount
            }

            // Accessibility / Single-Earbud Mono Fold-Down (applied last so one earbud hears everything)
            monoAmount = glide(monoAmount, monoTarget, step)
            if (monoAmount > 0f) {
                val m = (outL + outR) * 0.5f
                outL += (m - outL) * monoAmount
                outR += (m - outR) * monoAmount
            }

            out.putShort(toPcm(outL))
            out.putShort(toPcm(outR))
        }

        if (inputBuffer.hasRemaining()) inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun passthroughOrDownmix(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (inChannels <= 2) {
            val out = replaceOutputBuffer(bytes)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val frames = bytes / (2 * inChannels)
        val out = replaceOutputBuffer(frames * 4)
        for (f in 0 until frames) {
            val fl = inputBuffer.getShort().toFloat()
            val fr = inputBuffer.getShort().toFloat()
            var l = fl
            var r = fr
            when (inChannels) {
                3 -> {
                    val fc = inputBuffer.getShort().toFloat()
                    l += 0.707f * fc
                    r += 0.707f * fc
                }
                4 -> {
                    val bl = inputBuffer.getShort().toFloat()
                    val br = inputBuffer.getShort().toFloat()
                    l += 0.707f * bl
                    r += 0.707f * br
                }
                5 -> {
                    val fc = inputBuffer.getShort().toFloat()
                    val bl = inputBuffer.getShort().toFloat()
                    val br = inputBuffer.getShort().toFloat()
                    l += 0.707f * (fc + bl)
                    r += 0.707f * (fc + br)
                }
                6 -> {
                    val fc = inputBuffer.getShort().toFloat()
                    inputBuffer.getShort() // LFE
                    val bl = inputBuffer.getShort().toFloat()
                    val br = inputBuffer.getShort().toFloat()
                    l += 0.707f * (fc + bl)
                    r += 0.707f * (fc + br)
                }
                7 -> {
                    val fc = inputBuffer.getShort().toFloat()
                    inputBuffer.getShort() // LFE
                    val bc = inputBuffer.getShort().toFloat()
                    val sl = inputBuffer.getShort().toFloat()
                    val sr = inputBuffer.getShort().toFloat()
                    l += 0.707f * (fc + sl + 0.707f * bc)
                    r += 0.707f * (fc + sr + 0.707f * bc)
                }
                else -> {
                    val fc = inputBuffer.getShort().toFloat()
                    inputBuffer.getShort() // LFE
                    val bl = inputBuffer.getShort().toFloat()
                    val br = inputBuffer.getShort().toFloat()
                    val sl = inputBuffer.getShort().toFloat()
                    val sr = inputBuffer.getShort().toFloat()
                    for (c in 8 until inChannels) inputBuffer.getShort()
                    l += 0.707f * (fc + bl + sl)
                    r += 0.707f * (fc + br + sr)
                }
            }
            out.putShort(l.roundToInt().coerceIn(-32768, 32767).toShort())
            out.putShort(r.roundToInt().coerceIn(-32768, 32767).toShort())
        }
        if (inputBuffer.hasRemaining()) inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun glide(value: Float, target: Float, step: Float): Float =
        if (target > value) minOf(target, value + step) else maxOf(target, value - step)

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
            if (format.sampleRate != sampleRate || format.channelCount != inChannels || pendingSurround != surround) {
                sampleRate = format.sampleRate
                inChannels = format.channelCount
                surround = pendingSurround
                crossfeed = null
                head = null
                headAngle = Float.NaN
                headChannels = 0
                atmosUpmixer = null
            }
        }
        crossfeed?.clear()
        head?.clear()
        atmosUpmixer?.clear()
        val params = service.spatial
        atmosAmount = if (inChannels == 2 && params.surround) 1f else 0f
        amount = if (!params.surround && params.enabled && !service.stage.enabled) {
            params.amount.finiteOr(1f).coerceIn(0f, 1f)
        } else 0f
        monoAmount = if (params.mono) 1f else 0f
    }

    override fun reset() {
        flush()
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        sampleRate = 0
        inChannels = 0
        surround = false
    }

    /**
     * Apple Music "Spatialize Stereo" + Dolby Atmos 7.1.4 Object Upmixer for 2-channel sources:
     *
     * 1. LR4 Sub-Band Decomposition (<95 Hz phase-coherent LFE bed, 95..5200 Hz Vocal & Harmonic Core,
     *    >5200 Hz Air & Elevation band).
     * 2. Avendano–Jot–Vickers Short-Time Inter-Channel Coherence (ICC):
     *    - High-coherence correlated center -> Dry Lead Vocal anchored at 0° front with 4.25 kHz
     *      concha resonance + 9.4 ms front stage reflection.
     *    - Off-center / stereo backing vocal & harmonic residual (220..4800 Hz) -> Independent 3D
     *      Vocal/Harmony Object rendered with Woodworth ITD, 2.7 kHz far-ear head shadow, dynamic
     *      7.8 kHz Rear Pinna Notch (-10.5 dB behind the head), and 9.6 kHz overhead elevation cues.
     *    - Diffuse stereo field -> 90° All-Pass decorrelated 7.1.4 surround & height bed.
     */
    private class AppleAtmosStereoUpmixer(val sampleRate: Int) {
        private var mode: DolbyAtmosMode = DolbyAtmosMode.STUDIO_7_1_4
        private var separation: Float = 0.82f
        private var immersion: Float = 0.85f

        // 4th-order Linkwitz-Riley crossovers: 95 Hz (LFE / Vocal-Core) and 5200 Hz (Vocal-Core / Air)
        private val subLp1L = AtmBiquad(); private val subLp2L = AtmBiquad()
        private val subLp1R = AtmBiquad(); private val subLp2R = AtmBiquad()
        private val subHp1L = AtmBiquad(); private val subHp2L = AtmBiquad()
        private val subHp1R = AtmBiquad(); private val subHp2R = AtmBiquad()

        private val airLp1L = AtmBiquad(); private val airLp2L = AtmBiquad()
        private val airLp1R = AtmBiquad(); private val airLp2R = AtmBiquad()
        private val airHp1L = AtmBiquad(); private val airHp2L = AtmBiquad()
        private val airHp1R = AtmBiquad(); private val airHp2R = AtmBiquad()

        // Band-focus filter (220 Hz HP) so bass transients never leak into the 360° backing-vocal object
        private val objHp = AtmBiquad()

        // HRTF Spectral Cues
        private val leadConcha = AtmBiquad()
        private val objPinnaL = AtmBiquad()
        private val objPinnaR = AtmBiquad()
        private val rearBedNotchL = AtmBiquad()
        private val rearBedNotchR = AtmBiquad()
        private val heightCueL = AtmBiquad()
        private val heightCueR = AtmBiquad()

        // 90-degree unity-gain all-pass decorrelators (canonical y = c*(x - yPrev) + xPrev, |H(w)| == 1)
        private var ap1xL = 0f; private var ap1yL = 0f
        private var ap2xL = 0f; private var ap2yL = 0f
        private var ap1xR = 0f; private var ap1yR = 0f
        private var ap2xR = 0f; private var ap2yR = 0f
        private var apObj1x = 0f; private var apObj1y = 0f
        private var apObj2x = 0f; private var apObj2y = 0f
        private val apCoeff1L: Float
        private val apCoeff2L: Float
        private val apCoeff1R: Float
        private val apCoeff2R: Float
        private val apCoeffObj1: Float
        private val apCoeffObj2: Float

        // Avendano-Jot-Vickers short-time coherence state
        private var eLL = 1e-6f
        private var eRR = 1e-6f
        private var eLR = 0f
        private var smoothLeadMask = 0.7f
        private val cohAlpha: Float
        private val maskAlpha: Float

        // Woodworth spherical-head ITD ring buffers for 360° revolving backing-vocal object
        private val objItdL = FloatArray(ITD_SIZE)
        private val objItdR = FloatArray(ITD_SIZE)
        private var itdWrite = 0
        private val maxItdSamples: Float
        private var objShadowL = 0f
        private var objShadowR = 0f
        private val shadowAlpha: Float

        // 7.1.4 Virtual Room & Height Reflection Delay Ring (power-of-two, covers up to 85ms @ 96kHz)
        private val bedRingL = FloatArray(ROOM_RING_SIZE)
        private val bedRingR = FloatArray(ROOM_RING_SIZE)
        private val frontRing = FloatArray(FRONT_RING_SIZE)
        private var roomWrite = 0
        private var frontWrite = 0
        private var hallFbL = 0f
        private var hallFbR = 0f

        private val tapFrontCenter: Int
        private val tapSideSurroundL: Int
        private val tapSideSurroundR: Int
        private val tapRearSurroundL: Int
        private val tapRearSurroundR: Int
        private val tapHeightL: Int
        private val tapHeightR: Int
        private val tapHallLateL: Int
        private val tapHallLateR: Int

        // Dynamic 360° Object Trajectory state (updated smoothly per sample; pinna biquads every 32 frames)
        private var orbitPhase = 0.0
        private var phaseInc = 0.0
        private var controlCounter = 0
        private var cachedRearness = -1f

        var outL = 0f
            private set
        var outR = 0f
            private set

        init {
            val sr = sampleRate.coerceAtLeast(8000).toDouble()
            val nyqSafe = (sr * 0.46).coerceAtLeast(1200.0)

            val subHz = 95.0.coerceAtMost(nyqSafe * 0.25)
            val airHz = 5200.0.coerceIn(subHz + 400.0, nyqSafe)
            subLp1L.setButterworthLowPass(sr, subHz); subLp2L.setButterworthLowPass(sr, subHz)
            subLp1R.setButterworthLowPass(sr, subHz); subLp2R.setButterworthLowPass(sr, subHz)
            subHp1L.setButterworthHighPass(sr, subHz); subHp2L.setButterworthHighPass(sr, subHz)
            subHp1R.setButterworthHighPass(sr, subHz); subHp2R.setButterworthHighPass(sr, subHz)

            airLp1L.setButterworthLowPass(sr, airHz); airLp2L.setButterworthLowPass(sr, airHz)
            airLp1R.setButterworthLowPass(sr, airHz); airLp2R.setButterworthLowPass(sr, airHz)
            airHp1L.setButterworthHighPass(sr, airHz); airHp2L.setButterworthHighPass(sr, airHz)
            airHp1R.setButterworthHighPass(sr, airHz); airHp2R.setButterworthHighPass(sr, airHz)

            val objHpHz = 220.0.coerceAtMost(nyqSafe * 0.35)
            objHp.setButterworthHighPass(sr, objHpHz)

            val conchaHz = 4250.0.coerceAtMost(nyqSafe)
            leadConcha.setPeakingDb(sr, conchaHz, q = 1.35, gainDb = 3.1)

            val rearNotchHz = 7800.0.coerceAtMost(nyqSafe)
            rearBedNotchL.setPeakingDb(sr, rearNotchHz, q = 2.6, gainDb = -8.5)
            rearBedNotchR.setPeakingDb(sr, rearNotchHz, q = 2.6, gainDb = -8.5)
            objPinnaL.setPeakingDb(sr, rearNotchHz, q = 2.8, gainDb = 0.0)
            objPinnaR.setPeakingDb(sr, rearNotchHz, q = 2.8, gainDb = 0.0)

            val heightHz = 9600.0.coerceAtMost(nyqSafe)
            heightCueL.setPeakingDb(sr, heightHz, q = 1.9, gainDb = 2.8)
            heightCueR.setPeakingDb(sr, heightHz, q = 1.9, gainDb = 2.8)

            apCoeff1L = allPassCoeff(sr, 340.0.coerceAtMost(nyqSafe * 0.5))
            apCoeff2L = allPassCoeff(sr, 1480.0.coerceAtMost(nyqSafe * 0.8))
            apCoeff1R = allPassCoeff(sr, 470.0.coerceAtMost(nyqSafe * 0.55))
            apCoeff2R = allPassCoeff(sr, 2130.0.coerceAtMost(nyqSafe * 0.85))
            apCoeffObj1 = allPassCoeff(sr, 620.0.coerceAtMost(nyqSafe * 0.6))
            apCoeffObj2 = allPassCoeff(sr, 2450.0.coerceAtMost(nyqSafe * 0.88))

            cohAlpha = exp(-1.0 / (sr * 0.014)).toFloat()
            maskAlpha = exp(-1.0 / (sr * 0.008)).toFloat()
            maxItdSamples = (0.00066 * sr).toFloat().coerceIn(2f, (ITD_SIZE - 4).toFloat())
            shadowAlpha = exp(-2.0 * PI * 2700.0.coerceAtMost(nyqSafe) / sr).toFloat()

            tapFrontCenter = ((0.0094 * sr).toInt()).coerceIn(4, FRONT_RING_SIZE - 4)
            tapSideSurroundL = ((0.0173 * sr).toInt()).coerceIn(8, ROOM_RING_SIZE - 8)
            tapSideSurroundR = ((0.0197 * sr).toInt()).coerceIn(8, ROOM_RING_SIZE - 8)
            tapRearSurroundL = ((0.0279 * sr).toInt()).coerceIn(12, ROOM_RING_SIZE - 8)
            tapRearSurroundR = ((0.0311 * sr).toInt()).coerceIn(12, ROOM_RING_SIZE - 8)
            tapHeightL = ((0.0149 * sr).toInt()).coerceIn(8, ROOM_RING_SIZE - 8)
            tapHeightR = ((0.0163 * sr).toInt()).coerceIn(8, ROOM_RING_SIZE - 8)
            tapHallLateL = ((0.0389 * sr).toInt()).coerceIn(16, ROOM_RING_SIZE - 8)
            tapHallLateR = ((0.0433 * sr).toInt()).coerceIn(16, ROOM_RING_SIZE - 8)

            updateOrbitRate()
        }

        fun configure(mode: DolbyAtmosMode, separation: Float, immersion: Float) {
            if (this.mode != mode) {
                this.mode = mode
                updateOrbitRate()
            }
            this.separation = separation
            this.immersion = immersion
        }

        private fun updateOrbitRate() {
            val sr = sampleRate.coerceAtLeast(8000).toDouble()
            phaseInc = when (mode) {
                DolbyAtmosMode.APPLE_VOCAL_360 -> (2.0 * PI * 0.087) / sr
                DolbyAtmosMode.STUDIO_7_1_4 -> 0.0
                DolbyAtmosMode.CONCERT_HALL -> (2.0 * PI * 0.040) / sr
            }
            orbitPhase = if (mode == DolbyAtmosMode.STUDIO_7_1_4) {
                2.06
            } else {
                0.0
            }
        }

        fun processFrame(inL: Float, inR: Float) {
            val subL = subLp2L.process(subLp1L.process(inL))
            val subR = subLp2R.process(subLp1R.process(inR))
            val highAllL = subHp2L.process(subHp1L.process(inL))
            val highAllR = subHp2R.process(subHp1R.process(inR))

            val coreL = airLp2L.process(airLp1L.process(highAllL))
            val coreR = airLp2R.process(airLp1R.process(highAllR))
            val airL = airHp2L.process(airHp1L.process(highAllL))
            val airR = airHp2R.process(airHp1R.process(highAllR))

            eLL = cohAlpha * eLL + (1f - cohAlpha) * (coreL * coreL)
            eRR = cohAlpha * eRR + (1f - cohAlpha) * (coreR * coreR)
            eLR = cohAlpha * eLR + (1f - cohAlpha) * (coreL * coreR)
            val denom = sqrt(eLL * eRR) + 1e-8f
            val icc = (eLR / denom).coerceIn(0f, 1f)

            val exponent = 1.35f + 1.25f * separation
            val rawLeadMask = icc.pow(exponent)
            smoothLeadMask = maskAlpha * smoothLeadMask + (1f - maskAlpha) * rawLeadMask

            val coreMid = (coreL + coreR) * 0.5f
            val coreSide = (coreL - coreR) * 0.5f
            val airMid = (airL + airR) * 0.5f
            val airSide = (airL - airR) * 0.5f

            val leadCenterDry = coreMid * smoothLeadMask + airMid * (smoothLeadMask * 0.85f)
            val leadFront = leadConcha.process(leadCenterDry)
            frontRing[frontWrite] = leadFront
            val frontEarly = frontRing[(frontWrite - tapFrontCenter) and (FRONT_RING_SIZE - 1)]
            frontWrite = (frontWrite + 1) and (FRONT_RING_SIZE - 1)
            val anchoredLead = if (mode == DolbyAtmosMode.STUDIO_7_1_4) {
                leadFront * 0.98f + frontEarly * (0.06f * immersion)
            } else {
                leadFront * 0.94f + frontEarly * (0.11f * immersion)
            }

            val offCenterVocal = coreMid * (1f - smoothLeadMask)
            val objIn = objHp.process(offCenterVocal * 0.95f + coreSide * 0.92f) + airSide * 0.40f
            val o1 = apCoeffObj1 * (objIn - apObj1y) + apObj1x; apObj1x = objIn; apObj1y = o1
            val objStem = apCoeffObj2 * (o1 - apObj2y) + apObj2x; apObj2x = o1; apObj2y = objStem

            val ang = orbitPhase
            val sinAz = sin(ang).toFloat()
            val cosAz = cos(ang).toFloat()
            val rearness = ((-cosAz).coerceIn(0f, 1f)) * immersion

            if ((controlCounter++ and 31) == 0 && abs(rearness - cachedRearness) > 0.02f) {
                cachedRearness = rearness
                val sr = sampleRate.coerceAtLeast(8000).toDouble()
                val nyqSafe = (sr * 0.46).coerceAtLeast(1200.0)
                val notchHz = 7800.0.coerceAtMost(nyqSafe)
                val cutDb = -10.5 * rearness.toDouble()
                objPinnaL.setPeakingDb(sr, notchHz, q = 2.8, gainDb = cutDb)
                objPinnaR.setPeakingDb(sr, notchHz, q = 2.8, gainDb = cutDb)
            }

            objItdL[itdWrite] = objStem
            objItdR[itdWrite] = objStem

            val pan = (sinAz * (0.55f + 0.40f * immersion)).coerceIn(-0.95f, 0.95f)
            val dObjL = readItdLinear(objItdL, itdWrite, if (pan > 0f) pan * maxItdSamples else 0f)
            val dObjR = readItdLinear(objItdR, itdWrite, if (pan < 0f) -pan * maxItdSamples else 0f)
            itdWrite = (itdWrite + 1) and (ITD_SIZE - 1)

            objShadowL = (1f - shadowAlpha) * dObjL + shadowAlpha * objShadowL
            objShadowR = (1f - shadowAlpha) * dObjR + shadowAlpha * objShadowR
            val shL = (maxOf(0f, pan) * 0.46f + rearness * 0.28f).coerceIn(0f, 0.76f)
            val shR = (maxOf(0f, -pan) * 0.46f + rearness * 0.28f).coerceIn(0f, 0.76f)

            val shadowedObjL = dObjL + (objShadowL - dObjL) * shL
            val shadowedObjR = dObjR + (objShadowR - dObjR) * shR
            val pinnaObjL = objPinnaL.process(shadowedObjL)
            val pinnaObjR = objPinnaR.process(shadowedObjR)

            val gObjL = cos((pan + 1f) * 0.25f * PI.toFloat()) * 1.32f
            val gObjR = sin((pan + 1f) * 0.25f * PI.toFloat()) * 1.32f
            val objScale = (0.45f + 0.65f * separation)
            val renderedObjL = pinnaObjL * gObjL * objScale
            val renderedObjR = pinnaObjR * gObjR * objScale

            val bedInL = coreSide * (0.55f + 0.35f * immersion) + offCenterVocal * 0.45f + airL * 0.75f
            val bedInR = -coreSide * (0.55f + 0.35f * immersion) + offCenterVocal * 0.45f + airR * 0.75f

            val s1L = apCoeff1L * (bedInL - ap1yL) + ap1xL; ap1xL = bedInL; ap1yL = s1L
            val decL = apCoeff2L * (s1L - ap2yL) + ap2xL; ap2xL = s1L; ap2yL = decL

            val s1R = apCoeff1R * (bedInR - ap1yR) + ap1xR; ap1xR = bedInR; ap1yR = s1R
            val decR = apCoeff2R * (s1R - ap2yR) + ap2xR; ap2xR = s1R; ap2yR = decR

            val hallFbGain = if (mode == DolbyAtmosMode.CONCERT_HALL) 0.24f * immersion else 0.10f * immersion
            bedRingL[roomWrite] = decL + hallFbR * hallFbGain
            bedRingR[roomWrite] = decR + hallFbL * hallFbGain

            val sideBedL = bedRingL[(roomWrite - tapSideSurroundL) and (ROOM_RING_SIZE - 1)]
            val sideBedR = bedRingR[(roomWrite - tapSideSurroundR) and (ROOM_RING_SIZE - 1)]
            val rearRawL = bedRingL[(roomWrite - tapRearSurroundL) and (ROOM_RING_SIZE - 1)]
            val rearRawR = bedRingR[(roomWrite - tapRearSurroundR) and (ROOM_RING_SIZE - 1)]
            val topRawL = bedRingL[(roomWrite - tapHeightL) and (ROOM_RING_SIZE - 1)]
            val topRawR = bedRingR[(roomWrite - tapHeightR) and (ROOM_RING_SIZE - 1)]
            hallFbL = bedRingL[(roomWrite - tapHallLateL) and (ROOM_RING_SIZE - 1)]
            hallFbR = bedRingR[(roomWrite - tapHallLateR) and (ROOM_RING_SIZE - 1)]
            roomWrite = (roomWrite + 1) and (ROOM_RING_SIZE - 1)

            val rearBedL = rearBedNotchL.process(rearRawL)
            val rearBedR = rearBedNotchR.process(rearRawR)
            val heightBedL = heightCueL.process(topRawL)
            val heightBedR = heightCueR.process(topRawR)

            val hallExtra = if (mode == DolbyAtmosMode.CONCERT_HALL) 0.22f * immersion else 0.06f * immersion
            val bedMixL = (sideBedL * 0.34f + rearBedL * 0.30f + heightBedL * 0.26f + hallFbL * hallExtra) * immersion
            val bedMixR = (sideBedR * 0.34f + rearBedR * 0.30f + heightBedR * 0.26f + hallFbR * hallExtra) * immersion

            val directStereoKeep = 1f - 0.58f * separation
            val frontWideL = coreL * directStereoKeep + airL * 0.72f
            val frontWideR = coreR * directStereoKeep + airR * 0.72f

            val lfeMono = (subL + subR) * 0.5f
            val subOutL = lfeMono * 0.85f + subL * 0.20f
            val subOutR = lfeMono * 0.85f + subR * 0.20f

            outL = (subOutL + anchoredLead * 0.82f + frontWideL * 0.44f + renderedObjL + bedMixL) * 0.94f
            outR = (subOutR + anchoredLead * 0.82f + frontWideR * 0.44f + renderedObjR + bedMixR) * 0.94f

            if (phaseInc > 0.0) {
                orbitPhase += phaseInc
                if (orbitPhase >= 2.0 * PI) orbitPhase -= 2.0 * PI
            }
        }

        fun clear() {
            subLp1L.clear(); subLp2L.clear(); subLp1R.clear(); subLp2R.clear()
            subHp1L.clear(); subHp2L.clear(); subHp1R.clear(); subHp2R.clear()
            airLp1L.clear(); airLp2L.clear(); airLp1R.clear(); airLp2R.clear()
            airHp1L.clear(); airHp2L.clear(); airHp1R.clear(); airHp2R.clear()
            objHp.clear()
            leadConcha.clear(); objPinnaL.clear(); objPinnaR.clear()
            rearBedNotchL.clear(); rearBedNotchR.clear()
            heightCueL.clear(); heightCueR.clear()
            ap1xL = 0f; ap1yL = 0f; ap2xL = 0f; ap2yL = 0f
            ap1xR = 0f; ap1yR = 0f; ap2xR = 0f; ap2yR = 0f
            apObj1x = 0f; apObj1y = 0f; apObj2x = 0f; apObj2y = 0f
            eLL = 1e-6f; eRR = 1e-6f; eLR = 0f; smoothLeadMask = 0.7f
            objItdL.fill(0f); objItdR.fill(0f); itdWrite = 0
            objShadowL = 0f; objShadowR = 0f
            bedRingL.fill(0f); bedRingR.fill(0f); frontRing.fill(0f)
            roomWrite = 0; frontWrite = 0; hallFbL = 0f; hallFbR = 0f
            cachedRearness = -1f
        }

        companion object {
            private const val ITD_SIZE = 256
            private const val FRONT_RING_SIZE = 2048
            private const val ROOM_RING_SIZE = 8192

            private fun allPassCoeff(sr: Double, freqHz: Double): Float {
                val t = tan(PI * (freqHz / sr).coerceIn(0.001, 0.44))
                return ((t - 1.0) / (t + 1.0)).toFloat()
            }

            private fun readItdLinear(ring: FloatArray, writeIdx: Int, delaySamples: Float): Float {
                val mask = ITD_SIZE - 1
                val whole = delaySamples.toInt()
                val frac = delaySamples - whole
                val p0 = (writeIdx - whole + ITD_SIZE) and mask
                val p1 = (p0 - 1 + ITD_SIZE) and mask
                return ring[p0] + (ring[p1] - ring[p0]) * frac
            }
        }
    }

    /** Direct Form II Transposed 64-bit internal biquad for LR4 crossovers & HRTF pinna/concha filters. */
    private class AtmBiquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0

        fun setButterworthLowPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.0002, 0.46))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = k * k * norm
            b1 = 2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        fun setButterworthHighPass(sampleRate: Double, freqHz: Double) {
            val k = tan(PI * (freqHz / sampleRate).coerceIn(0.0002, 0.46))
            val norm = 1.0 / (1.0 + SQRT2 * k + k * k)
            b0 = 1.0 * norm
            b1 = -2.0 * b0
            b2 = b0
            a1 = 2.0 * (k * k - 1.0) * norm
            a2 = (1.0 - SQRT2 * k + k * k) * norm
        }

        fun setPeakingDb(sampleRate: Double, freqHz: Double, q: Double, gainDb: Double) {
            if (abs(gainDb) < 0.05) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freqHz / sampleRate).coerceIn(0.0005, 0.46)
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))
            val invA0 = 1.0 / (1.0 + alpha / a)
            b0 = (1.0 + alpha * a) * invA0
            b1 = (-2.0 * cosW0) * invA0
            b2 = (1.0 - alpha * a) * invA0
            a1 = b1
            a2 = (1.0 - alpha / a) * invA0
        }

        fun process(input: Float): Float {
            val x = input.toDouble()
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y.toFloat()
        }

        fun clear() {
            z1 = 0.0
            z2 = 0.0
        }

        companion object {
            private const val SQRT2 = 1.4142135623730951
        }
    }

    /** bs2b, with its state carried over when the settings move so the sound doesn't jump */
    private class Crossfeed(sampleRate: Int, private val cutoff: Float, private val feed: Float, previous: Crossfeed?) {
        private val a0Lo: Float
        private val b1Lo: Float
        private val a0Hi: Float
        private val a1Hi: Float
        private val b1Hi: Float
        private val gain: Float
        private var loL: Float = previous?.loL ?: 0f
        private var loR: Float = previous?.loR ?: 0f
        private var hiL: Float = previous?.hiL ?: 0f
        private var hiR: Float = previous?.hiR ?: 0f
        private var asisL: Float = previous?.asisL ?: 0f
        private var asisR: Float = previous?.asisR ?: 0f
        var left = 0f
            private set
        var right = 0f
            private set

        init {
            val sr = sampleRate.coerceAtLeast(8000)
            val fc = cutoff.coerceIn(300f, 2000f).toDouble()
            val fd = feed.coerceIn(1f, 15f).toDouble()
            val gbLo = fd * -5.0 / 6.0 - 3.0
            val gbHi = fd / 6.0 - 3.0
            val gLo = 10.0.pow(gbLo / 20.0)
            val gHi = 1.0 - 10.0.pow(gbHi / 20.0)
            val fcHi = fc * 2.0.pow((gbLo - 20.0 * log10(gHi)) / 12.0)
            val xLo = exp(-2.0 * PI * fc / sr)
            b1Lo = xLo.toFloat()
            a0Lo = (gLo * (1.0 - xLo)).toFloat()
            val xHi = exp(-2.0 * PI * fcHi / sr)
            b1Hi = xHi.toFloat()
            a0Hi = (1.0 - gHi * (1.0 - xHi)).toFloat()
            a1Hi = (-xHi).toFloat()
            gain = (1.0 / (1.0 - gHi + gLo)).toFloat()
        }

        fun matches(cutoff: Float, feed: Float) = this.cutoff == cutoff && this.feed == feed

        fun process(l: Float, r: Float) {
            loL = a0Lo * l + b1Lo * loL
            loR = a0Lo * r + b1Lo * loR
            hiL = a0Hi * l + a1Hi * asisL + b1Hi * hiL
            hiR = a0Hi * r + a1Hi * asisR + b1Hi * hiR
            asisL = l
            asisR = r
            left = (hiL + loR) * gain
            right = (hiR + loL) * gain
        }

        fun clear() {
            loL = 0f; loR = 0f; hiL = 0f; hiR = 0f; asisL = 0f; asisR = 0f
        }
    }

    /**
     * Brown & Duda spherical head + Pinna front/rear cues for discrete 3..8ch surround & virtual speakers:
     * Woodworth time delay + first-order head-shadow shelf + 4.25 kHz front concha boost on 0° center
     * + 7.8 kHz rear pinna notch on surround back channels (|az| > 100°).
     */
    private class HeadRenderer(sampleRate: Int, private val azimuths: FloatArray) {
        private val n = azimuths.size
        private val line = Array(n) { FloatArray(DelaySize) }
        private var write = 0
        private val delay = FloatArray(n * 2)
        private val b0 = FloatArray(n * 2)
        private val b1 = FloatArray(n * 2)
        private val a1 = FloatArray(n * 2)
        private val x1 = FloatArray(n * 2)
        private val y1 = FloatArray(n * 2)
        private val weight = FloatArray(n)
        private val sourceColor = Array(n) { AtmBiquad() }
        private val hasSourceColor = BooleanArray(n)
        var left = 0f
            private set
        var right = 0f
            private set

        init {
            val sr = sampleRate.coerceAtLeast(8000).toDouble()
            val nyqSafe = (sr * 0.46).coerceAtLeast(1200.0)
            val w0 = SpeedOfSound / HeadRadius
            val k = 2.0 * sr
            val raw = DoubleArray(n * 2)
            for (s in 0 until n) {
                val az = azimuths[s]
                weight[s] = when {
                    az.isNaN() -> 0.55f
                    abs(az) < 1f -> 0.76f
                    else -> 1f
                }
                if (!az.isNaN()) {
                    if (abs(az) < 5f) {
                        sourceColor[s].setPeakingDb(sr, 4250.0.coerceAtMost(nyqSafe), q = 1.35, gainDb = 2.8)
                        hasSourceColor[s] = true
                    } else if (abs(az) > 100f) {
                        sourceColor[s].setPeakingDb(sr, 7800.0.coerceAtMost(nyqSafe), q = 2.7, gainDb = -9.0)
                        hasSourceColor[s] = true
                    }
                }
                for (ear in 0..1) {
                    val i = s * 2 + ear
                    if (az.isNaN()) {
                        b0[i] = 1f; b1[i] = 0f; a1[i] = 0f
                        continue
                    }
                    val earAz = if (ear == 0) -90.0 else 90.0
                    val theta = Math.toRadians(abs(wrap(az - earAz)))
                    val alpha = (1 + AlphaMin / 2) + (1 - AlphaMin / 2) * cos(theta / ThetaMin * PI)
                    val norm = 2 * w0 + k
                    b0[i] = ((2 * w0 + alpha * k) / norm).toFloat()
                    b1[i] = ((2 * w0 - alpha * k) / norm).toFloat()
                    a1[i] = ((2 * w0 - k) / norm).toFloat()
                    raw[i] = if (theta < PI / 2) -HeadRadius / SpeedOfSound * cos(theta)
                    else HeadRadius / SpeedOfSound * (theta - PI / 2)
                }
            }
            val earliest = raw.minOrNull() ?: 0.0
            for (i in 0 until n * 2) {
                delay[i] = if (azimuths[i / 2].isNaN()) 0f else ((raw[i] - earliest) * sr).toFloat()
                    .coerceIn(0f, (DelaySize - 2).toFloat())
            }
        }

        fun render(frame: FloatArray) {
            var l = 0f
            var r = 0f
            for (s in 0 until n) {
                val shaped = if (hasSourceColor[s]) sourceColor[s].process(frame[s]) else frame[s]
                line[s][write] = shaped
                for (ear in 0..1) {
                    val i = s * 2 + ear
                    val d = delay[i]
                    val whole = d.toInt()
                    val frac = d - whole
                    var p0 = write - whole
                    if (p0 < 0) p0 += DelaySize
                    val p1 = if (p0 == 0) DelaySize - 1 else p0 - 1
                    val x = line[s][p0] + (line[s][p1] - line[s][p0]) * frac
                    val y = b0[i] * x + b1[i] * x1[i] - a1[i] * y1[i]
                    x1[i] = x
                    y1[i] = y
                    if (ear == 0) l += y * weight[s] else r += y * weight[s]
                }
            }
            write = if (write + 1 == DelaySize) 0 else write + 1
            left = l
            right = r
        }

        fun clear() {
            line.forEach { it.fill(0f) }
            sourceColor.forEach { it.clear() }
            x1.fill(0f)
            y1.fill(0f)
        }

        private fun wrap(deg: Double): Double {
            var d = deg % 360.0
            if (d > 180) d -= 360
            if (d < -180) d += 360
            return d
        }

        companion object {
            private const val DelaySize = 256 // supports full Woodworth ITD up to 192 kHz
            private const val HeadRadius = 0.0875
            private const val SpeedOfSound = 343.0
            private const val AlphaMin = 0.1
            private const val ThetaMin = 150.0 * PI / 180.0
        }
    }

    companion object {
        private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private const val ToggleSeconds = 0.15f
        private const val SpeakerGain = 0.62f
        private const val SurroundGain = 0.68f
        private const val Knee = 0.9f

        private fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback

        /** channel order: fl fr fc lfe bl br sl sr (fewer channels drop from the end) */
        private fun surroundAzimuths(channels: Int): FloatArray = when (channels) {
            2 -> floatArrayOf(-30f, 30f)
            3 -> floatArrayOf(-30f, 30f, 0f)
            4 -> floatArrayOf(-30f, 30f, -120f, 120f)
            5 -> floatArrayOf(-30f, 30f, 0f, -120f, 120f)
            6 -> floatArrayOf(-30f, 30f, 0f, Float.NaN, -120f, 120f)
            7 -> floatArrayOf(-30f, 30f, 0f, Float.NaN, 180f, -95f, 95f)
            else -> floatArrayOf(-30f, 30f, 0f, Float.NaN, -145f, 145f, -95f, 95f)
        }

        private fun toPcm(sample: Float): Short {
            if (!sample.isFinite()) return 0
            val a = abs(sample)
            val shaped = if (a <= Knee) sample else {
                (Knee + (1f - Knee) * tanh((a - Knee) / (1f - Knee))) * if (sample < 0) -1f else 1f
            }
            if (!shaped.isFinite()) return 0
            return (shaped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

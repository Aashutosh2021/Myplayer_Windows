// DesktopMixerEngine.kt

package com.example.myplayer.myplayerfx.mixer

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Pure-Kotlin JVM implementation of Mochi 8.5.2's Modular Multi-Bus Mixer engine.
 * Replaces libmyplayerfx (C++ JNI) on Windows Desktop with all 13 built-in FX plugins,
 * multi-bus topological routing, latency compensation, BusFocus processing, ITU BS.1770-4 /
 * EBU R128 loudness metering, impulse tail rendering, and basic EEL2 Liveprog evaluation.
 */
internal object DesktopMixerEngine {

    private const val Chunk = 512
    private const val MaxLanes = 8
    private const val MaxChannels = 16
    private const val FadeMs = 30.0f
    private const val PiF = 3.141592653589793f
    private const val TwoPiF = 6.283185307179586f

    private val nextHandle = AtomicLong(1L)
    private val engines = ConcurrentHashMap<Long, EngineInstance>()

    // -------------------------------------------------------------------------
    // MixerNative API entry points
    // -------------------------------------------------------------------------

    fun create(rate: Int, channels: Int): Long {
        if (rate <= 0 || channels < 1 || channels > 12) return 0L
        val handle = nextHandle.getAndIncrement()
        val instance = EngineInstance(rate, channels)
        engines[handle] = instance
        return handle
    }

    fun destroy(handle: Long) {
        engines.remove(handle)?.close()
    }

    fun process(handle: Long, input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int): Boolean {
        val engine = engines[handle] ?: return false
        if (frames <= 0) return false
        return engine.process(input, inputOffset, output, frames)
    }

    fun reset(handle: Long) {
        engines[handle]?.reset()
    }

    fun bitstream(handle: Long, data: ByteBuffer, offset: Int, size: Int, timeUs: Long) {
        if (size <= 0) return
        engines[handle]?.bitstream(data, offset, size, timeUs)
    }

    fun begin() = MixerModel.begin()
    fun bus(id: Int, songIn: Boolean, focus: Int, sends: Int, master: Boolean) =
        MixerModel.addBus(id, songIn, focus, sends, master)
    fun slot(bus: Int, uid: Long, type: String, source: String, vars: Array<String>, revision: Int, values: FloatArray) =
        MixerModel.addSlot(bus, uid, type, source, vars, revision, values)
    fun commit(enabled: Boolean) = MixerModel.commit(enabled)

    fun busControl(id: Int, gainDb: Float, pan: Float, mute: Boolean, solo: Boolean) {
        if (id < 0 || id > MixerNative.Master) return
        val c = MixerModel.buses[id]
        c.gainDb = gainDb
        c.pan = pan
        c.mute = mute
        c.solo = solo
    }

    fun sendLevel(from: Int, to: Int, level: Float) {
        if (from < 0 || from >= MixerNative.MaxBuses || to < 0 || to > MixerNative.Master) return
        MixerModel.sends[from][to] = level.coerceIn(0f, 1f)
    }

    fun params(uid: Long, values: FloatArray) {
        MixerModel.control(uid)?.set(values)
    }

    fun bypass(uid: Long, bypassed: Boolean) {
        MixerModel.control(uid)?.bypass = bypassed
    }

    fun metering(on: Boolean) {
        MixerModel.metering.set(on)
    }

    fun peaks(out: FloatArray) = MixerModel.readPeaks(out)
    fun loudness(out: FloatArray) = MixerModel.readLoudness(out)
    fun resetLoudness() = MixerModel.resetLoudness()

    fun slotReadings(uid: Long, out: FloatArray): Boolean {
        val control = MixerModel.control(uid) ?: return false
        if (out.isEmpty()) return false
        out[0] = control.takePeak()
        for (i in 0 until MixerNative.MaxMeters) {
            if (1 + i >= out.size) break
            out[1 + i] = control.getMeter(i)
        }
        return true
    }

    fun slotProblem(uid: Long): String? {
        val control = MixerModel.control(uid) ?: return null
        val problem = control.takeProblem()
        return problem.ifEmpty { null }
    }

    fun console(uid: Long): String {
        val control = MixerModel.control(uid) ?: return ""
        return control.report?.takeConsole().orEmpty()
    }

    fun resume(uid: Long) {
        val report = MixerModel.control(uid)?.report ?: return
        synchronized(report.lock) {
            report.problem = ""
            report.paused.set(false)
        }
    }

    fun builtins(): String = BuiltinRegistry.jsonString

    fun loadLibrary(path: String): String? = null

    fun checkScript(source: String): String = LiveprogCompiler.checkScript(source)

    fun renderTail(
        type: String,
        source: String,
        vars: Array<String>,
        values: FloatArray,
        rate: Int,
        seconds: Float,
        points: Int,
    ): FloatArray {
        val safeRate = rate.coerceIn(8000, 384000)
        val total = max(Chunk, (seconds * safeRate).toInt())
        val safePoints = max(8, points)
        val out = FloatArray(safePoints * 4 + 4) { -120f }

        val info = BuiltinRegistry.infoOf(if (type == MixerKinds.Native) source else type)
        val knobs = if (info != null) {
            FloatArray(info.params.size) { i ->
                val p = info.params[i]
                val raw = if (i < values.size) p.clamp(values[i]) else p.def
                when (p.id) {
                    "mix" -> p.max
                    "dry" -> p.min
                    else -> raw
                }
            }
        } else {
            values.copyOf()
        }

        val control = SlotControl(0L, knobs.size).apply { set(knobs) }
        if (type == MixerKinds.Liveprog) control.report = ScriptReport()
        val spec = SlotSpec(
            uid = 0L,
            type = type,
            source = source,
            vars = vars.toList(),
            revision = 0,
            control = control,
        )
        val plugin = makePlugin(spec, safeRate.toDouble(), Chunk, 2, null) ?: return out
        plugin.update(knobs)
        plugin.reset()
        plugin.update(knobs)

        val left = FloatArray(total)
        val right = FloatArray(total)
        left[0] = 1f
        right[0] = 1f

        val chunkL = FloatArray(Chunk)
        val chunkR = FloatArray(Chunk)
        var offset = 0
        while (offset < total) {
            val n = min(Chunk, total - offset)
            System.arraycopy(left, offset, chunkL, 0, n)
            System.arraycopy(right, offset, chunkR, 0, n)
            plugin.process(chunkL, chunkR, n)
            System.arraycopy(chunkL, 0, left, offset, n)
            System.arraycopy(chunkR, 0, right, offset, n)
            offset += n
        }

        val bands = Array(4) { FloatArray(total) }
        val low = Biquad().apply { set(FilterShape.LowPass, safeRate.toDouble(), 250f, 0.7071f) }
        val midHigh = Biquad().apply { set(FilterShape.HighPass, safeRate.toDouble(), 250f, 0.7071f) }
        val midLow = Biquad().apply { set(FilterShape.LowPass, safeRate.toDouble(), 4000f, 0.7071f) }
        val high = Biquad().apply { set(FilterShape.HighPass, safeRate.toDouble(), 4000f, 0.7071f) }

        for (i in 0 until total) {
            var x = (left[i] + right[i]) * 0.5f
            if (!x.isFinite()) x = 0f
            bands[0][i] = x
            bands[1][i] = low.process(x)
            bands[2][i] = midLow.process(midHigh.process(x))
            bands[3][i] = high.process(x)
        }

        val window = max(1, total / safePoints)
        var loudest = 1e-30
        val energy = DoubleArray(safePoints * 4)
        for (b in 0 until 4) {
            for (p in 0 until safePoints) {
                var e = 0.0
                val from = p * window
                val to = min(total, from + window)
                for (i in from until to) {
                    val v = bands[b][i].toDouble()
                    e += v * v
                }
                e /= max(1, to - from)
                energy[p * 4 + b] = e
                if (b == 0) loudest = max(loudest, e)
            }
        }
        for (i in energy.indices) {
            out[i] = max(-120f, (10.0 * log10(energy[i] / loudest + 1e-30)).toFloat())
        }
        for (b in 0 until 4) {
            out[safePoints * 4 + b] = decayTime(bands[b], safeRate.toDouble())
        }
        return out
    }

    private fun decayTime(ir: FloatArray, rate: Double): Float {
        val energy = DoubleArray(ir.size)
        var sum = 0.0
        for (i in ir.size - 1 downTo 0) {
            val v = ir[i].toDouble()
            sum += v * v
            energy[i] = sum
        }
        if (sum <= 1e-20) return -1f
        var t5 = -1.0
        var t15 = -1.0
        var t25 = -1.0
        for (i in energy.indices) {
            val db = 10.0 * log10(energy[i] / sum + 1e-30)
            if (t5 < 0 && db <= -5.0) t5 = i / rate
            if (t15 < 0 && db <= -15.0) t15 = i / rate
            if (t25 < 0 && db <= -25.0) {
                t25 = i / rate
                break
            }
        }
        if (t5 >= 0 && t25 > t5) return ((t25 - t5) * 3.0).toFloat()
        if (t5 >= 0 && t15 > t5) return ((t15 - t5) * 6.0).toFloat()
        return -1f
    }

    // -------------------------------------------------------------------------
    // Shared DSP Helpers
    // -------------------------------------------------------------------------

    private inline fun dbToGain(db: Float): Float = 10.0.pow(db * 0.05).toFloat()
    private inline fun gainToDb(gain: Float): Float = if (gain > 1e-9f) (20.0 * log10(gain.toDouble())).toFloat() else -180f
    private inline fun clampf(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v
    private inline fun undenormal(v: Float): Float = if (abs(v) < 1e-20f) 0f else v
    private inline fun envCoeff(rate: Double, ms: Float): Float =
        (1.0 - exp(-1.0 / (rate * max(ms, 0.01f).toDouble() * 0.001))).toFloat()

    private class Smoothed {
        var value = 0f
        var target = 0f
        var coeff = 0f
        var primed = false

        fun prepare(rate: Double, ms: Float) {
            coeff = (1.0 - exp(-1.0 / (rate * ms * 0.001))).toFloat()
        }

        fun snap(v: Float) {
            value = v
            target = v
            primed = true
        }

        fun set(v: Float) {
            if (!primed) snap(v)
            target = v
        }

        fun next(): Float {
            value += (target - value) * coeff
            return value
        }
    }

    private class OnePole {
        var a = 0f
        var z = 0f

        fun setCutoff(rate: Double, hz: Float) {
            a = (1.0 - exp(-TwoPiF.toDouble() * hz / rate)).toFloat()
        }

        fun lowpass(x: Float): Float {
            z += a * (x - z)
            z = undenormal(z)
            return z
        }

        fun highpass(x: Float): Float = x - lowpass(x)

        fun reset() {
            z = 0f
        }
    }

    private enum class FilterShape { LowPass, HighPass, BandPass, Notch, Peak, LowShelf, HighShelf, AllPass }

    private class Biquad {
        var b0 = 1f
        var b1 = 0f
        var b2 = 0f
        var a1 = 0f
        var a2 = 0f
        var z1 = 0f
        var z2 = 0f

        fun set(shape: FilterShape, rate: Double, hz: Float, q: Float, gainDb: Float = 0f) {
            val freq = clampf(hz, 10f, rate.toFloat() * 0.49f)
            val w = TwoPiF.toDouble() * freq / rate
            val cw = cos(w)
            val sw = sin(w)
            val alpha = sw / (2.0 * max(q, 0.025f))
            val amp = 10.0.pow(gainDb / 40.0)
            val nb0: Double
            val nb1: Double
            val nb2: Double
            val na0: Double
            val na1: Double
            val na2: Double
            when (shape) {
                FilterShape.LowPass -> {
                    nb0 = (1 - cw) * 0.5; nb1 = 1 - cw; nb2 = nb0
                    na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha
                }
                FilterShape.HighPass -> {
                    nb0 = (1 + cw) * 0.5; nb1 = -(1 + cw); nb2 = nb0
                    na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha
                }
                FilterShape.BandPass -> {
                    nb0 = alpha; nb1 = 0.0; nb2 = -alpha
                    na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha
                }
                FilterShape.Notch -> {
                    nb0 = 1.0; nb1 = -2 * cw; nb2 = 1.0
                    na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha
                }
                FilterShape.Peak -> {
                    nb0 = 1 + alpha * amp; nb1 = -2 * cw; nb2 = 1 - alpha * amp
                    na0 = 1 + alpha / amp; na1 = -2 * cw; na2 = 1 - alpha / amp
                }
                FilterShape.LowShelf -> {
                    val s = 2 * sqrt(amp) * alpha
                    nb0 = amp * ((amp + 1) - (amp - 1) * cw + s)
                    nb1 = 2 * amp * ((amp - 1) - (amp + 1) * cw)
                    nb2 = amp * ((amp + 1) - (amp - 1) * cw - s)
                    na0 = (amp + 1) + (amp - 1) * cw + s
                    na1 = -2 * ((amp - 1) + (amp + 1) * cw)
                    na2 = (amp + 1) + (amp - 1) * cw - s
                }
                FilterShape.HighShelf -> {
                    val s = 2 * sqrt(amp) * alpha
                    nb0 = amp * ((amp + 1) + (amp - 1) * cw + s)
                    nb1 = -2 * amp * ((amp - 1) + (amp + 1) * cw)
                    nb2 = amp * ((amp + 1) + (amp - 1) * cw - s)
                    na0 = (amp + 1) - (amp - 1) * cw + s
                    na1 = 2 * ((amp - 1) - (amp + 1) * cw)
                    na2 = (amp + 1) - (amp - 1) * cw - s
                }
                FilterShape.AllPass -> {
                    nb0 = 1 - alpha; nb1 = -2 * cw; nb2 = 1 + alpha
                    na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha
                }
            }
            b0 = (nb0 / na0).toFloat()
            b1 = (nb1 / na0).toFloat()
            b2 = (nb2 / na0).toFloat()
            a1 = (na1 / na0).toFloat()
            a2 = (na2 / na0).toFloat()
        }

        fun copyCoeffsFrom(other: Biquad) {
            b0 = other.b0; b1 = other.b1; b2 = other.b2; a1 = other.a1; a2 = other.a2
        }

        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = undenormal(b1 * x - a1 * y + z2)
            z2 = undenormal(b2 * x - a2 * y)
            return y
        }

        fun reset() {
            z1 = 0f
            z2 = 0f
        }
    }

    private class DelayLine {
        private var buffer = FloatArray(4)
        private var mask = 3
        private var pos = 0

        fun prepare(maxSamples: Int) {
            var size = 4
            val target = max(1, maxSamples) + 4
            while (size < target) size = size shl 1
            buffer = FloatArray(size)
            mask = size - 1
            pos = 0
        }

        fun reset() {
            buffer.fill(0f)
            pos = 0
        }

        fun write(x: Float) {
            buffer[pos] = x
            pos = (pos + 1) and mask
        }

        fun read(delay: Int): Float = buffer[(pos - delay) and mask]

        fun readCubic(delay: Float): Float {
            val whole = delay.toInt()
            val frac = delay - whole
            val xm1 = read(if (whole - 1 < 1) 1 else whole - 1)
            val x0 = read(if (whole < 1) 1 else whole)
            val x1 = read(whole + 1)
            val x2 = read(whole + 2)
            val c1 = 0.5f * (x1 - xm1)
            val c2 = xm1 - 2.5f * x0 + 2.0f * x1 - 0.5f * x2
            val c3 = 0.5f * (x2 - xm1) + 1.5f * (x0 - x1)
            return ((c3 * frac + c2) * frac + c1) * frac + x0
        }

        fun capacity(): Int = mask - 3
    }

    private class Lfo {
        var phase = 0f
        var step = 0f

        fun set(rate: Double, hz: Float) {
            step = (hz / rate).toFloat()
        }

        fun next(): Float {
            val v = sin(TwoPiF * phase)
            phase += step
            if (phase >= 1f) phase -= 1f
            return v
        }
    }

    // -------------------------------------------------------------------------
    // Built-in Plugin Metadata & Registry
    // -------------------------------------------------------------------------

    private data class ParamSpec(
        val id: String,
        val name: String,
        val unit: String,
        val min: Float,
        val max: Float,
        val def: Float,
        val scale: Int,
        val choices: String = "",
    ) {
        fun clamp(v: Float): Float {
            if (!v.isFinite()) return def
            var out = v.coerceIn(min, max)
            if (scale == 2 || scale == 3 || scale == 4) {
                out = (out + 0.5f).toInt().toFloat()
            }
            return out
        }
    }

    private data class MeterSpec(val id: String, val name: String, val unit: String, val min: Float, val max: Float)
    private data class PresetSpec(val name: String, val values: FloatArray)
    private data class PluginDesc(
        val id: String,
        val name: String,
        val category: String,
        val description: String,
        val params: List<ParamSpec>,
        val meters: List<MeterSpec> = emptyList(),
        val presets: List<PresetSpec> = emptyList(),
        val showsTail: Boolean = false,
        val stereoOnly: Boolean = false,
        val factory: () -> FxPlugin,
    )

    private fun p(id: String, name: String, unit: String, min: Float, max: Float, def: Float) =
        ParamSpec(id, name, unit, min, max, def, 0)

    private fun logP(id: String, name: String, unit: String, min: Float, max: Float, def: Float) =
        ParamSpec(id, name, unit, min, max, def, 1)

    private fun toggleP(id: String, name: String, def: Boolean) =
        ParamSpec(id, name, "", 0f, 1f, if (def) 1f else 0f, 4)

    private fun choiceP(id: String, name: String, choices: String, def: Int): ParamSpec {
        val count = choices.count { it == '|' } + 1
        return ParamSpec(id, name, "", 0f, (count - 1).toFloat(), def.toFloat(), 3, choices)
    }

    private object BuiltinRegistry {
        val descs: List<PluginDesc> = listOf(
            // 1. mochy.space
            PluginDesc(
                id = "mochy.space",
                name = "Space",
                category = "Reverb",
                description = "A room whose bass, middle and treble each fade over their own time",
                params = listOf(
                    p("preDelay", "Pre-delay", "ms", 0f, 250f, 20f),
                    logP("decay", "Decay", "s", 0.2f, 20f, 2.2f),
                    p("bassMul", "Bass decay", "×", 0.3f, 2.5f, 1.2f),
                    p("trebleMul", "Treble decay", "×", 0.1f, 1.2f, 0.55f),
                    logP("bassHz", "Bass split", "Hz", 80f, 800f, 300f),
                    logP("trebleHz", "Treble split", "Hz", 1500f, 12000f, 4500f),
                    p("size", "Size", "%", 0f, 100f, 55f),
                    p("diffusion", "Diffusion", "%", 0f, 100f, 75f),
                    p("early", "Early", "%", 0f, 100f, 35f),
                    logP("modRate", "Drift rate", "Hz", 0.05f, 4f, 0.6f),
                    p("modDepth", "Drift", "%", 0f, 100f, 30f),
                    logP("lowCut", "Low cut", "Hz", 20f, 1000f, 120f),
                    logP("highCut", "High cut", "Hz", 1000f, 20000f, 11000f),
                    p("width", "Width", "%", 0f, 200f, 100f),
                    p("duck", "Duck", "%", 0f, 100f, 0f),
                    toggleP("freeze", "Freeze", false),
                    p("mix", "Mix", "%", 0f, 100f, 30f),
                ),
                presets = listOf(
                    PresetSpec("Room", floatArrayOf(8f, 0.7f, 1.1f, 0.6f, 250f, 5000f, 30f, 70f, 45f, 0.5f, 20f, 100f, 12000f, 100f, 0f, 0f, 25f)),
                    PresetSpec("Studio booth", floatArrayOf(2f, 0.35f, 1.0f, 0.5f, 300f, 6000f, 15f, 60f, 60f, 0.4f, 10f, 150f, 14000f, 80f, 0f, 0f, 20f)),
                    PresetSpec("Chamber", floatArrayOf(12f, 1.4f, 1.2f, 0.55f, 300f, 4500f, 45f, 80f, 40f, 0.6f, 25f, 120f, 11000f, 100f, 0f, 0f, 28f)),
                    PresetSpec("Concert hall", floatArrayOf(25f, 2.4f, 1.3f, 0.5f, 300f, 4000f, 70f, 80f, 30f, 0.5f, 30f, 100f, 10000f, 110f, 0f, 0f, 30f)),
                    PresetSpec("Cathedral", floatArrayOf(40f, 6.0f, 1.4f, 0.45f, 250f, 3500f, 100f, 90f, 20f, 0.3f, 35f, 80f, 9000f, 120f, 0f, 0f, 32f)),
                    PresetSpec("Plate", floatArrayOf(0f, 1.8f, 0.8f, 0.9f, 400f, 7000f, 40f, 95f, 0f, 0.9f, 25f, 200f, 16000f, 120f, 0f, 0f, 25f)),
                    PresetSpec("Vocal plate", floatArrayOf(15f, 1.6f, 0.7f, 0.8f, 500f, 6500f, 35f, 90f, 5f, 0.8f, 30f, 250f, 14000f, 110f, 40f, 0f, 22f)),
                    PresetSpec("Ambience", floatArrayOf(5f, 0.9f, 1.0f, 0.7f, 300f, 6000f, 50f, 60f, 70f, 0.4f, 15f, 120f, 12000f, 140f, 0f, 0f, 18f)),
                    PresetSpec("Dreamy", floatArrayOf(35f, 8.0f, 1.2f, 0.6f, 250f, 4000f, 90f, 95f, 10f, 0.25f, 70f, 150f, 8000f, 150f, 50f, 0f, 40f)),
                    PresetSpec("Infinite", floatArrayOf(0f, 20f, 1f, 1f, 300f, 5000f, 80f, 90f, 0f, 0.3f, 40f, 100f, 10000f, 130f, 0f, 1f, 35f)),
                ),
                showsTail = true,
                factory = { SpacePlugin() },
            ),
            // 2. mochy.progenitor
            PluginDesc(
                id = "mochy.progenitor",
                name = "Progenitor",
                category = "Reverb",
                description = "Progenitor 2, the dense hall from JamesDSP, with every knob open",
                params = listOf(
                    choiceP("oversample", "Oversample", "1x|2x", 0),
                    p("erToLate", "Early to tail", "%", 0f, 100f, 40f),
                    p("erWet", "Early level", "dB", -70f, 0f, -9f),
                    p("dry", "Dry", "dB", -70f, 6f, -7f),
                    p("erFactor", "Early size", "", 0.5f, 2.5f, 1.6f),
                    p("erWidth", "Early width", "", -1f, 1f, 0.7f),
                    p("width", "Width", "", 0f, 1f, 1f),
                    p("wet", "Wet", "dB", -70f, 6f, 0f),
                    p("wander", "Wander", "", 0.05f, 0.6f, 0.25f),
                    p("bassBoost", "Bass boost", "", 0f, 0.6f, 0.15f),
                    logP("spin", "Spin", "Hz", 0.1f, 5f, 0.7f),
                    logP("inputLpf", "Input cut", "Hz", 1000f, 20000f, 17000f),
                    logP("bassLpf", "Bass cut", "Hz", 50f, 1500f, 500f),
                    logP("dampLpf", "Damping", "Hz", 1000f, 20000f, 7000f),
                    logP("outputLpf", "Output cut", "Hz", 1000f, 20000f, 10000f),
                    logP("rt60", "Decay", "s", 0.1f, 30f, 3.2f),
                    p("delay", "Delay", "ms", -100f, 100f, 20f),
                ),
                presets = progenitorPresets.map { (name, s) ->
                    PresetSpec(
                        name,
                        floatArrayOf(
                            (s.oversample - 1).toFloat(), s.erToLate * 100f, s.erWetDb, s.dryDb, s.erFactor,
                            s.erWidth, s.width, s.wetDb, s.wander, s.bassBoost, s.spin, s.inputLpf, s.bassLpf,
                            s.dampLpf, s.outputLpf, s.rt60, s.delay * 1000f,
                        ),
                    )
                },
                showsTail = true,
                factory = { ProgenitorPlugin() },
            ),
            // 3. mochy.eq
            PluginDesc(
                id = "mochy.eq",
                name = "Parametric EQ",
                category = "EQ & filter",
                description = "Low and high cut, two shelves and three bells",
                params = listOf(
                    logP("lowCut", "Low cut", "Hz", 10f, 1000f, 10f),
                    logP("lowShelfHz", "Low shelf", "Hz", 30f, 500f, 100f),
                    p("lowShelfDb", "Low gain", "dB", -18f, 18f, 0f),
                    logP("p1Hz", "Bell 1", "Hz", 40f, 2000f, 250f),
                    p("p1Db", "Bell 1 gain", "dB", -18f, 18f, 0f),
                    logP("p1Q", "Bell 1 Q", "", 0.2f, 10f, 1f),
                    logP("p2Hz", "Bell 2", "Hz", 150f, 8000f, 1000f),
                    p("p2Db", "Bell 2 gain", "dB", -18f, 18f, 0f),
                    logP("p2Q", "Bell 2 Q", "", 0.2f, 10f, 1f),
                    logP("p3Hz", "Bell 3", "Hz", 600f, 18000f, 4000f),
                    p("p3Db", "Bell 3 gain", "dB", -18f, 18f, 0f),
                    logP("p3Q", "Bell 3 Q", "", 0.2f, 10f, 1f),
                    logP("highShelfHz", "High shelf", "Hz", 1500f, 18000f, 8000f),
                    p("highShelfDb", "High gain", "dB", -18f, 18f, 0f),
                    logP("highCut", "High cut", "Hz", 1000f, 22000f, 22000f),
                    p("output", "Output", "dB", -18f, 18f, 0f),
                ),
                factory = { EqPlugin() },
            ),
            // 4. mochy.filter
            PluginDesc(
                id = "mochy.filter",
                name = "Filter",
                category = "EQ & filter",
                description = "A resonant low, high, band or notch filter that sweeps smoothly",
                params = listOf(
                    choiceP("type", "Type", "Low pass|High pass|Band pass|Notch", 0),
                    logP("cutoff", "Cutoff", "Hz", 20f, 20000f, 2000f),
                    p("resonance", "Resonance", "%", 0f, 100f, 20f),
                    choiceP("slope", "Slope", "12 dB|24 dB", 0),
                    p("drive", "Drive", "dB", 0f, 24f, 0f),
                    p("mix", "Mix", "%", 0f, 100f, 100f),
                ),
                factory = { FilterPlugin() },
            ),
            // 5. mochy.compressor
            PluginDesc(
                id = "mochy.compressor",
                name = "Compressor",
                category = "Dynamics",
                description = "Evens out the level, with a soft knee and a parallel mix",
                params = listOf(
                    p("threshold", "Threshold", "dB", -60f, 0f, -18f),
                    logP("ratio", "Ratio", ":1", 1f, 20f, 3f),
                    p("knee", "Knee", "dB", 0f, 24f, 6f),
                    logP("attack", "Attack", "ms", 0.1f, 100f, 10f),
                    logP("release", "Release", "ms", 10f, 2000f, 120f),
                    p("makeup", "Makeup", "dB", 0f, 24f, 0f),
                    toggleP("autoMakeup", "Auto makeup", false),
                    choiceP("detector", "Detector", "Peak|RMS", 1),
                    p("link", "Stereo link", "%", 0f, 100f, 100f),
                    logP("sidechain", "Sidechain cut", "Hz", 20f, 300f, 20f),
                    p("mix", "Mix", "%", 0f, 100f, 100f),
                ),
                meters = listOf(MeterSpec("gr", "Reduction", "dB", -24f, 0f)),
                factory = { CompressorPlugin() },
            ),
            // 6. mochy.limiter
            PluginDesc(
                id = "mochy.limiter",
                name = "Limiter",
                category = "Dynamics",
                description = "A brickwall that looks ahead, so no sample goes past the ceiling",
                params = listOf(
                    p("input", "Input", "dB", 0f, 24f, 0f),
                    p("ceiling", "Ceiling", "dB", -12f, 0f, -1f),
                    logP("release", "Release", "ms", 1f, 1000f, 80f),
                ),
                meters = listOf(MeterSpec("gr", "Reduction", "dB", -24f, 0f)),
                factory = { LimiterPlugin() },
            ),
            // 7. mochy.gate
            PluginDesc(
                id = "mochy.gate",
                name = "Gate",
                category = "Dynamics",
                description = "Turns down whatever falls under the threshold",
                params = listOf(
                    p("threshold", "Threshold", "dB", -80f, 0f, -50f),
                    p("range", "Range", "dB", -80f, 0f, -40f),
                    logP("attack", "Attack", "ms", 0.1f, 50f, 1f),
                    p("hold", "Hold", "ms", 0f, 500f, 50f),
                    logP("release", "Release", "ms", 5f, 2000f, 150f),
                ),
                meters = listOf(MeterSpec("gr", "Reduction", "dB", -80f, 0f)),
                factory = { GatePlugin() },
            ),
            // 8. mochy.transient
            PluginDesc(
                id = "mochy.transient",
                name = "Transient shaper",
                category = "Dynamics",
                description = "Brings hits forward or tucks them in, and stretches or shortens their tail",
                params = listOf(
                    p("attack", "Attack", "%", -100f, 100f, 0f),
                    p("sustain", "Sustain", "%", -100f, 100f, 0f),
                    p("output", "Output", "dB", -18f, 18f, 0f),
                ),
                factory = { TransientPlugin() },
            ),
            // 9. mochy.saturation
            PluginDesc(
                id = "mochy.saturation",
                name = "Saturation",
                category = "Colour",
                description = "Tape, tube or hard clipping, kept clean of aliasing",
                params = listOf(
                    p("drive", "Drive", "dB", 0f, 36f, 6f),
                    choiceP("type", "Type", "Tape|Tube|Clip", 0),
                    p("tone", "Tone", "", -100f, 100f, 0f),
                    p("mix", "Mix", "%", 0f, 100f, 100f),
                    p("output", "Output", "dB", -18f, 18f, 0f),
                ),
                factory = { SaturationPlugin() },
            ),
            // 10. mochy.delay
            PluginDesc(
                id = "mochy.delay",
                name = "Delay",
                category = "Time",
                description = "Echoes that darken as they repeat, with ping-pong and ducking",
                params = listOf(
                    logP("time", "Time", "ms", 1f, 2000f, 350f),
                    p("feedback", "Feedback", "%", 0f, 95f, 35f),
                    toggleP("pingPong", "Ping-pong", false),
                    logP("lowCut", "Low cut", "Hz", 20f, 2000f, 150f),
                    logP("highCut", "High cut", "Hz", 1000f, 20000f, 6000f),
                    p("wow", "Wow", "%", 0f, 100f, 10f),
                    p("duck", "Duck", "%", 0f, 100f, 0f),
                    p("mix", "Mix", "%", 0f, 100f, 25f),
                ),
                showsTail = true,
                factory = { DelayPlugin() },
            ),
            // 11. mochy.chorus
            PluginDesc(
                id = "mochy.chorus",
                name = "Chorus",
                category = "Time",
                description = "Chorus, flanger or vibrato from one moving delay per side",
                params = listOf(
                    choiceP("mode", "Mode", "Chorus|Flanger|Vibrato", 0),
                    logP("rate", "Rate", "Hz", 0.05f, 10f, 0.8f),
                    p("depth", "Depth", "%", 0f, 100f, 40f),
                    logP("delay", "Delay", "ms", 0.5f, 30f, 12f),
                    p("feedback", "Feedback", "%", -95f, 95f, 0f),
                    p("phase", "Stereo", "°", 0f, 180f, 90f),
                    p("mix", "Mix", "%", 0f, 100f, 50f),
                ),
                factory = { ChorusPlugin() },
            ),
            // 12. mochy.stereo
            PluginDesc(
                id = "mochy.stereo",
                name = "Stereo",
                category = "Utility",
                description = "Width, mid and side levels, mono bass and a haas widener",
                params = listOf(
                    p("width", "Width", "%", 0f, 200f, 100f),
                    p("mid", "Mid", "dB", -18f, 12f, 0f),
                    p("side", "Side", "dB", -18f, 12f, 0f),
                    logP("bassMono", "Mono bass", "Hz", 20f, 400f, 20f),
                    p("haas", "Haas", "ms", 0f, 30f, 0f),
                    p("balance", "Balance", "", -100f, 100f, 0f),
                ),
                stereoOnly = true,
                factory = { StereoPlugin() },
            ),
            // 13. mochy.utility
            PluginDesc(
                id = "mochy.utility",
                name = "Utility",
                category = "Utility",
                description = "Gain, pan, width, polarity and channel swap",
                params = listOf(
                    p("gain", "Gain", "dB", -36f, 24f, 0f),
                    p("pan", "Pan", "", -100f, 100f, 0f),
                    p("width", "Width", "%", 0f, 200f, 100f),
                    toggleP("invertL", "Flip left", false),
                    toggleP("invertR", "Flip right", false),
                    toggleP("swap", "Swap sides", false),
                ),
                factory = { UtilityPlugin() },
            ),
        )

        private val byId = descs.associateBy { it.id }

        fun infoOf(id: String): PluginDesc? = byId[id]

        val jsonString: String by lazy {
            val arr = JSONArray()
            for (d in descs) {
                val o = JSONObject()
                o.put("key", d.id)
                o.put("id", d.id)
                o.put("name", d.name)
                o.put("category", d.category)
                o.put("description", d.description)
                o.put("showsTail", d.showsTail)
                o.put("stereoOnly", d.stereoOnly)
                val paramsArr = JSONArray()
                for (p in d.params) {
                    val po = JSONObject()
                    po.put("id", p.id)
                    po.put("name", p.name)
                    po.put("unit", p.unit)
                    po.put("min", p.min.toDouble())
                    po.put("max", p.max.toDouble())
                    po.put("def", p.def.toDouble())
                    po.put("scale", p.scale)
                    po.put("choices", p.choices)
                    paramsArr.put(po)
                }
                o.put("params", paramsArr)
                val metersArr = JSONArray()
                for (m in d.meters) {
                    val mo = JSONObject()
                    mo.put("id", m.id)
                    mo.put("name", m.name)
                    mo.put("unit", m.unit)
                    mo.put("min", m.min.toDouble())
                    mo.put("max", m.max.toDouble())
                    metersArr.put(mo)
                }
                o.put("meters", metersArr)
                val presetsArr = JSONArray()
                for (pr in d.presets) {
                    val pro = JSONObject()
                    pro.put("name", pr.name)
                    val vals = JSONArray()
                    for (v in pr.values) vals.put(v.toDouble())
                    pro.put("values", vals)
                    presetsArr.put(pro)
                }
                o.put("presets", presetsArr)
                arr.put(o)
            }
            arr.toString()
        }
    }

    // -------------------------------------------------------------------------
    // Plugin Interface & 13 Built-In DSP Implementations
    // -------------------------------------------------------------------------

    private interface FxPlugin {
        fun prepare(rate: Double, maxBlock: Int)
        fun reset()
        fun update(values: FloatArray)
        fun process(left: FloatArray, right: FloatArray, frames: Int)
        fun latency(): Int = 0
        fun readMeters(out: FloatArray) {}
        fun wantsAllChannels(): Boolean = false
        fun processAll(channels: Array<FloatArray>, count: Int, frames: Int) {}
        fun wantsBitstream(): Boolean = false
        fun bitstream(data: ByteBuffer, offset: Int, size: Int, timeUs: Long) {}
    }

    private class UtilityPlugin : FxPlugin {
        private val gainL = Smoothed()
        private val gainR = Smoothed()
        private val width = Smoothed()
        private var swap = false

        override fun prepare(rate: Double, maxBlock: Int) {
            gainL.prepare(rate, 20f)
            gainR.prepare(rate, 20f)
            width.prepare(rate, 20f)
        }

        override fun reset() {
            gainL.snap(gainL.target)
            gainR.snap(gainR.target)
            width.snap(width.target)
        }

        override fun update(values: FloatArray) {
            val gain = dbToGain(values[0])
            val pan = values[1] / 100f
            val angle = (pan + 1f) * PiF * 0.25f
            val invL = if (values[3] > 0.5f) -1f else 1f
            val invR = if (values[4] > 0.5f) -1f else 1f
            gainL.set(gain * cos(angle) * 1.41421356f * invL)
            gainR.set(gain * sin(angle) * 1.41421356f * invR)
            width.set(values[2] / 100f)
            swap = values[5] > 0.5f
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (i in 0 until frames) {
                val a = if (swap) right[i] else left[i]
                val b = if (swap) left[i] else right[i]
                val w = width.next()
                val mid = (a + b) * 0.5f
                val side = (a - b) * 0.5f * w
                left[i] = (mid + side) * gainL.next()
                right[i] = (mid - side) * gainR.next()
            }
        }
    }

    private class StereoPlugin : FxPlugin {
        private var rate = 48000.0
        private val haas = DelayLine()
        private val bassL = OnePole()
        private val bassR = OnePole()
        private val mid = Smoothed()
        private val side = Smoothed()
        private var monoBass = false
        private var haasSamples = 0
        private var balL = 1f
        private var balR = 1f

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            haas.prepare((0.032 * rate).toInt() + 4)
            mid.prepare(rate, 20f)
            side.prepare(rate, 20f)
        }

        override fun reset() {
            haas.reset()
            bassL.reset()
            bassR.reset()
        }

        override fun update(values: FloatArray) {
            val w = values[0] / 100f
            mid.set(dbToGain(values[1]))
            side.set(dbToGain(values[2]) * w)
            monoBass = values[3] > 21f
            bassL.setCutoff(rate, values[3])
            bassR.setCutoff(rate, values[3])
            haasSamples = (values[4] * 0.001f * rate.toFloat()).toInt()
            val bal = values[5] / 100f
            balL = if (bal > 0f) 1f - bal else 1f
            balR = if (bal < 0f) 1f + bal else 1f
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (i in 0 until frames) {
                var a = left[i]
                var b = right[i]
                if (monoBass) {
                    val lowA = bassL.lowpass(a)
                    val lowB = bassR.lowpass(b)
                    val lowMid = (lowA + lowB) * 0.5f
                    a = a - lowA + lowMid
                    b = b - lowB + lowMid
                }
                val m = (a + b) * 0.5f * mid.next()
                val s = (a - b) * 0.5f * side.next()
                a = m + s
                b = m - s
                haas.write(b)
                if (haasSamples > 0) b = haas.read(haasSamples)
                left[i] = a * balL
                right[i] = b * balR
            }
        }
    }

    private class EqPlugin : FxPlugin {
        private var rate = 48000.0
        private val left = Array(7) { Biquad() }
        private val right = Array(7) { Biquad() }
        private val active = BooleanArray(7)
        private val out = Smoothed()

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            out.prepare(rate, 20f)
        }

        override fun reset() {
            left.forEach { it.reset() }
            right.forEach { it.reset() }
        }

        override fun update(values: FloatArray) {
            active[0] = values[0] > 10.5f
            active[1] = abs(values[2]) > 0.01f
            active[2] = abs(values[4]) > 0.01f
            active[3] = abs(values[7]) > 0.01f
            active[4] = abs(values[10]) > 0.01f
            active[5] = abs(values[13]) > 0.01f
            active[6] = values[14] < 21900f
            configure(0, FilterShape.HighPass, values[0], 0.7071f, 0f)
            configure(1, FilterShape.LowShelf, values[1], 0.7071f, values[2])
            configure(2, FilterShape.Peak, values[3], values[5], values[4])
            configure(3, FilterShape.Peak, values[6], values[8], values[7])
            configure(4, FilterShape.Peak, values[9], values[11], values[10])
            configure(5, FilterShape.HighShelf, values[12], 0.7071f, values[13])
            configure(6, FilterShape.LowPass, values[14], 0.7071f, 0f)
            out.set(dbToGain(values[15]))
        }

        private fun configure(band: Int, shape: FilterShape, hz: Float, q: Float, db: Float) {
            left[band].set(shape, rate, hz, q, db)
            right[band].copyCoeffsFrom(left[band])
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (b in 0 until 7) {
                if (!active[b]) continue
                val fl = this.left[b]
                val fr = this.right[b]
                for (i in 0 until frames) {
                    left[i] = fl.process(left[i])
                    right[i] = fr.process(right[i])
                }
            }
            for (i in 0 until frames) {
                val g = out.next()
                left[i] *= g
                right[i] *= g
            }
        }
    }

    private class FilterPlugin : FxPlugin {
        private class Svf {
            var ic1 = 0f
            var ic2 = 0f
        }

        private var rate = 48000.0
        private val state = Array(4) { Svf() }
        private val cutoff = Smoothed()
        private val mix = Smoothed()
        private var k = 1.4f
        private var drive = 1f
        private var type = 0
        private var stages = 1

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            cutoff.prepare(rate, 30f)
            mix.prepare(rate, 20f)
        }

        override fun reset() {
            for (s in state) {
                s.ic1 = 0f
                s.ic2 = 0f
            }
        }

        override fun update(values: FloatArray) {
            type = values[0].toInt()
            cutoff.set(values[1])
            if (cutoff.value <= 0f) cutoff.snap(values[1])
            k = 2f - 1.95f * (values[2] / 100f)
            stages = if (values[3] > 0.5f) 2 else 1
            drive = dbToGain(values[4])
            mix.set(values[5] / 100f)
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            val tanhDrive = if (drive > 1.001f) tanh(drive) else 1f
            for (i in 0 until frames) {
                val hz = clampf(cutoff.next(), 20f, rate.toFloat() * 0.45f)
                val g = tan(PiF * hz / rate.toFloat())
                val a1 = 1f / (1f + g * (g + k))
                val m = mix.next()
                val inL = left[i]
                val inR = right[i]
                var yL = if (drive > 1.001f) tanh(inL * drive) / tanhDrive else inL
                var yR = if (drive > 1.001f) tanh(inR * drive) / tanhDrive else inR
                for (s in 0 until stages) {
                    yL = tick(state[s], yL, g, a1)
                    yR = tick(state[2 + s], yR, g, a1)
                }
                left[i] = inL * (1f - m) + yL * m
                right[i] = inR * (1f - m) + yR * m
            }
        }

        private fun tick(s: Svf, x: Float, g: Float, a1: Float): Float {
            val v1 = a1 * (s.ic1 + g * (x - s.ic2))
            val v2 = s.ic2 + g * v1
            s.ic1 = undenormal(2f * v1 - s.ic1)
            s.ic2 = undenormal(2f * v2 - s.ic2)
            val low = v2
            val band = v1
            val high = x - k * v1 - v2
            return when (type) {
                1 -> high
                2 -> band * k
                3 -> low + high
                else -> low
            }
        }
    }

    private class CompressorPlugin : FxPlugin {
        private var rate = 48000.0
        private var threshold = -18f
        private var slope = 0.66f
        private var knee = 6f
        private var attack = 0f
        private var release = 0f
        private var rms = 0f
        private var link = 1f
        private var rmsMode = true
        private var sidechain = false
        private var grL = 0f
        private var grR = 0f
        private var msL = 0f
        private var msR = 0f
        @Volatile private var meter = 0f
        private val scL = OnePole()
        private val scR = OnePole()
        private val makeup = Smoothed()
        private val mix = Smoothed()

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            rms = envCoeff(rate, 10f)
            makeup.prepare(rate, 20f)
            mix.prepare(rate, 20f)
            reset()
        }

        override fun reset() {
            grL = 0f; grR = 0f
            msL = 0f; msR = 0f
            scL.reset()
            scR.reset()
        }

        override fun update(values: FloatArray) {
            threshold = values[0]
            slope = 1f - 1f / max(1f, values[1])
            knee = values[2]
            attack = envCoeff(rate, values[3])
            release = envCoeff(rate, values[4])
            val autoGain = if (values[6] > 0.5f) -threshold * slope * 0.5f else 0f
            makeup.set(dbToGain(values[5] + autoGain))
            rmsMode = values[7] > 0.5f
            link = values[8] / 100f
            sidechain = values[9] > 21f
            scL.setCutoff(rate, values[9])
            scR.setCutoff(rate, values[9])
            mix.set(values[10] / 100f)
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            var deepest = 0f
            for (i in 0 until frames) {
                val dl = if (sidechain) scL.highpass(left[i]) else left[i]
                val dr = if (sidechain) scR.highpass(right[i]) else right[i]
                var levelL: Float
                var levelR: Float
                if (rmsMode) {
                    msL += (dl * dl - msL) * rms
                    msR += (dr * dr - msR) * rms
                    levelL = sqrt(msL)
                    levelR = sqrt(msR)
                } else {
                    levelL = abs(dl)
                    levelR = abs(dr)
                }
                val linked = max(levelL, levelR)
                levelL = linked * link + levelL * (1f - link)
                levelR = linked * link + levelR * (1f - link)
                grL = follow(grL, reduction(gainToDb(levelL)))
                grR = follow(grR, reduction(gainToDb(levelR)))
                val mk = makeup.next()
                val m = mix.next()
                left[i] = left[i] * (1f - m) + left[i] * dbToGain(-grL) * mk * m
                right[i] = right[i] * (1f - m) + right[i] * dbToGain(-grR) * mk * m
                deepest = max(deepest, max(grL, grR))
            }
            meter = -deepest
        }

        override fun readMeters(out: FloatArray) {
            out[0] = meter
        }

        private fun reduction(db: Float): Float {
            val over = db - threshold
            if (knee > 0f && 2f * abs(over) <= knee) {
                val k = over + knee * 0.5f
                return slope * k * k / (2f * knee)
            }
            return if (over > 0f) over * slope else 0f
        }

        private fun follow(current: Float, target: Float): Float =
            current + (target - current) * (if (target > current) attack else release)
    }

    private class LimiterPlugin : FxPlugin {
        private var rate = 48000.0
        private var look = 72
        private var gains = FloatArray(73) { 1f }
        private var mins = FloatArray(72) { 1f }
        private var sum = 72f
        private var out = 1f
        private var ceiling = 0.89f
        private var release = 0f
        @Volatile private var meter = 0f
        private var gainPos = 0
        private var minPos = 0
        private val delayL = DelayLine()
        private val delayR = DelayLine()
        private val input = Smoothed()

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            look = max(1, (0.0015 * rate).toInt())
            gains = FloatArray(look + 1) { 1f }
            mins = FloatArray(look) { 1f }
            delayL.prepare(look + 2)
            delayR.prepare(look + 2)
            input.prepare(rate, 20f)
            reset()
        }

        override fun reset() {
            gains.fill(1f)
            mins.fill(1f)
            sum = look.toFloat()
            gainPos = 0
            minPos = 0
            out = 1f
            delayL.reset()
            delayR.reset()
        }

        override fun update(values: FloatArray) {
            input.set(dbToGain(values[0]))
            ceiling = dbToGain(values[1])
            release = envCoeff(rate, values[2])
        }

        override fun latency(): Int = look

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            var deepest = 1f
            for (i in 0 until frames) {
                val inGain = input.next()
                val a = left[i] * inGain
                val b = right[i] * inGain
                val peak = max(abs(a), abs(b))
                gains[gainPos] = if (peak > ceiling) ceiling / peak else 1f
                gainPos = (gainPos + 1) % gains.size
                var lowest = 1f
                for (g in gains) if (g < lowest) lowest = g
                sum += lowest - mins[minPos]
                mins[minPos] = lowest
                minPos = (minPos + 1) % look
                val ramp = sum / look.toFloat()
                out = if (ramp < out) ramp else out + (ramp - out) * release
                val gain = min(out, ramp)
                val heldL = delayL.read(look)
                val heldR = delayR.read(look)
                delayL.write(a)
                delayR.write(b)
                left[i] = heldL * gain
                right[i] = heldR * gain
                if (gain < deepest) deepest = gain
            }
            meter = gainToDb(deepest)
        }

        override fun readMeters(out: FloatArray) {
            out[0] = meter
        }
    }

    private class GatePlugin : FxPlugin {
        private var rate = 48000.0
        private var env = 0f
        private var gain = 1f
        private var openAt = 0.003f
        private var closeAt = 0.002f
        private var floor = 0.01f
        private var attack = 0f
        private var release = 0f
        private var follow = 0f
        private var fall = 0f
        @Volatile private var meter = 0f
        private var hold = 0
        private var holdLeft = 0
        private var open = false

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            reset()
        }

        override fun reset() {
            env = 0f
            gain = 1f
            holdLeft = 0
            open = false
        }

        override fun update(values: FloatArray) {
            openAt = dbToGain(values[0])
            closeAt = dbToGain(values[0] - 3f)
            floor = dbToGain(values[1])
            attack = envCoeff(rate, values[2])
            hold = (values[3] * 0.001f * rate.toFloat()).toInt()
            release = envCoeff(rate, values[4])
            follow = envCoeff(rate, 0.5f)
            fall = envCoeff(rate, 30f)
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            var lowest = 1f
            for (i in 0 until frames) {
                val level = max(abs(left[i]), abs(right[i]))
                env += (level - env) * (if (level > env) follow else fall)
                if (env >= openAt) {
                    open = true
                    holdLeft = hold
                } else if (env < closeAt) {
                    if (holdLeft > 0) holdLeft-- else open = false
                }
                val target = if (open) 1f else floor
                gain += (target - gain) * (if (target > gain) attack else release)
                left[i] *= gain
                right[i] *= gain
                if (gain < lowest) lowest = gain
            }
            meter = gainToDb(lowest)
        }

        override fun readMeters(out: FloatArray) {
            out[0] = meter
        }
    }

    private class TransientPlugin : FxPlugin {
        private var fast = 0f
        private var slow = 0f
        private var gainDb = 0f
        private var attack = 0f
        private var sustain = 0f
        private var fastUp = 0f
        private var fastDown = 0f
        private var slowUp = 0f
        private var slowDown = 0f
        private var smooth = 0f
        private val output = Smoothed()

        override fun prepare(rate: Double, maxBlock: Int) {
            fastUp = envCoeff(rate, 0.5f)
            fastDown = envCoeff(rate, 30f)
            slowUp = envCoeff(rate, 25f)
            slowDown = envCoeff(rate, 250f)
            smooth = envCoeff(rate, 2f)
            output.prepare(rate, 20f)
            reset()
        }

        override fun reset() {
            fast = 0f
            slow = 0f
            gainDb = 0f
        }

        override fun update(values: FloatArray) {
            attack = values[0] / 100f
            sustain = values[1] / 100f
            output.set(dbToGain(values[2]))
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (i in 0 until frames) {
                val level = max(abs(left[i]), abs(right[i]))
                fast += (level - fast) * (if (level > fast) fastUp else fastDown)
                slow += (level - slow) * (if (level > slow) slowUp else slowDown)
                val diff = gainToDb(fast + 1e-9f) - gainToDb(slow + 1e-9f)
                val target = if (diff > 0f) attack * min(diff, 12f) * 1.5f else sustain * min(-diff, 12f) * 1.5f
                gainDb += (target - gainDb) * smooth
                val g = dbToGain(gainDb) * output.next()
                left[i] *= g
                right[i] *= g
            }
        }
    }

    private class SaturationPlugin : FxPlugin {
        private var rate = 48000.0
        private val drive = Smoothed()
        private val mix = Smoothed()
        private val out = Smoothed()
        private val tiltL = OnePole()
        private val tiltR = OnePole()
        private var prevL = 0f
        private var prevR = 0f
        private var lowGain = 1f
        private var highGain = 1f
        private var tilting = false
        private var type = 0

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            drive.prepare(rate, 20f)
            mix.prepare(rate, 20f)
            out.prepare(rate, 20f)
            tiltL.setCutoff(rate, 800f)
            tiltR.setCutoff(rate, 800f)
            reset()
        }

        override fun reset() {
            prevL = 0f
            prevR = 0f
            tiltL.reset()
            tiltR.reset()
        }

        override fun update(values: FloatArray) {
            drive.set(dbToGain(values[0]))
            type = values[1].toInt()
            val tilt = values[2] / 100f
            lowGain = dbToGain(-6f * tilt)
            highGain = dbToGain(6f * tilt)
            tilting = abs(tilt) > 0.001f
            mix.set(values[3] / 100f)
            out.set(dbToGain(values[4]))
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (i in 0 until frames) {
                val d = drive.next()
                val level = 1f / d.toDouble().pow(0.6).toFloat()
                val m = mix.next()
                val o = out.next()
                var wl = shapeL(left[i] * d) * level
                var wr = shapeR(right[i] * d) * level
                if (tilting) {
                    val lowL = tiltL.lowpass(wl)
                    val lowR = tiltR.lowpass(wr)
                    wl = lowL * lowGain + (wl - lowL) * highGain
                    wr = lowR * lowGain + (wr - lowR) * highGain
                }
                left[i] = (left[i] * (1f - m) + wl * m) * o
                right[i] = (right[i] * (1f - m) + wr * m) * o
            }
        }

        private fun logCosh(x: Float): Float {
            val a = abs(x).toDouble()
            return (a + ln(1.0 + exp(-2.0 * a)) - 0.6931471805599453).toFloat()
        }

        private fun curve(x: Float): Float = when (type) {
            1 -> tanh(x + 0.3f) - tanh(0.3f)
            2 -> clampf(x, -1f, 1f)
            else -> tanh(x)
        }

        private fun antiderivative(x: Float): Float = when (type) {
            1 -> logCosh(x + 0.3f) - x * tanh(0.3f)
            2 -> if (abs(x) <= 1f) x * x * 0.5f else abs(x) - 0.5f
            else -> logCosh(x)
        }

        private fun shapeL(x: Float): Float {
            val dx = x - prevL
            val y = if (abs(dx) > 1e-4f) (antiderivative(x) - antiderivative(prevL)) / dx else curve((x + prevL) * 0.5f)
            prevL = x
            return y
        }

        private fun shapeR(x: Float): Float {
            val dx = x - prevR
            val y = if (abs(dx) > 1e-4f) (antiderivative(x) - antiderivative(prevR)) / dx else curve((x + prevR) * 0.5f)
            prevR = x
            return y
        }
    }

    private class DelayPlugin : FxPlugin {
        private var rate = 48000.0
        private val lineL = DelayLine()
        private val lineR = DelayLine()
        private val lowL = OnePole()
        private val lowR = OnePole()
        private val highL = OnePole()
        private val highR = OnePole()
        private val time = Smoothed()
        private val mix = Smoothed()
        private val wow = Lfo()
        private var feedback = 0.35f
        private var wowDepth = 0f
        private var duck = 0f
        private var duckEnv = 0f
        private var duckAttack = 0f
        private var duckRelease = 0f
        private var pingPong = false

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            val maxSamples = (2.02 * rate).toInt()
            lineL.prepare(maxSamples)
            lineR.prepare(maxSamples)
            time.prepare(rate, 150f)
            mix.prepare(rate, 20f)
            wow.set(rate, 0.4f)
            duckAttack = (1.0 - exp(-1.0 / (0.005 * rate))).toFloat()
            duckRelease = (1.0 - exp(-1.0 / (0.25 * rate))).toFloat()
            reset()
        }

        override fun reset() {
            lineL.reset()
            lineR.reset()
            lowL.reset()
            lowR.reset()
            highL.reset()
            highR.reset()
            duckEnv = 0f
            time.snap(time.target)
        }

        override fun update(values: FloatArray) {
            time.set(values[0] * 0.001f * rate.toFloat())
            if (time.value <= 0f) time.snap(time.target)
            feedback = values[1] / 100f
            pingPong = values[2] > 0.5f
            lowL.setCutoff(rate, values[3])
            lowR.setCutoff(rate, values[3])
            highL.setCutoff(rate, values[4])
            highR.setCutoff(rate, values[4])
            wowDepth = values[5] / 100f * 0.002f * rate.toFloat()
            duck = values[6] / 100f
            mix.set(values[7] / 100f)
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            val cap = (lineL.capacity() - 4).toFloat()
            for (i in 0 until frames) {
                val wobble = wow.next() * wowDepth
                val delay = clampf(time.next() + wobble, 1f, cap)
                val echoL = lineL.readCubic(delay)
                val echoR = lineR.readCubic(delay)
                val fbL = highL.lowpass(lowL.highpass(echoL)) * feedback
                val fbR = highR.lowpass(lowR.highpass(echoR)) * feedback
                if (pingPong) {
                    lineL.write(undenormal((left[i] + right[i]) * 0.5f + fbR))
                    lineR.write(undenormal(fbL))
                } else {
                    lineL.write(undenormal(left[i] + fbL))
                    lineR.write(undenormal(right[i] + fbR))
                }
                var duckGain = 1f
                if (duck > 0f) {
                    val level = max(abs(left[i]), abs(right[i]))
                    duckEnv += (level - duckEnv) * (if (level > duckEnv) duckAttack else duckRelease)
                    duckGain = 1f / (1f + duck * 8f * duckEnv)
                }
                val m = mix.next()
                val dry = min(1f, 2f * (1f - m))
                val wet = min(1f, 2f * m) * duckGain
                left[i] = left[i] * dry + echoL * wet
                right[i] = right[i] * dry + echoR * wet
            }
        }
    }

    private class ChorusPlugin : FxPlugin {
        private var rate = 48000.0
        private val lineL = DelayLine()
        private val lineR = DelayLine()
        private val lfoL = Lfo()
        private val lfoR = Lfo()
        private val mix = Smoothed()
        private val base = Smoothed()
        private var depth = 0.4f
        private var feedback = 0f
        private var phase = -1f
        private var mode = 0

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            val maxSamples = (0.05 * rate).toInt() + 8
            lineL.prepare(maxSamples)
            lineR.prepare(maxSamples)
            mix.prepare(rate, 20f)
            base.prepare(rate, 80f)
            reset()
        }

        override fun reset() {
            lineL.reset()
            lineR.reset()
        }

        override fun update(values: FloatArray) {
            mode = values[0].toInt()
            lfoL.set(rate, values[1])
            lfoR.set(rate, values[1])
            val ph = values[5] / 360f
            if (ph != phase) {
                lfoR.phase = lfoL.phase + ph
                if (lfoR.phase >= 1f) lfoR.phase -= 1f
                phase = ph
            }
            val ms = if (mode == 1) min(values[3], 5f) else values[3]
            base.set(ms * 0.001f * rate.toFloat())
            if (base.value <= 0f) base.snap(base.target)
            depth = values[2] / 100f
            feedback = if (mode == 1) values[4] / 100f else values[4] / 200f
            mix.set(if (mode == 2) 1f else values[6] / 100f)
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            for (i in 0 until frames) {
                val b = base.next()
                val swing = b * 0.9f * depth
                val dl = max(1f, b + lfoL.next() * swing)
                val dr = max(1f, b + lfoR.next() * swing)
                val wetL = lineL.readCubic(dl)
                val wetR = lineR.readCubic(dr)
                lineL.write(undenormal(left[i] + wetL * feedback))
                lineR.write(undenormal(right[i] + wetR * feedback))
                val m = mix.next()
                left[i] = left[i] * (1f - m) + wetL * m
                right[i] = right[i] * (1f - m) + wetR * m
            }
        }
    }

    // -------------------------------------------------------------------------
    // Space Reverb (16-line Hadamard FDN)
    // -------------------------------------------------------------------------

    private class SpacePlugin : FxPlugin {
        private var rate = 0.0
        private var started = false

        private val lines = Array(Lines) { DelayLine() }
        private val sideL = DelayLine()
        private val sideR = DelayLine()
        private val earlyLine = DelayLine()
        private val diffL = Array(4) { DelayLine() }
        private val diffR = Array(4) { DelayLine() }
        private val erDiffL = Array(2) { DelayLine() }
        private val erDiffR = Array(2) { DelayLine() }

        private val diffLen = IntArray(4) { 1 }
        private val diffGain = FloatArray(4)
        private val erDiffLen = IntArray(2) { 1 }
        private val earlyTapL = IntArray(EarlyTaps)
        private val earlyTapR = IntArray(EarlyTaps)

        private val lfo = Array(Lines) { Lfo() }
        private val lowSplit = Array(Lines) { OnePole() }
        private val highSplit = Array(Lines) { OnePole() }
        private val current = FloatArray(Lines)
        private val target = FloatArray(Lines)
        private val gainLow = FloatArray(Lines)
        private val gainMid = FloatArray(Lines)
        private val gainHigh = FloatArray(Lines)
        private val reads = FloatArray(Lines)

        private val glide = Smoothed()
        private var preDelaySamples = 0
        private var modSamples = 0f
        private val lowCutL = Biquad()
        private val lowCutR = Biquad()
        private val highCutL = Biquad()
        private val highCutR = Biquad()
        private var wetNorm = 1f
        private var dryGain = 1f
        private var wetGain = 0.6f
        private var duckEnv = 0f
        private var duckAttack = 0f
        private var duckRelease = 0f

        private var earlyLevel = 0.35f
        private var width = 1f
        private var duck = 0f
        private var freeze = false

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate
            val maxLineMs = MaxBaseMs * MaxScale + 4f
            for (l in lines) l.prepare((maxLineMs * 0.001 * rate).toInt() + 8)
            sideL.prepare((0.26 * rate).toInt() + 8)
            sideR.prepare((0.26 * rate).toInt() + 8)
            earlyLine.prepare((0.12 * rate).toInt() + 8)
            for (i in 0 until 4) {
                diffL[i].prepare((0.03 * rate).toInt() + 8)
                diffR[i].prepare((0.03 * rate).toInt() + 8)
            }
            for (i in 0 until 2) {
                erDiffL[i].prepare((0.01 * rate).toInt() + 8)
                erDiffR[i].prepare((0.01 * rate).toInt() + 8)
            }
            for (i in 0 until Lines) {
                lfo[i].phase = i.toFloat() / Lines
                current[i] = 0f
                target[i] = 0f
            }
            glide.prepare(rate, 120f)
            duckEnv = 0f
            reset()
        }

        override fun reset() {
            for (l in lines) l.reset()
            sideL.reset()
            sideR.reset()
            earlyLine.reset()
            for (i in 0 until 4) {
                diffL[i].reset()
                diffR[i].reset()
            }
            for (i in 0 until 2) {
                erDiffL[i].reset()
                erDiffR[i].reset()
            }
            for (i in 0 until Lines) {
                lowSplit[i].reset()
                highSplit[i].reset()
                current[i] = target[i]
            }
            lowCutL.reset(); lowCutR.reset()
            highCutL.reset(); highCutR.reset()
            duckEnv = 0f
        }

        override fun update(values: FloatArray) {
            if (rate <= 0.0) return
            val snap = !started
            started = true

            val preDelayMs = values[0]
            val decaySec = values[1]
            val bassMul = values[2]
            val trebleMul = values[3]
            val bassHz = values[4]
            val trebleHz = values[5]
            val size = clampf(values[6] / 100f, 0f, 1f)
            val diffusion = values[7] / 100f
            earlyLevel = clampf(values[8] / 100f, 0f, 1f)
            val modHz = values[9]
            val modDepth = clampf(values[10] / 100f, 0f, 1f)
            val lowCutHz = values[11]
            val highCutHz = values[12]
            width = clampf(values[13] / 100f, 0f, 2f)
            duck = values[14] / 100f
            freeze = values[15] > 0.5f
            val mix = clampf(values[16] / 100f, 0f, 1f)

            val scale = MinScale + (MaxScale - MinScale) * size
            for (i in 0 until Lines) {
                val ms = MinBaseMs * (MaxBaseMs / MinBaseMs).toDouble().pow(i.toDouble() / (Lines - 1)).toFloat() * scale
                target[i] = nextPrime((ms * 0.001 * rate).toInt()).toFloat()
                if (snap) current[i] = target[i]
                lfo[i].set(rate, modHz * (0.75f + 0.5f * i / (Lines - 1)))
                lowSplit[i].setCutoff(rate, bassHz)
                highSplit[i].setCutoff(rate, trebleHz)
            }
            val decay = max(0.05f, decaySec)
            val moving = modDepth > 0f
            val midFix = if (moving) MidModFix else 1f
            val trebleFix = if (moving) TrebleModFix else 1f
            for (i in 0 until Lines) {
                val seconds = target[i] / rate.toFloat()
                gainLow[i] = if (freeze) FreezeGain else 10.0.pow((-3.0 * seconds / (decay * bassMul))).toFloat()
                gainMid[i] = if (freeze) FreezeGain else 10.0.pow((-3.0 * seconds / (decay * midFix))).toFloat()
                gainHigh[i] = if (freeze) FreezeGain else 10.0.pow((-3.0 * seconds / (decay * trebleMul * trebleFix))).toFloat()
            }
            val diffScale = 0.5f + 0.5f * size
            for (i in 0 until 4) diffLen[i] = max(1, (DiffMs[i] * diffScale * 0.001 * rate).toInt())
            diffGain[0] = 0.75f * diffusion
            diffGain[1] = 0.75f * diffusion
            diffGain[2] = 0.625f * diffusion
            diffGain[3] = 0.625f * diffusion
            for (i in 0 until 2) erDiffLen[i] = max(1, (ErDiffMs[i] * 0.001 * rate).toInt())
            val erScale = 0.35f + 0.9f * size
            for (t in 0 until EarlyTaps) {
                earlyTapL[t] = max(1, (EarlyMsL[t] * erScale * 0.001 * rate).toInt())
                earlyTapR[t] = max(1, (EarlyMsR[t] * erScale * 0.001 * rate).toInt())
            }
            preDelaySamples = (clampf(preDelayMs, 0f, 250f) * 0.001f * rate.toFloat()).toInt()
            modSamples = modDepth * 0.0015f * rate.toFloat()
            lowCutL.set(FilterShape.HighPass, rate, lowCutHz, 0.7071f)
            lowCutR.copyCoeffsFrom(lowCutL)
            highCutL.set(FilterShape.LowPass, rate, highCutHz, 0.7071f)
            highCutR.copyCoeffsFrom(highCutL)
            wetNorm = clampf(sqrt(1.5f / decay), 0.3f, 1.4f)
            dryGain = min(1f, 2f * (1f - mix))
            wetGain = min(1f, 2f * mix)
            duckRelease = (1.0 - exp(-1.0 / (0.3 * rate))).toFloat()
            duckAttack = (1.0 - exp(-1.0 / (0.005 * rate))).toFloat()
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            val inputGain = if (freeze) 0f else 0.5f
            val modulate = modSamples > 0.05f
            for (n in 0 until frames) {
                val dryL = left[n]
                val dryR = right[n]

                sideL.write(dryL)
                sideR.write(dryR)
                val inL = if (preDelaySamples > 0) sideL.read(preDelaySamples) else dryL
                val inR = if (preDelaySamples > 0) sideR.read(preDelaySamples) else dryR

                earlyLine.write(inL + inR)
                var erL = 0f
                var erR = 0f
                for (t in 0 until EarlyTaps) {
                    erL += EarlyGain[t] * earlyLine.read(earlyTapL[t])
                    erR += EarlyGain[t] * earlyLine.read(earlyTapR[t])
                }
                for (i in 0 until 2) {
                    erL = allpass(erDiffL[i], erL, erDiffLen[i], 0.6f)
                    erR = allpass(erDiffR[i], erR, erDiffLen[i], 0.6f)
                }
                erL *= 0.35f
                erR *= 0.35f

                var dL = inL + erL * 0.5f
                var dR = inR + erR * 0.5f
                for (i in 0 until 4) {
                    dL = allpass(diffL[i], dL, diffLen[i], diffGain[i])
                    dR = allpass(diffR[i], dR, diffLen[i] + 7, diffGain[i])
                }

                for (i in 0 until Lines) {
                    current[i] += (target[i] - current[i]) * glide.coeff
                    val wobble = if (modulate) lfo[i].next() * modSamples else 0f
                    reads[i] = lines[i].readCubic(max(2f, current[i] + wobble))
                }

                var lateL = 0f
                var lateR = 0f
                for (i in 0 until Lines) {
                    lateL += OutL[i] * reads[i]
                    lateR += OutR[i] * reads[i]
                }

                for (i in 0 until Lines) {
                    val x = reads[i]
                    if (freeze) {
                        reads[i] = x * FreezeGain
                    } else {
                        val low = lowSplit[i].lowpass(x)
                        val rest = x - low
                        val mid = highSplit[i].lowpass(rest)
                        val high = rest - mid
                        reads[i] = low * gainLow[i] + mid * gainMid[i] + high * gainHigh[i]
                    }
                }
                hadamard16(reads)
                for (i in 0 until Lines) {
                    val inp = (if ((i and 1) != 0) dR else dL) * InSign[i] * inputGain
                    lines[i].write(undenormal(reads[i] + inp))
                }

                var wetL = (lateL * LateScale + erL * earlyLevel * 2f) * wetNorm
                var wetR = (lateR * LateScale + erR * earlyLevel * 2f) * wetNorm
                wetL = highCutL.process(lowCutL.process(wetL))
                wetR = highCutR.process(lowCutR.process(wetR))
                val mid = (wetL + wetR) * 0.5f
                val side = (wetL - wetR) * 0.5f * width
                wetL = mid + side
                wetR = mid - side

                var duckGain = 1f
                if (duck > 0f) {
                    val level = max(abs(dryL), abs(dryR))
                    duckEnv += (level - duckEnv) * (if (level > duckEnv) duckAttack else duckRelease)
                    duckGain = 1f / (1f + duck * 6f * duckEnv)
                }

                left[n] = dryL * dryGain + wetL * wetGain * duckGain
                right[n] = dryR * dryGain + wetR * wetGain * duckGain
            }
        }

        private fun allpass(line: DelayLine, x: Float, delay: Int, g: Float): Float {
            val delayed = line.read(delay)
            val v = x + g * delayed
            line.write(undenormal(v))
            return delayed - g * v
        }

        private fun hadamard16(x: FloatArray) {
            var span = 1
            while (span < Lines) {
                var i = 0
                while (i < Lines) {
                    for (j in i until i + span) {
                        val a = x[j]
                        val b = x[j + span]
                        x[j] = a + b
                        x[j + span] = a - b
                    }
                    i += span shl 1
                }
                span = span shl 1
            }
            for (i in 0 until Lines) x[i] *= 0.25f
        }

        companion object {
            private const val Lines = 16
            private const val MinBaseMs = 9f
            private const val MaxBaseMs = 63f
            private const val MinScale = 0.35f
            private const val MaxScale = 1.6f
            private const val FreezeGain = 0.99995f
            private const val MidModFix = 1.05f
            private const val TrebleModFix = 1.25f
            private const val EarlyTaps = 12
            private const val LateScale = 0.35f
            private val DiffMs = floatArrayOf(4.7f, 3.6f, 12.7f, 9.3f)
            private val ErDiffMs = floatArrayOf(1.3f, 2.9f)
            private val EarlyMsL = floatArrayOf(3.1f, 7.9f, 11.3f, 15.7f, 19.1f, 23.9f, 29.3f, 33.1f, 41.3f, 47.9f, 55.3f, 63.7f)
            private val EarlyMsR = floatArrayOf(4.3f, 6.7f, 12.9f, 14.1f, 21.7f, 25.3f, 27.1f, 36.7f, 39.9f, 51.1f, 53.9f, 67.3f)
            private val EarlyGain = floatArrayOf(0.84f, -0.63f, 0.55f, -0.47f, 0.41f, -0.36f, 0.31f, -0.27f, 0.23f, -0.2f, 0.17f, -0.14f)
            private val InSign = floatArrayOf(1f, 1f, -1f, -1f, 1f, -1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f, -1f, 1f, 1f)
            private val OutL = floatArrayOf(1f, 0f, 1f, 0f, -1f, 0f, 1f, 0f, 1f, 0f, -1f, 0f, 1f, 0f, -1f, 0f)
            private val OutR = floatArrayOf(0f, 1f, 0f, -1f, 0f, 1f, 0f, 1f, 0f, -1f, 0f, 1f, 0f, 1f, 0f, -1f)
        }
    }

    // -------------------------------------------------------------------------
    // Progenitor 2 Reverb (JamesDSP / sndfilter faithful JVM port)
    // -------------------------------------------------------------------------

    private data class ProgenitorSettings(
        val oversample: Int = 1,
        val erToLate: Float = 0.4f,
        val erWetDb: Float = -9f,
        val dryDb: Float = -7f,
        val erFactor: Float = 1.6f,
        val erWidth: Float = 0.7f,
        val width: Float = 1f,
        val wetDb: Float = 0f,
        val wander: Float = 0.25f,
        val bassBoost: Float = 0.15f,
        val spin: Float = 0.7f,
        val inputLpf: Float = 17000f,
        val bassLpf: Float = 500f,
        val dampLpf: Float = 7000f,
        val outputLpf: Float = 10000f,
        val rt60: Float = 3.2f,
        val delay: Float = 0.02f,
    )

    private val progenitorPresets = listOf(
        "Default" to ProgenitorSettings(1, 0.40f, -9.0f, -7f, 1.6f, 0.7f, 1.0f, 0f, 0.25f, 0.15f, 0.7f, 17000f, 500f, 7000f, 10000f, 3.2f, 0.020f),
        "Small hall 1" to ProgenitorSettings(1, 0.30f, -9.0f, -7f, 1.0f, 0.7f, 1.0f, -8f, 0.3f, 0.25f, 0.7f, 18000f, 600f, 9000f, 17000f, 2.1f, 0.010f),
        "Small hall 2" to ProgenitorSettings(1, 0.30f, -9.0f, -7f, 1.0f, 0.7f, 1.0f, -8f, 0.25f, 0.20f, 0.5f, 18000f, 600f, 7000f, 9000f, 2.3f, 0.010f),
        "Medium hall 1" to ProgenitorSettings(1, 0.30f, -9.0f, -7f, 1.2f, 0.7f, 1.0f, -8f, 0.25f, 0.20f, 0.7f, 18000f, 500f, 8000f, 16000f, 2.8f, 0.010f),
        "Medium hall 2" to ProgenitorSettings(1, 0.30f, -9.0f, -7f, 1.2f, 0.7f, 1.0f, -8f, 0.2f, 0.15f, 0.5f, 18000f, 500f, 6000f, 8000f, 2.9f, 0.010f),
        "Large hall 1" to ProgenitorSettings(1, 0.20f, -9.0f, -7f, 1.4f, 0.7f, 1.0f, -8f, 0.15f, 0.20f, 1.0f, 18000f, 400f, 9000f, 14000f, 3.8f, 0.018f),
        "Large hall 2" to ProgenitorSettings(1, 0.20f, -9.0f, -7f, 1.5f, 0.7f, 1.0f, -8f, 0.20f, 0.20f, 0.5f, 18000f, 400f, 5000f, 7000f, 4.2f, 0.018f),
        "Small room 1" to ProgenitorSettings(1, 0.70f, -8.0f, -7f, 0.7f, -0.4f, 0.8f, -8f, 0.20f, 0.30f, 1.6f, 18000f, 1000f, 18000f, 18000f, 0.5f, 0.005f),
        "Small room 2" to ProgenitorSettings(1, 0.70f, -8.0f, -7f, 0.8f, 0.6f, 0.9f, -8f, 0.30f, 0.30f, 0.4f, 18000f, 300f, 10000f, 18000f, 0.5f, 0.005f),
        "Medium room 1" to ProgenitorSettings(1, 0.50f, -8.0f, -7f, 1.2f, -0.4f, 0.8f, -8f, 0.20f, 0.10f, 1.6f, 18000f, 1000f, 18000f, 18000f, 0.8f, 0.008f),
        "Medium room 2" to ProgenitorSettings(1, 0.50f, -8.0f, -7f, 1.2f, 0.6f, 0.9f, -8f, 0.30f, 0.10f, 0.4f, 18000f, 300f, 10000f, 18000f, 1.2f, 0.016f),
        "Large room 1" to ProgenitorSettings(1, 0.20f, -8.0f, -7f, 2.2f, -0.4f, 0.9f, -8f, 0.20f, 0.10f, 1.6f, 18000f, 1000f, 16000f, 18000f, 1.8f, 0.010f),
        "Large room 2" to ProgenitorSettings(1, 0.20f, -8.0f, -7f, 2.2f, 0.6f, 0.9f, -8f, 0.30f, 0.10f, 0.4f, 18000f, 500f, 9000f, 18000f, 1.9f, 0.020f),
        "Medium early 1" to ProgenitorSettings(1, 0.50f, -7.0f, -6f, 1.2f, -0.4f, 0.8f, -70f, 0.20f, 0.10f, 1.6f, 18000f, 1000f, 18000f, 18000f, 0.8f, 0.008f),
        "Medium early 2" to ProgenitorSettings(1, 0.50f, -7.0f, -6f, 1.2f, 0.6f, 0.9f, -70f, 0.30f, 0.10f, 0.4f, 18000f, 300f, 10000f, 18000f, 1.2f, 0.016f),
        "Plate high" to ProgenitorSettings(2, 0.00f, -30.0f, -12f, 1.0f, 1.0f, 1.0f, -8f, 0.20f, 0.10f, 1.6f, 18000f, 1000f, 16000f, 18000f, 1.8f, 0.000f),
        "Plate low" to ProgenitorSettings(2, 0.00f, -30.0f, -12f, 1.0f, 1.0f, 1.0f, -8f, 0.30f, 0.20f, 0.4f, 18000f, 500f, 9000f, 18000f, 1.9f, 0.000f),
        "Long reverb 1" to ProgenitorSettings(2, 0.10f, -16.0f, -14f, 1.0f, 0.1f, 1.0f, -5f, 0.35f, 0.05f, 1.0f, 18000f, 100f, 10000f, 18000f, 12.0f, 0.000f),
        "Long reverb 2" to ProgenitorSettings(2, 0.10f, -16.0f, -14f, 1.0f, 0.1f, 1.0f, -5f, 0.40f, 0.05f, 1.0f, 18000f, 100f, 9000f, 18000f, 30.0f, 0.000f),
    )

    private class ProgenitorPlugin : FxPlugin {
        private var rate = 48000
        private var settings = ProgenitorSettings()
        private var configured = false

        private class PDelay {
            var buf = FloatArray(1)
            var pos = 0
            fun make(size: Int) { buf = FloatArray(max(1, size)); pos = 0 }
            fun step(v: Float): Float {
                val out = buf[pos]
                buf[pos] = v
                pos = (pos + 1) % buf.size
                return out
            }
            fun get(offset: Int): Float {
                val size = buf.size
                if (offset > size) return buf[pos]
                val off = if (offset <= 0) 1 else offset
                var p = pos - off
                if (p < 0) p += size
                return buf[p]
            }
            fun last(): Float = buf[pos]
        }

        private class PIir1 {
            var a2 = 0f; var b1 = 0f; var b2 = 0f; var y1 = 0f
            fun lpf(rate: Int, freq: Float) {
                val f = clampf(freq, 0f, rate * 0.5f)
                val t = tan(PiF * f / rate)
                b1 = t / (1f + t); b2 = b1; a2 = (1f - t) / (1f + t); y1 = 0f
            }
            fun hpf(rate: Int, freq: Float) {
                val f = clampf(freq, 0f, rate * 0.5f)
                val t = tan(PiF * f / rate)
                b1 = 1f / (1f + t); b2 = -b1; a2 = (1f - t) / (1f + t); y1 = 0f
            }
            fun retuneLpf(rate: Int, freq: Float) {
                val keep = y1; lpf(rate, freq); y1 = keep
            }
            fun copyFrom(o: PIir1) { a2 = o.a2; b1 = o.b1; b2 = o.b2; y1 = o.y1 }
            fun step(v: Float): Float {
                val out = v * b1 + y1
                y1 = undenormal(out * a2 + v * b2)
                return out
            }
        }

        private class PBq {
            var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
            var xn1 = 0f; var xn2 = 0f; var yn1 = 0f; var yn2 = 0f
            fun lpf(rate: Int, freq: Float, bw: Float) {
                val f = clampf(freq, 0f, rate * 0.5f)
                val omega = 2f * PiF * f / rate
                val cs = cos(omega); val sn = sin(omega)
                val alpha = if (sn > 1e-6f) sn * sinh(0.69314718f * 0.5f * bw * omega / sn) else 0f
                val a0inv = 1f / (1f + alpha)
                b0 = a0inv * (1f - cs) * 0.5f; b1 = 2f * b0; b2 = b0
                a1 = a0inv * -2f * cs; a2 = a0inv * (1f - alpha)
                clear()
            }
            fun lpfq(rate: Int, freq: Float, bw: Float) {
                val f = clampf(freq, 0f, rate * 0.5f)
                val omega = 2f * PiF * f / rate
                val cs = cos(omega)
                val alpha = sin(omega) * 2f * bw
                val a0inv = 1f / (1f + alpha)
                b0 = a0inv * (1f - cs) * 0.5f; b1 = 2f * b0; b2 = b0
                a1 = a0inv * -2f * cs; a2 = a0inv * (1f - alpha)
                clear()
            }
            fun apf(rate: Int, freq: Float, bw: Float) {
                val f = clampf(freq, 0f, rate * 0.5f)
                val omega = 2f * PiF * f / rate
                val sn = sin(omega)
                val alpha = if (sn > 1e-6f) sn * sinh(0.69314718f * 0.5f * bw * omega / sn) else 0f
                val a0inv = 1f / (1f + alpha)
                b0 = a0inv * (1f - alpha); b1 = a0inv * -2f * cos(omega); b2 = a0inv * (1f + alpha)
                a1 = b1; a2 = b0
                clear()
            }
            fun retuneLpf(rate: Int, freq: Float, bw: Float) {
                val k1 = xn1; val k2 = xn2; val k3 = yn1; val k4 = yn2
                lpf(rate, freq, bw)
                xn1 = k1; xn2 = k2; yn1 = k3; yn2 = k4
            }
            fun copyFrom(o: PBq) {
                b0 = o.b0; b1 = o.b1; b2 = o.b2; a1 = o.a1; a2 = o.a2
                xn1 = o.xn1; xn2 = o.xn2; yn1 = o.yn1; yn2 = o.yn2
            }
            fun step(v: Float): Float {
                val out = v * b0 + xn1 * b1 + xn2 * b2 - yn1 * a1 - yn2 * a2
                xn2 = xn1; xn1 = v; yn2 = yn1; yn1 = undenormal(out)
                return out
            }
            fun clear() { xn1 = 0f; xn2 = 0f; yn1 = 0f; yn2 = 0f }
        }

        private class Early {
            val tblL = IntArray(18)
            val tblR = IntArray(18)
            val pwL = PDelay()
            val pwR = PDelay()
            val rl = PDelay()
            val lr = PDelay()
            val apXL = PBq()
            val apXR = PBq()
            val apL = PBq()
            val apR = PBq()
            val lpL = PIir1()
            val lpR = PIir1()
            val hpL = PIir1()
            val hpR = PIir1()
            var wet1 = 0f
            var wet2 = 0f
            var outL = 0f
            var outR = 0f

            fun make(rate: Int, factor: Float, width: Float) {
                wet1 = width * 0.5f + 0.5f
                wet2 = (1f - width) * 0.5f
                val lrDelay = (0.0002f * rate).toInt()
                rl.make(lrDelay)
                lr.make(lrDelay)
                apXL.apf(rate, 740f, 4f)
                apXR.copyFrom(apXL)
                apL.apf(rate, 150f, 4f)
                apR.copyFrom(apL)
                val f = factor * rate
                for (i in 0 until 18) {
                    tblL[i] = (DelL[i] * f).toInt()
                    tblR[i] = (DelR[i] * f).toInt()
                }
                pwL.make(tblL[17] + 10)
                pwR.make(tblR[17] + 10)
                lpL.lpf(rate, 20000f)
                lpR.copyFrom(lpL)
                hpL.hpf(rate, 4f)
                hpR.copyFrom(hpL)
            }

            fun step(inL: Float, inR: Float) {
                var wetL = 0f
                var wetR = 0f
                pwL.step(inL)
                pwR.step(inR)
                for (i in 0 until 18) {
                    wetL += GainL[i] * pwL.get(tblL[i])
                    wetR += GainR[i] * pwR.get(tblR[i])
                }
                var l = rl.step(inR + wetR)
                l = apXL.step(l)
                l = apL.step(wet1 * wetL + wet2 * l)
                l = lpL.step(hpL.step(l))
                var r = lr.step(inL + wetL)
                r = apXR.step(r)
                r = apR.step(wet1 * wetR + wet2 * r)
                r = lpR.step(hpR.step(r))
                outL = l
                outR = r
            }

            companion object {
                private val DelL = floatArrayOf(0.0043f, 0.0215f, 0.0225f, 0.0268f, 0.0270f, 0.0298f, 0.0458f, 0.0485f, 0.0572f, 0.0587f, 0.0595f, 0.0612f, 0.0707f, 0.0708f, 0.0726f, 0.0741f, 0.0753f, 0.0797f)
                private val DelR = floatArrayOf(0.0053f, 0.0225f, 0.0235f, 0.0278f, 0.0290f, 0.0288f, 0.0468f, 0.0475f, 0.0582f, 0.0577f, 0.0575f, 0.0622f, 0.0697f, 0.0718f, 0.0736f, 0.0751f, 0.0763f, 0.0817f)
                private val GainL = floatArrayOf(0.841f, 0.504f, 0.491f, 0.379f, 0.380f, 0.346f, 0.289f, 0.272f, 0.192f, 0.193f, 0.217f, 0.181f, 0.180f, 0.181f, 0.176f, 0.142f, 0.167f, 0.134f)
                private val GainR = floatArrayOf(0.842f, 0.506f, 0.489f, 0.382f, 0.300f, 0.346f, 0.290f, 0.271f, 0.193f, 0.192f, 0.217f, 0.195f, 0.192f, 0.166f, 0.186f, 0.131f, 0.168f, 0.133f)
            }
        }

        private class Oversample {
            var factor = 1
            val up = PBq()
            val down = PBq()
            fun make(f: Int) {
                factor = f.coerceIn(1, 2)
                up.lpfq(2 * factor, 1f, 0.57735026f)
                down.copyFrom(up)
            }
            fun copyFrom(o: Oversample) {
                factor = o.factor; up.copyFrom(o.up); down.copyFrom(o.down)
            }
            fun stepUp(inp: Float, out: FloatArray) {
                if (factor == 1) { out[0] = inp; return }
                out[0] = up.step(inp * factor)
                for (i in 1 until factor) out[i] = up.step(0f)
            }
            fun stepDown(inp: FloatArray): Float {
                if (factor == 1) return inp[0]
                for (i in 0 until factor) down.step(inp[i])
                return inp[0]
            }
        }

        private class DcCut {
            var gain = 0f; var y1 = 0f; var y2 = 0f
            fun make(rate: Int, freq: Float) {
                val f = clampf(freq, 0f, rate * 0.5f)
                val ang = 2f * PiF * f / rate
                val sn = sin(ang)
                val sqrt3 = 1.7320508f
                gain = (sqrt3 - 2f * sn) / (sn + sqrt3 * cos(ang))
                y1 = 0f; y2 = 0f
            }
            fun copyFrom(o: DcCut) { gain = o.gain; y1 = o.y1; y2 = o.y2 }
            fun step(v: Float): Float {
                val out = v - y1 + gain * y2
                y1 = v; y2 = undenormal(out)
                return out
            }
        }

        private class FractalNoise {
            private var buf = FloatArray(1 shl 11)
            private var pos = buf.size
            private var seed = 123
            private var counter = 456

            fun make() {
                buf = FloatArray(1 shl 11)
                pos = buf.size
            }

            private fun rand(): Float {
                val m = 0x5bd1e995
                val k = counter++ * m
                seed = (k xor (k ushr 24) xor (seed * m)) * m
                val bits = (seed xor (seed ushr 13)) and 0x007FFFFF
                return java.lang.Float.intBitsToFloat(0x3F800000 or bits) - 1f
            }

            fun step(): Float {
                val size = buf.size
                if (pos >= size) {
                    pos = 0
                    var len = size
                    var tot = 1
                    var r = 0.8f
                    buf[0] = 0f
                    while (len > 1) {
                        var left = 0f
                        for (i in tot - 1 downTo 0) {
                            val right = left
                            left = buf[i * len]
                            val mid = (left + right) * 0.5f
                            buf[i * len + len / 2] = clampf(mid + r * (2f * rand() - 1f), -1f, 1f)
                        }
                        len /= 2
                        tot *= 2
                        r *= 0.70710677f
                    }
                }
                return buf[pos++]
            }
        }

        private class Osc {
            var re = 1f; var im = 0f; var sn = 0f; var co = 1f; var count = 0
            fun make(rate: Int, freq: Float) {
                count = 0; re = 1f; im = 0f
                val theta = 2f * PiF * freq / rate
                sn = sin(theta); co = cos(theta)
            }
            fun retune(rate: Int, freq: Float) {
                val theta = 2f * PiF * freq / rate
                sn = sin(theta); co = cos(theta)
            }
            fun step(): Float {
                val v = im
                var nre = re * co - im * sn
                var nim = re * sn + im * co
                if (count++ > 100000) {
                    count = 0
                    val inv = 1f / sqrt(nre * nre + nim * nim)
                    nre *= inv; nim *= inv
                }
                re = nre; im = nim
                return v
            }
        }

        private class PAllpass {
            var buf = FloatArray(1); var pos = 0; var feedback = 0f; var decay = 0f
            fun make(size: Int, fb: Float, dc: Float) {
                buf = FloatArray(max(1, size)); pos = 0; feedback = fb; decay = dc
            }
            fun step(vIn: Float): Float {
                val v = vIn + feedback * buf[pos]
                val out = decay * buf[pos] - feedback * v
                buf[pos] = undenormal(v)
                pos = (pos + 1) % buf.size
                return out
            }
        }

        private class PAllpass2 {
            var buf1 = FloatArray(1); var buf2 = FloatArray(1)
            var pos1 = 0; var pos2 = 0
            var fb1 = 0f; var fb2 = 0f; var dc1 = 0f; var dc2 = 0f
            fun make(s1: Int, s2: Int, f1: Float, f2: Float, d1: Float, d2: Float) {
                buf1 = FloatArray(max(1, s1)); buf2 = FloatArray(max(1, s2))
                pos1 = 0; pos2 = 0; fb1 = f1; fb2 = f2; dc1 = d1; dc2 = d2
            }
            fun step(vIn: Float): Float {
                var v = vIn + fb2 * buf2[pos2]
                val out = dc2 * buf2[pos2] - v * fb2
                v += fb1 * buf1[pos1]
                buf2[pos2] = undenormal(dc1 * buf1[pos1] - v * fb1)
                buf1[pos1] = undenormal(v)
                pos1 = (pos1 + 1) % buf1.size
                pos2 = (pos2 + 1) % buf2.size
                return out
            }
            fun get1(offset: Int): Float = getFrom(buf1, pos1, offset)
            fun get2(offset: Int): Float = getFrom(buf2, pos2, offset)
        }

        private class PAllpass3 {
            var buf1 = FloatArray(1); var buf2 = FloatArray(1); var buf3 = FloatArray(1)
            var rpos1 = 0; var wpos1 = 0; var pos2 = 0; var pos3 = 0; var msize1 = 1
            var fb1 = 0f; var fb2 = 0f; var fb3 = 0f; var dc1 = 0f; var dc2 = 0f; var dc3 = 0f
            fun make(s1: Int, ms: Int, s2: Int, s3: Int, f1: Float, f2: Float, f3: Float, d1: Float, d2: Float, d3: Float) {
                val sz1 = max(1, s1)
                val m = ms.coerceIn(1, sz1)
                val total = sz1 + m
                rpos1 = (m * 2) % total
                wpos1 = 0; pos2 = 0; pos3 = 0; msize1 = m
                buf1 = FloatArray(total); buf2 = FloatArray(max(1, s2)); buf3 = FloatArray(max(1, s3))
                fb1 = f1; fb2 = f2; fb3 = f3; dc1 = d1; dc2 = d2; dc3 = d3
            }
            fun step(vIn: Float, modIn: Float): Float {
                val size1 = buf1.size
                val mod = (modIn + 1f) * msize1
                val floorMod = floor(mod)
                val frac = mod - floorMod
                var r1 = rpos1 - floorMod.toInt()
                if (r1 < 0) r1 += size1
                var r2 = r1 - 1
                if (r2 < 0) r2 += size1
                var v = vIn + fb3 * buf3[pos3]
                val out = dc3 * buf3[pos3] - fb3 * v
                v += fb2 * buf2[pos2]
                buf3[pos3] = undenormal(dc2 * buf2[pos2] - fb2 * v)
                val tmp = buf1[r2] * frac + buf1[r1] * (1f - frac)
                v += fb1 * tmp
                buf2[pos2] = undenormal(dc1 * tmp - fb1 * v)
                buf1[wpos1] = undenormal(v)
                wpos1 = (wpos1 + 1) % size1
                rpos1 = (rpos1 + 1) % size1
                pos2 = (pos2 + 1) % buf2.size
                pos3 = (pos3 + 1) % buf3.size
                return out
            }
            fun get1(offset: Int): Float = getFrom(buf1, rpos1, offset)
            fun get2(offset: Int): Float = getFrom(buf2, pos2, offset)
            fun get3(offset: Int): Float = getFrom(buf3, pos3, offset)
        }

        private class PAllpassM {
            var buf = FloatArray(1)
            var rpos = 0; var wpos = 0; var msize = 1
            var feedback = 0f; var decay = 0f; var z1 = 0f
            fun make(sizeIn: Int, msIn: Int, fb: Float, dc: Float) {
                val size = max(1, sizeIn)
                val ms = msIn.coerceIn(1, size)
                val total = size + ms
                rpos = (ms * 2) % total
                wpos = 0; msize = ms; feedback = fb; decay = dc; z1 = 0f
                buf = FloatArray(total)
            }
            fun step(vIn: Float, modIn: Float, fbmod: Float): Float {
                val size = buf.size
                val mfb = feedback + fbmod
                val mod = (modIn + 1f) * msize
                val floorMod = floor(mod)
                val frac = 1f - mod + floorMod
                var r1 = rpos - floorMod.toInt()
                if (r1 < 0) r1 += size
                var r2 = r1 - 1
                if (r2 < 0) r2 += size
                z1 = undenormal(buf[r2] + frac * (buf[r1] - z1))
                rpos = (rpos + 1) % size
                buf[wpos] = undenormal(vIn + z1 * mfb)
                val out = decay * z1 - buf[wpos] * mfb
                wpos = (wpos + 1) % size
                return out
            }
        }

        private class PComb {
            var buf = FloatArray(1); var pos = 0
            fun make(size: Int) { buf = FloatArray(max(1, size)); pos = 0 }
            fun copyFrom(o: PComb) { buf = FloatArray(o.buf.size); pos = 0 }
            fun step(vIn: Float, feedback: Float): Float {
                val v = buf[pos] * feedback + vIn
                buf[pos] = undenormal(v)
                pos = (pos + 1) % buf.size
                return v
            }
        }

        private val early = Early()
        private val osL = Oversample()
        private val osR = Oversample()
        private val dcL = DcCut()
        private val dcR = DcCut()
        private val noise = FractalNoise()
        private val lfo1 = Osc()
        private val lfo2 = Osc()
        private val lfo1Lpf = PIir1()
        private val lfo2Lpf = PIir1()
        private val diffL = Array(10) { PAllpassM() }
        private val diffR = Array(10) { PAllpassM() }
        private val crossL = Array(4) { PAllpass() }
        private val crossR = Array(4) { PAllpass() }
        private val clpfL = PIir1()
        private val clpfR = PIir1()
        private val cdelayL = PDelay()
        private val cdelayR = PDelay()
        private val bassApL = PBq()
        private val bassApR = PBq()
        private val bassLpL = PBq()
        private val bassLpR = PBq()
        private val dampLpL = PIir1()
        private val dampLpR = PIir1()
        private val dampAp1L = PAllpassM()
        private val dampAp1R = PAllpassM()
        private val dampAp2L = PAllpassM()
        private val dampAp2R = PAllpassM()
        private val dampDL = PDelay()
        private val dampDR = PDelay()
        private val cbassD1L = PDelay()
        private val cbassD1R = PDelay()
        private val cbassD2L = PDelay()
        private val cbassD2R = PDelay()
        private val cbassAp1L = PAllpass2()
        private val cbassAp1R = PAllpass2()
        private val cbassAp2L = PAllpass3()
        private val cbassAp2R = PAllpass3()
        private val combL = PComb()
        private val combR = PComb()
        private val lastLpfL = PBq()
        private val lastLpfR = PBq()
        private val lastDelayL = PDelay()
        private val lastDelayR = PDelay()
        private val inDelayL = PDelay()
        private val inDelayR = PDelay()
        private val outco = IntArray(32)
        private val osBufL = FloatArray(2)
        private val osBufR = FloatArray(2)

        private var loopDecay = 0f
        private var wet1 = 0f
        private var wet2 = 0f
        private var wander = 0f
        private var bassB = 0f
        private var erToLate = 0f
        private var erWet = 0f
        private var dry = 0f

        override fun prepare(rate: Double, maxBlock: Int) {
            this.rate = rate.toInt()
            configure(this.rate, settings)
            configured = true
        }

        override fun reset() {
            configure(rate, settings)
        }

        override fun update(values: FloatArray) {
            val s = ProgenitorSettings(
                oversample = values[0].toInt() + 1,
                erToLate = values[1] / 100f,
                erWetDb = values[2],
                dryDb = values[3],
                erFactor = values[4],
                erWidth = values[5],
                width = values[6],
                wetDb = values[7],
                wander = values[8],
                bassBoost = values[9],
                spin = values[10],
                inputLpf = values[11],
                bassLpf = values[12],
                dampLpf = values[13],
                outputLpf = values[14],
                rt60 = values[15],
                delay = values[16] / 1000f,
            )
            val reshape = !configured ||
                s.oversample != settings.oversample ||
                s.erFactor != settings.erFactor ||
                s.delay != settings.delay
            settings = s
            if (reshape) configure(rate, s) else retune(rate, s)
            configured = true
        }

        private fun configure(rate: Int, s: ProgenitorSettings) {
            erToLate = s.erToLate
            erWet = dbToGain(s.erWetDb)
            dry = dbToGain(s.dryDb)
            val wet = dbToGain(s.wetDb)
            wet1 = wet * (s.width * 0.5f + 0.5f)
            wet2 = wet * ((1f - s.width) * 0.5f)
            wander = s.wander
            bassB = s.bassBoost
            early.make(rate, s.erFactor, s.erWidth)
            osL.make(s.oversample)
            osR.copyFrom(osL)
            val osRate = rate * osL.factor
            dcL.make(osRate, 5f)
            dcR.copyFrom(dcL)
            noise.make()
            lfo1.make(osRate, s.spin)
            lfo1Lpf.lpf(osRate, 20f)
            lfo2.make(osRate, sqrt(max(0f, 100f - (10f - s.spin) * (10f - s.spin))) * 0.5f)
            lfo2Lpf.lpf(osRate, 12f)
            val f = max(1, osRate / 34125)
            var msize = nextPrime(max(1, 10 * osRate / 34125))
            for (i in 0 until 10) {
                diffL[i].make(nextPrime(DiffLc[i] * f), msize, -0.78f, 1f)
                diffR[i].make(nextPrime(DiffRc[i] * f), msize, -0.78f, 1f)
            }
            for (i in 0 until 4) {
                crossL[i].make(nextPrime(CrossLc[i] * f), 0.78f, 1f)
                crossR[i].make(nextPrime(CrossRc[i] * f), 0.78f, 1f)
            }
            clpfL.lpf(osRate, s.inputLpf); clpfR.copyFrom(clpfL)
            cdelayL.make(nextPrime(1572 * f)); cdelayR.make(nextPrime(16 * f))
            dampDL.make(nextPrime(2 * f)); dampDR.make(nextPrime(f))
            cbassD1L.make(nextPrime(1055 * f)); cbassD1R.make(nextPrime(1460 * f))
            cbassD2L.make(nextPrime(344 * f)); cbassD2R.make(nextPrime(500 * f))
            bassApL.apf(osRate, 150f, 4f); bassApR.copyFrom(bassApL)
            bassLpL.lpf(osRate, s.bassLpf, 2f); bassLpR.copyFrom(bassLpL)
            dampLpL.lpf(osRate, s.dampLpf); dampLpR.copyFrom(dampLpL)
            val rt60 = max(0.05f, s.rt60).toDouble()
            val decay0 = 10.0.pow(log10(0.237) / rt60).toFloat()
            val decay1 = 10.0.pow(log10(0.938) / rt60).toFloat()
            val decay2 = 10.0.pow(log10(0.844) / rt60).toFloat()
            val decay3 = 10.0.pow(log10(0.906) / rt60).toFloat()
            loopDecay = decay0
            msize = nextPrime(32 * f)
            dampAp1L.make(nextPrime(239 * f), msize, 0.375f, decay2)
            dampAp1R.make(nextPrime(205 * f), msize, 0.375f, decay2)
            dampAp2L.make(nextPrime(392 * f), msize, 0.312f, decay3)
            dampAp2R.make(nextPrime(329 * f), msize, 0.312f, decay3)
            cbassAp1L.make(nextPrime(1944 * f), nextPrime(612 * f), 0.250f, 0.406f, decay1, decay2)
            cbassAp1R.make(nextPrime(2032 * f), nextPrime(368 * f), 0.250f, 0.406f, decay1, decay2)
            cbassAp2L.make(nextPrime(1212 * f), nextPrime(121 * f), nextPrime(816 * f), nextPrime(1264 * f), 0.250f, 0.250f, 0.406f, decay1, decay1, decay2)
            cbassAp2R.make(nextPrime(1452 * f), nextPrime(5 * f), nextPrime(688 * f), nextPrime(1340 * f), 0.250f, 0.250f, 0.406f, decay1, decay1, decay2)
            for (i in 0 until 32) outco[i] = OutcoBase[i] * f
            combL.make(nextPrime(22 * osRate / 1000))
            combR.copyFrom(combL)
            lastLpfL.lpf(osRate, s.outputLpf, 1f); lastLpfR.copyFrom(lastLpfL)
            val delaySamples = (osRate * s.delay).toInt()
            if (delaySamples >= 0) {
                inDelayL.make(0); inDelayR.make(0)
                lastDelayL.make(delaySamples); lastDelayR.make(delaySamples)
            } else {
                inDelayL.make(-delaySamples); inDelayR.make(-delaySamples)
                lastDelayL.make(0); lastDelayR.make(0)
            }
        }

        private fun retune(rate: Int, s: ProgenitorSettings) {
            erToLate = s.erToLate
            erWet = dbToGain(s.erWetDb)
            dry = dbToGain(s.dryDb)
            val wet = dbToGain(s.wetDb)
            wet1 = wet * (s.width * 0.5f + 0.5f)
            wet2 = wet * ((1f - s.width) * 0.5f)
            wander = s.wander
            bassB = s.bassBoost
            early.wet1 = s.erWidth * 0.5f + 0.5f
            early.wet2 = (1f - s.erWidth) * 0.5f
            val osRate = rate * osL.factor
            lfo1.retune(osRate, s.spin)
            lfo2.retune(osRate, sqrt(max(0f, 100f - (10f - s.spin) * (10f - s.spin))) * 0.5f)
            clpfL.retuneLpf(osRate, s.inputLpf); clpfR.retuneLpf(osRate, s.inputLpf)
            bassLpL.retuneLpf(osRate, s.bassLpf, 2f); bassLpR.retuneLpf(osRate, s.bassLpf, 2f)
            dampLpL.retuneLpf(osRate, s.dampLpf); dampLpR.retuneLpf(osRate, s.dampLpf)
            lastLpfL.retuneLpf(osRate, s.outputLpf, 1f); lastLpfR.retuneLpf(osRate, s.outputLpf, 1f)
            val rt60 = max(0.05f, s.rt60).toDouble()
            val decay1 = 10.0.pow(log10(0.938) / rt60).toFloat()
            val decay2 = 10.0.pow(log10(0.844) / rt60).toFloat()
            val decay3 = 10.0.pow(log10(0.906) / rt60).toFloat()
            loopDecay = 10.0.pow(log10(0.237) / rt60).toFloat()
            dampAp1L.decay = decay2; dampAp1R.decay = decay2
            dampAp2L.decay = decay3; dampAp2R.decay = decay3
            cbassAp1L.dc1 = decay1; cbassAp1L.dc2 = decay2
            cbassAp1R.dc1 = decay1; cbassAp1R.dc2 = decay2
            cbassAp2L.dc1 = decay1; cbassAp2L.dc2 = decay1; cbassAp2L.dc3 = decay2
            cbassAp2R.dc1 = decay1; cbassAp2R.dc2 = decay1; cbassAp2R.dc3 = decay2
        }

        override fun process(left: FloatArray, right: FloatArray, frames: Int) {
            val modNoise1 = 0.09f
            val modNoise2 = 0.06f
            val crossfeed = 0.4f
            for (n in 0 until frames) {
                val inL = left[n]
                val inR = right[n]
                early.step(inL, inR)
                val erL = early.outL
                val erR = early.outR
                osL.stepUp(erL * erToLate + inL, osBufL)
                osR.stepUp(erR * erToLate + inR, osBufR)
                for (k in 0 until osL.factor) {
                    var outL = dcL.step(osBufL[k])
                    var outR = dcR.step(osBufR[k])
                    var mnoise = noise.step()
                    var lfo = (lfo1.step() + modNoise1 * mnoise) * wander
                    lfo = lfo1Lpf.step(lfo)
                    mnoise *= modNoise2
                    var s = -1f
                    for (i in 0 until 10) {
                        outL = diffL[i].step(outL, lfo * s, mnoise)
                        outR = diffR[i].step(outR, lfo, mnoise * s)
                        s = -s
                    }
                    var crossLVal = outL
                    var crossRVal = outR
                    for (i in 0 until 4) {
                        crossLVal = crossL[i].step(crossLVal)
                        crossRVal = crossR[i].step(crossRVal)
                    }
                    outL = clpfL.step(outL + crossfeed * crossRVal)
                    outR = clpfR.step(outR + crossfeed * crossLVal)
                    crossLVal = cdelayL.last()
                    crossRVal = cdelayR.last()
                    outL += loopDecay * (crossRVal + bassB * bassLpL.step(bassApL.step(crossRVal)))
                    outR += loopDecay * (crossLVal + bassB * bassLpR.step(bassApR.step(crossLVal)))
                    outL = dampAp2L.step(dampDL.step(dampAp1L.step(dampLpL.step(outL), lfo, mnoise)), -lfo, -mnoise)
                    outR = dampAp2R.step(dampDR.step(dampAp1R.step(dampLpR.step(outR), -lfo, -mnoise)), lfo, mnoise)
                    cdelayL.step(cbassAp2L.step(cbassD2L.step(cbassAp1L.step(cbassD1L.step(outL))), lfo))
                    cdelayR.step(cbassAp2R.step(cbassD2R.step(cbassAp1R.step(cbassD1R.step(outR))), -lfo))

                    val d1 = cbassD1L.get(outco[0])
                    val d2 = cbassD2L.get(outco[1]) - cbassD2R.get(outco[2]) + cbassD2L.get(outco[3]) -
                        cdelayR.get(outco[4]) - cbassD1R.get(outco[5]) - cbassD2R.get(outco[6])
                    val d3 = cdelayL.get(outco[7]) + cbassAp1L.get1(outco[8]) + cbassAp1L.get2(outco[9]) -
                        cbassAp1R.get2(outco[10]) + cbassAp2L.get1(outco[11]) + cbassAp2L.get2(outco[12]) +
                        cbassAp2L.get3(outco[13]) - cbassAp2R.get2(outco[14])
                    val d4 = cdelayL.get(outco[15])
                    val b1 = cbassD1R.get(outco[16])
                    val b2 = cbassD2R.get(outco[17]) - cbassD2L.get(outco[18]) + cbassD2R.get(outco[19]) -
                        cdelayL.get(outco[20]) - cbassD1L.get(outco[21]) - cbassD2L.get(outco[22])
                    val b3 = cdelayR.get(outco[23]) + cbassAp1R.get1(outco[24]) + cbassAp1R.get2(outco[25]) -
                        cbassAp1L.get2(outco[26]) + cbassAp2R.get1(outco[27]) + cbassAp2R.get2(outco[28]) +
                        cbassAp2R.get3(outco[29]) - cbassAp2L.get2(outco[30])
                    val b4 = cdelayR.get(outco[31])

                    val d = d1 * 0.469f + d2 * 0.219f + d3 * 0.064f + d4 * 0.045f
                    val b = b1 * 0.469f + b2 * 0.219f + b3 * 0.064f + b4 * 0.045f
                    val lfo2Val = lfo2Lpf.step(lfo2.step() * wander)
                    outL = combL.step(d, lfo2Val)
                    outR = combR.step(b, -lfo2Val)
                    outL = lastDelayL.step(lastLpfL.step(outL))
                    outR = lastDelayR.step(lastLpfR.step(outR))
                    osBufL[k] = outL * wet1 + outR * wet2 + inDelayL.step(osBufL[k]) * dry
                    osBufR[k] = outR * wet1 + outL * wet2 + inDelayR.step(osBufR[k]) * dry
                }
                left[n] = osL.stepDown(osBufL) + erL * erWet + inL * dry
                right[n] = osR.stepDown(osBufR) + erR * erWet + inR * dry
            }
        }

        companion object {
            private val DiffLc = intArrayOf(617, 535, 434, 347, 218, 162, 144, 122, 109, 74)
            private val DiffRc = intArrayOf(603, 547, 416, 364, 236, 162, 140, 131, 111, 79)
            private val CrossLc = intArrayOf(430, 341, 264, 174)
            private val CrossRc = intArrayOf(447, 324, 247, 191)
            private val OutcoBase = intArrayOf(1, 40, 192, 276, 321, 110, 468, 1572, 121, 480, 103, 26, 780, 1200, 310, 780, 625, 468, 312, 24, 36, 790, 189, 8, 10, 359, 30, 10, 109, 1310, 800, 10)

            private fun getFrom(buf: FloatArray, pos: Int, offset: Int): Float {
                val size = buf.size
                if (offset > size) return buf[pos]
                val off = if (offset <= 0) 1 else offset
                var p = pos - off
                if (p < 0) p += size
                return buf[p]
            }
        }
    }

    private fun isPrime(v: Int): Boolean {
        if (v < 2) return false
        if (v <= 3) return true
        if (v % 2 == 0 || v % 3 == 0) return false
        var d = 5
        while (d * d <= v) {
            if (v % d == 0 || v % (d + 2) == 0) return false
            d += 6
        }
        return true
    }

    private fun nextPrime(v: Int): Int {
        var n = max(3, v)
        while (!isPrime(n)) n++
        return n
    }

    // -------------------------------------------------------------------------
    // ITU BS.1770-4 / EBU R128 Loudness Meter
    // -------------------------------------------------------------------------

    private class LoudnessMeter {
        private var rate = 48000
        private var channels = 2
        private var subBlock = 4800
        private val sb = DoubleArray(3)
        private val sa = DoubleArray(2)
        private val ha = DoubleArray(2)
        private val z = Array(MaxChannels) { DoubleArray(4) }
        private val weight = DoubleArray(MaxChannels)
        private val subs = DoubleArray(ShortSubs)
        private var subSum = 0.0
        private var subFrames = 0
        private var subFilled = 0
        private var subHead = 0
        private val gateCount = IntArray(HistBins)
        private val gateEnergy = DoubleArray(HistBins)
        private val rangeCount = IntArray(HistBins)
        private val tpCoeff = Array(TpPhases) { FloatArray(TpTaps) }
        private val tpHistory = Array(MaxChannels) { FloatArray(TpTaps) }
        private val tpHead = IntArray(MaxChannels)
        private var peak = 0f

        var momentary = None
        var shortTerm = None
        var integrated = None
        var range = None
        var truePeakDb = None

        fun configure(rate: Int, channels: Int) {
            this.rate = rate
            this.channels = channels.coerceIn(1, MaxChannels)
            buildKWeighting()
            buildTruePeak()
            subBlock = max(1, rate / 10)
            for (c in 0 until MaxChannels) {
                var w = 1.0
                if (this.channels >= 5) {
                    if (c == 3) w = 0.0
                    else if (c >= 4) w = 1.41
                }
                weight[c] = w
            }
            reset()
        }

        fun reset() {
            for (row in z) row.fill(0.0)
            subs.fill(0.0)
            gateCount.fill(0)
            gateEnergy.fill(0.0)
            rangeCount.fill(0)
            for (row in tpHistory) row.fill(0f)
            subSum = 0.0
            subFrames = 0
            subFilled = 0
            subHead = 0
            tpHead.fill(0)
            peak = 0f
            momentary = None
            shortTerm = None
            integrated = None
            range = None
            truePeakDb = None
        }

        fun process(planes: Array<FloatArray>, frames: Int) {
            for (f in 0 until frames) {
                var sum = 0.0
                for (c in 0 until channels) {
                    val x = planes[c][f]
                    truePeak(c, x)
                    if (weight[c] == 0.0) continue
                    val y = kWeight(c, x)
                    sum += weight[c] * y * y
                }
                subSum += sum
                if (++subFrames >= subBlock) closeSubBlock()
            }
            truePeakDb = if (peak > 1e-9f) (20.0 * log10(peak.toDouble())).toFloat() else None
        }

        private fun buildKWeighting() {
            val fs = rate.toDouble()
            run {
                val f0 = 1681.974450955533
                val gain = 3.999843853973347
                val q = 0.7071752369554196
                val k = tan(PI * f0 / fs)
                val vh = 10.0.pow(gain / 20.0)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1.0 + k / q + k * k
                sb[0] = (vh + vb * k / q + k * k) / a0
                sb[1] = 2.0 * (k * k - vh) / a0
                sb[2] = (vh - vb * k / q + k * k) / a0
                sa[0] = 2.0 * (k * k - 1.0) / a0
                sa[1] = (1.0 - k / q + k * k) / a0
            }
            run {
                val f0 = 38.13547087602444
                val q = 0.5003270373238773
                val k = tan(PI * f0 / fs)
                val a0 = 1.0 + k / q + k * k
                ha[0] = 2.0 * (k * k - 1.0) / a0
                ha[1] = (1.0 - k / q + k * k) / a0
            }
        }

        private fun kWeight(c: Int, x: Float): Double {
            val zc = z[c]
            val xd = x.toDouble()
            val y1 = sb[0] * xd + zc[0]
            zc[0] = sb[1] * xd - sa[0] * y1 + zc[1]
            zc[1] = sb[2] * xd - sa[1] * y1
            val y2 = y1 + zc[2]
            zc[2] = -2.0 * y1 - ha[0] * y2 + zc[3]
            zc[3] = y1 - ha[1] * y2
            return y2
        }

        private fun buildTruePeak() {
            val taps = TpTaps * TpPhases
            for (i in 0 until taps) {
                val n = i - (taps - 1) / 2.0
                val x = n / TpPhases
                val sinc = if (abs(x) < 1e-9) 1.0 else sin(PI * x) / (PI * x)
                val window = 0.5 - 0.5 * cos(2.0 * PI * (i + 0.5) / taps)
                tpCoeff[i % TpPhases][i / TpPhases] = (sinc * window).toFloat()
            }
        }

        private fun truePeak(c: Int, x: Float) {
            val h = tpHistory[c]
            var head = tpHead[c]
            h[head] = x
            head = (head + 1) % TpTaps
            tpHead[c] = head
            for (p in 0 until TpPhases) {
                var acc = 0f
                val cp = tpCoeff[p]
                for (t in 0 until TpTaps) {
                    acc += cp[t] * h[(head + TpTaps - 1 - t) % TpTaps]
                }
                val a = abs(acc)
                if (a > peak) peak = a
            }
        }

        private fun closeSubBlock() {
            if (!subSum.isFinite()) subSum = 0.0
            for (c in 0 until channels) {
                val zc = z[c]
                for (k in 0 until 4) {
                    if (!zc[k].isFinite() || abs(zc[k]) < 1e-30) zc[k] = 0.0
                }
            }
            subs[subHead] = subSum / subFrames
            subHead = (subHead + 1) % ShortSubs
            if (subFilled < ShortSubs) subFilled++
            subSum = 0.0
            subFrames = 0

            if (subFilled >= MomentarySubs) {
                val m = meanOfLast(MomentarySubs)
                momentary = lufsOf(m)
                val bin = binOf(momentary)
                if (bin >= 0) {
                    gateCount[bin]++
                    gateEnergy[bin] += m
                }
                integrated = computeIntegrated()
            }
            if (subFilled >= ShortSubs) {
                val s = meanOfLast(ShortSubs)
                shortTerm = lufsOf(s)
                val bin = binOf(shortTerm)
                if (bin >= 0) rangeCount[bin]++
                range = computeRange()
            }
        }

        private fun meanOfLast(count: Int): Double {
            var sum = 0.0
            for (i in 1..count) sum += subs[(subHead - i + ShortSubs) % ShortSubs]
            return sum / count
        }

        private fun computeIntegrated(): Float {
            var energy = 0.0
            var count = 0L
            for (b in 0 until HistBins) {
                energy += gateEnergy[b]
                count += gateCount[b]
            }
            if (count == 0L) return None
            val relative = lufsOf(energy / count) - 10f
            val from = max(0, binOf(relative))
            energy = 0.0
            count = 0L
            for (b in from until HistBins) {
                energy += gateEnergy[b]
                count += gateCount[b]
            }
            return if (count == 0L) None else lufsOf(energy / count)
        }

        private fun computeRange(): Float {
            var energy = 0.0
            var count = 0L
            for (b in 0 until HistBins) {
                val c = rangeCount[b]
                if (c == 0) continue
                val lufs = HistLow + (b + 0.5f) * HistStep
                energy += c * 10.0.pow((lufs + 0.691) / 10.0)
                count += c
            }
            if (count == 0L) return None
            val from = max(0, binOf(lufsOf(energy / count) - 20f))
            var total = 0L
            for (b in from until HistBins) total += rangeCount[b]
            if (total == 0L) return None
            val lowRank = (total * 0.10).toLong()
            val highRank = (total * 0.95).toLong()
            var seen = 0L
            var low = None
            var high = None
            for (b in from until HistBins) {
                seen += rangeCount[b]
                if (low == None && seen > lowRank) low = HistLow + b * HistStep
                if (high == None && seen > highRank) {
                    high = HistLow + b * HistStep
                    break
                }
            }
            return if (low == None || high == None) None else high - low
        }

        companion object {
            const val None = -200f
            private const val MomentarySubs = 4
            private const val ShortSubs = 30
            private const val HistLow = -70f
            private const val HistStep = 0.1f
            private const val HistBins = 800
            private const val TpTaps = 12
            private const val TpPhases = 4

            private fun lufsOf(meanSquare: Double): Float {
                if (meanSquare <= 1e-20) return None
                return (-0.691 + 10.0 * log10(meanSquare)).toFloat()
            }

            private fun binOf(lufs: Float): Int {
                val bin = ((lufs - HistLow) / HistStep).toInt()
                return if (bin < 0) -1 else if (bin >= HistBins) HistBins - 1 else bin
            }
        }
    }

    // -------------------------------------------------------------------------
    // Liveprog EEL2 Compiler & Runtime Evaluator (Pure-Kotlin JVM)
    // -------------------------------------------------------------------------

    private class ScriptReport {
        val lock = Any()
        var console = StringBuilder()
        var problem: String = ""
        val paused = AtomicBoolean(false)

        fun print(text: String) {
            synchronized(lock) {
                console.append(text)
                if (console.length > 16 * 1024) {
                    console.delete(0, console.length - 8 * 1024)
                }
            }
        }

        fun takeConsole(): String = synchronized(lock) {
            val s = console.toString()
            console.setLength(0)
            s
        }
    }

    private data class ScriptParts(
        val init: String,
        val sample: String,
        val slider: String,
        val block: String,
        val initLine: Int,
        val sampleLine: Int,
        val sliderLine: Int,
        val blockLine: Int,
    )

    private object LiveprogCompiler {
        private class CompileError(val msg: String) : RuntimeException(msg)

        private enum class TokType {
            Num, Ident, Str,
            Plus, Minus, Star, Slash, Percent, Caret,
            Assign, PlusAssign, MinusAssign, StarAssign, SlashAssign, PercentAssign,
            CaretAssign, AndAssign, OrAssign,
            Eq, Ne, Lt, Le, Gt, Ge,
            AndAnd, OrOr, Amp, Pipe, Bang, Tilde,
            Question, Colon, Semi, Comma,
            LParen, RParen,
            Eof,
        }

        private data class Token(val type: TokType, val text: String, val num: Double = 0.0, val line: Int = 1)

        private sealed interface Expr
        private data class NumExpr(val v: Double) : Expr
        private data class VarExpr(val idx: Int) : Expr
        private data class AssignExpr(val idx: Int, val op: TokType, val rhs: Expr) : Expr
        private data class UnaryExpr(val op: TokType, val rhs: Expr) : Expr
        private data class BinExpr(val op: TokType, val lhs: Expr, val rhs: Expr) : Expr
        private data class TernaryExpr(val cond: Expr, val t: Expr, val f: Expr) : Expr
        private data class CallExpr(val name: String, val args: List<Expr>, val strArg: String? = null) : Expr
        private data class WhileExpr(val cond: Expr, val body: Expr) : Expr
        private data class LoopExpr(val count: Expr, val body: Expr) : Expr
        private data class SeqExpr(val stmts: List<Expr>) : Expr

        private data class UserFn(val params: List<String>, val locals: List<String>, val body: Expr)

        private class VmState(val report: ScriptReport?) {
            private val varNames = HashMap<String, Int>()
            private val vars = ArrayList<Double>(64)
            val userFns = HashMap<String, UserFn>()
            val rng = java.util.Random(0x1337L)

            fun regVar(name: String): Int {
                val key = name.lowercase()
                return varNames.getOrPut(key) {
                    val idx = vars.size
                    vars.add(0.0)
                    idx
                }
            }

            fun get(idx: Int): Double = vars[idx]
            fun set(idx: Int, v: Double) {
                vars[idx] = v
            }
        }

        fun split(text: String): ScriptParts {
            val init = StringBuilder()
            val sample = StringBuilder()
            val slider = StringBuilder()
            val block = StringBuilder()
            var current: StringBuilder? = null
            var initLine = 0
            var sampleLine = 0
            var sliderLine = 0
            var blockLine = 0
            var lineNum = 0
            for (raw in text.lineSequence()) {
                lineNum++
                val trimmed = raw.trimStart()
                if (trimmed.startsWith("@")) {
                    val name = trimmed.substringBefore(' ').substringBefore('\t').trimEnd()
                    when (name) {
                        "@init" -> { current = init; initLine = lineNum }
                        "@sample" -> { current = sample; sampleLine = lineNum }
                        "@slider" -> { current = slider; sliderLine = lineNum }
                        "@block" -> { current = block; blockLine = lineNum }
                        else -> current = null
                    }
                } else {
                    current?.append(raw)?.append('\n')
                }
            }
            return ScriptParts(
                init.toString(), sample.toString(), slider.toString(), block.toString(),
                initLine, sampleLine, sliderLine, blockLine,
            )
        }

        private fun withValues(init: String, vars: List<String>, values: FloatArray): String {
            var res = init
            for (i in 0 until min(vars.size, values.size)) {
                val name = vars[i]
                if (name.isEmpty()) continue
                val regex = Regex("(^|[^A-Za-z0-9_.])" + Regex.escape(name) + "\\s*=\\s*-?[0-9]+(\\.[0-9]*)?\\s*;")
                val v = values[i].toDouble().toString()
                res = regex.find(res)?.let { m ->
                    res.replaceRange(m.range, "${m.groupValues[1]}$name = $v;")
                } ?: res
            }
            return res
        }

        fun checkScript(source: String): String {
            return try {
                compileInternal(source, emptyList(), FloatArray(0), 48000.0, null)
                ""
            } catch (e: CompileError) {
                e.msg
            } catch (t: Throwable) {
                t.message ?: "Unsupported EEL2 opcode"
            }
        }

        fun compile(
            source: String,
            vars: List<String>,
            values: FloatArray,
            rate: Double,
            report: ScriptReport?,
        ): Result<LiveprogRuntime> {
            return try {
                Result.success(compileInternal(source, vars, values, rate, report))
            } catch (e: CompileError) {
                Result.failure(IllegalArgumentException(e.msg))
            } catch (t: Throwable) {
                Result.failure(IllegalArgumentException(t.message ?: "Unsupported EEL2 opcode"))
            }
        }

        private fun compileInternal(
            source: String,
            vars: List<String>,
            values: FloatArray,
            rate: Double,
            report: ScriptReport?,
        ): LiveprogRuntime {
            val parts = split(source)
            if (parts.sample.isBlank()) throw CompileError("missing_sample")

            val vm = VmState(report)
            val srateIdx = vm.regVar("srate")
            val spl0Idx = vm.regVar("spl0")
            val spl1Idx = vm.regVar("spl1")
            val samplesblockIdx = vm.regVar("samplesblock")
            val numChIdx = vm.regVar("num_ch")
            vm.set(srateIdx, rate)
            vm.set(numChIdx, 2.0)

            val varIndices = IntArray(vars.size) { i ->
                if (vars[i].isBlank()) -1 else vm.regVar(vars[i]).also { idx ->
                    if (i < values.size) vm.set(idx, values[i].toDouble())
                }
            }

            val initText = withValues(parts.init, vars, values)
            val initExpr = if (initText.isNotBlank()) parseSection(initText, parts.initLine, vm, allowFunctions = true) else null
            val sampleExpr = parseSection(parts.sample, parts.sampleLine, vm, allowFunctions = false)
            val sliderExpr = if (parts.slider.isNotBlank()) parseSection(parts.slider, parts.sliderLine, vm, allowFunctions = false) else null
            val blockExpr = if (parts.block.isNotBlank()) parseSection(parts.block, parts.blockLine, vm, allowFunctions = false) else null

            val runtime = LiveprogRuntime(
                vm = vm,
                initExpr = initExpr,
                sampleExpr = sampleExpr,
                sliderExpr = sliderExpr,
                blockExpr = blockExpr,
                srateIdx = srateIdx,
                spl0Idx = spl0Idx,
                spl1Idx = spl1Idx,
                samplesblockIdx = samplesblockIdx,
                varIndices = varIndices,
                report = report,
                rate = rate,
            )
            runtime.runInitAndSlider(values)
            return runtime
        }

        private fun tokenize(code: String, startLine: Int): List<Token> {
            val tokens = ArrayList<Token>()
            var i = 0
            var line = max(1, startLine)
            val n = code.length
            while (i < n) {
                val c = code[i]
                when {
                    c == '\n' -> { line++; i++ }
                    c.isWhitespace() -> i++
                    c == '/' && i + 1 < n && code[i + 1] == '/' -> {
                        while (i < n && code[i] != '\n') i++
                    }
                    c == '/' && i + 1 < n && code[i + 1] == '*' -> {
                        i += 2
                        while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) {
                            if (code[i] == '\n') line++
                            i++
                        }
                        if (i + 1 < n) i += 2 else throw CompileError("compile: unterminated comment at line $line")
                    }
                    c == '[' || c == ']' -> throw CompileError("Unsupported EEL2 opcode: memory indexing '[]' at line $line")
                    c == '"' -> {
                        i++
                        val sb = StringBuilder()
                        while (i < n && code[i] != '"') {
                            if (code[i] == '\\' && i + 1 < n) {
                                i++
                                when (code[i]) {
                                    'n' -> sb.append('\n')
                                    't' -> sb.append('\t')
                                    else -> sb.append(code[i])
                                }
                            } else {
                                if (code[i] == '\n') line++
                                sb.append(code[i])
                            }
                            i++
                        }
                        if (i >= n) throw CompileError("compile: unterminated string at line $line")
                        i++
                        tokens += Token(TokType.Str, sb.toString(), line = line)
                    }
                    c == '$' -> {
                        val start = i++
                        while (i < n && (code[i].isLetterOrDigit() || code[i] == '_' || code[i] == '\'')) i++
                        val lit = code.substring(start, i)
                        val v = when (lit.lowercase()) {
                            "\$pi" -> PI
                            "\$e" -> kotlin.math.E
                            "\$phi" -> 1.618033988749895
                            else -> throw CompileError("Unsupported EEL2 opcode: $lit at line $line")
                        }
                        tokens += Token(TokType.Num, lit, v, line)
                    }
                    c.isDigit() || (c == '.' && i + 1 < n && code[i + 1].isDigit()) -> {
                        val start = i
                        if (c == '0' && i + 1 < n && (code[i + 1] == 'x' || code[i + 1] == 'X')) {
                            i += 2
                            while (i < n && (code[i].isDigit() || code[i] in 'a'..'f' || code[i] in 'A'..'F')) i++
                            val hex = code.substring(start + 2, i)
                            val v = hex.toLongOrNull(16)?.toDouble() ?: throw CompileError("compile: bad hex '$hex' at line $line")
                            tokens += Token(TokType.Num, code.substring(start, i), v, line)
                        } else {
                            while (i < n && (code[i].isDigit() || code[i] == '.')) i++
                            if (i < n && (code[i] == 'e' || code[i] == 'E')) {
                                i++
                                if (i < n && (code[i] == '+' || code[i] == '-')) i++
                                while (i < n && code[i].isDigit()) i++
                            }
                            val s = code.substring(start, i)
                            val v = s.toDoubleOrNull() ?: throw CompileError("compile: bad number '$s' at line $line")
                            tokens += Token(TokType.Num, s, v, line)
                        }
                    }
                    c.isLetter() || c == '_' -> {
                        val start = i
                        while (i < n && (code[i].isLetterOrDigit() || code[i] == '_' || code[i] == '.')) i++
                        tokens += Token(TokType.Ident, code.substring(start, i), line = line)
                    }
                    else -> {
                        val two = if (i + 1 < n) code.substring(i, i + 2) else ""
                        val tt = when (two) {
                            "+=" -> TokType.PlusAssign
                            "-=" -> TokType.MinusAssign
                            "*=" -> TokType.StarAssign
                            "/=" -> TokType.SlashAssign
                            "%=" -> TokType.PercentAssign
                            "^=" -> TokType.CaretAssign
                            "&=" -> TokType.AndAssign
                            "|=" -> TokType.OrAssign
                            "==" -> TokType.Eq
                            "!=" -> TokType.Ne
                            "<=" -> TokType.Le
                            ">=" -> TokType.Ge
                            "&&" -> TokType.AndAnd
                            "||" -> TokType.OrOr
                            else -> null
                        }
                        if (tt != null) {
                            tokens += Token(tt, two, line = line)
                            i += 2
                        } else {
                            val one = when (c) {
                                '+' -> TokType.Plus
                                '-' -> TokType.Minus
                                '*' -> TokType.Star
                                '/' -> TokType.Slash
                                '%' -> TokType.Percent
                                '^' -> TokType.Caret
                                '=' -> TokType.Assign
                                '<' -> TokType.Lt
                                '>' -> TokType.Gt
                                '&' -> TokType.Amp
                                '|' -> TokType.Pipe
                                '!' -> TokType.Bang
                                '~' -> TokType.Tilde
                                '?' -> TokType.Question
                                ':' -> TokType.Colon
                                ';' -> TokType.Semi
                                ',' -> TokType.Comma
                                '(' -> TokType.LParen
                                ')' -> TokType.RParen
                                else -> throw CompileError("Unsupported EEL2 opcode: '$c' at line $line")
                            }
                            tokens += Token(one, c.toString(), line = line)
                            i++
                        }
                    }
                }
            }
            tokens += Token(TokType.Eof, "", line = line)
            return tokens
        }

        private fun parseSection(code: String, startLine: Int, vm: VmState, allowFunctions: Boolean): Expr {
            val tokens = tokenize(code, startLine)
            val parser = Parser(tokens, vm, allowFunctions)
            return parser.parseProgram()
        }

        private class Parser(
            private val tokens: List<Token>,
            private val vm: VmState,
            private val allowFunctions: Boolean,
        ) {
            private var pos = 0

            private fun peek(): Token = tokens[pos]
            private fun next(): Token = tokens[pos++]
            private fun match(type: TokType): Boolean {
                if (peek().type == type) { pos++; return true }
                return false
            }
            private fun expect(type: TokType, msg: String): Token {
                val t = peek()
                if (t.type != type) throw CompileError("compile: expected $msg at line ${t.line}")
                pos++
                return t
            }

            fun parseProgram(): Expr {
                val stmts = ArrayList<Expr>()
                while (peek().type != TokType.Eof) {
                    while (match(TokType.Semi)) { /* empty */ }
                    if (peek().type == TokType.Eof) break
                    if (peek().type == TokType.Ident && peek().text.equals("function", ignoreCase = true)) {
                        if (!allowFunctions) throw CompileError("Unsupported EEL2 opcode: function outside @init at line ${peek().line}")
                        parseFunctionDef()
                    } else {
                        stmts += parseExpr()
                        while (match(TokType.Semi)) { /* consume trailing semicolons */ }
                    }
                }
                return if (stmts.size == 1) stmts[0] else SeqExpr(stmts)
            }

            private fun parseFunctionDef() {
                next() // 'function'
                val name = expect(TokType.Ident, "function name").text.lowercase()
                expect(TokType.LParen, "'('")
                val params = ArrayList<String>()
                if (peek().type != TokType.RParen) {
                    do {
                        params += expect(TokType.Ident, "parameter name").text.lowercase()
                    } while (match(TokType.Comma))
                }
                expect(TokType.RParen, "')'")
                val locals = ArrayList<String>()
                if (peek().type == TokType.Ident && peek().text.equals("local", ignoreCase = true)) {
                    next()
                    expect(TokType.LParen, "'('")
                    if (peek().type != TokType.RParen) {
                        do {
                            locals += expect(TokType.Ident, "local variable").text.lowercase()
                        } while (match(TokType.Comma))
                    }
                    expect(TokType.RParen, "')'")
                }
                expect(TokType.LParen, "function body '('")
                val body = parseBlockExpr()
                expect(TokType.RParen, "function body ')'")
                vm.userFns[name] = UserFn(params, locals, body)
            }

            private fun parseBlockExpr(): Expr {
                val stmts = ArrayList<Expr>()
                while (peek().type != TokType.RParen && peek().type != TokType.Eof) {
                    while (match(TokType.Semi)) { /* empty */ }
                    if (peek().type == TokType.RParen || peek().type == TokType.Eof) break
                    stmts += parseExpr()
                    while (match(TokType.Semi)) { /* consume */ }
                }
                return if (stmts.size == 1) stmts[0] else SeqExpr(stmts)
            }

            private fun parseExpr(): Expr = parseAssign()

            private fun parseAssign(): Expr {
                val lhs = parseTernary()
                val op = peek().type
                if (op == TokType.Assign || op == TokType.PlusAssign || op == TokType.MinusAssign ||
                    op == TokType.StarAssign || op == TokType.SlashAssign || op == TokType.PercentAssign ||
                    op == TokType.CaretAssign || op == TokType.AndAssign || op == TokType.OrAssign
                ) {
                    val tok = next()
                    if (lhs !is VarExpr) throw CompileError("compile: invalid assignment target at line ${tok.line}")
                    val rhs = parseAssign()
                    return AssignExpr(lhs.idx, op, rhs)
                }
                return lhs
            }

            private fun parseTernary(): Expr {
                val cond = parseOrOr()
                if (match(TokType.Question)) {
                    val t = parseExpr()
                    expect(TokType.Colon, "':'")
                    val f = parseTernary()
                    return TernaryExpr(cond, t, f)
                }
                return cond
            }

            private fun parseOrOr(): Expr {
                var e = parseAndAnd()
                while (match(TokType.OrOr)) e = BinExpr(TokType.OrOr, e, parseAndAnd())
                return e
            }

            private fun parseAndAnd(): Expr {
                var e = parseBitOr()
                while (match(TokType.AndAnd)) e = BinExpr(TokType.AndAnd, e, parseBitOr())
                return e
            }

            private fun parseBitOr(): Expr {
                var e = parseBitAnd()
                while (match(TokType.Pipe)) e = BinExpr(TokType.Pipe, e, parseBitAnd())
                return e
            }

            private fun parseBitAnd(): Expr {
                var e = parseEq()
                while (match(TokType.Amp)) e = BinExpr(TokType.Amp, e, parseEq())
                return e
            }

            private fun parseEq(): Expr {
                var e = parseCmp()
                while (peek().type == TokType.Eq || peek().type == TokType.Ne) {
                    val op = next().type
                    e = BinExpr(op, e, parseCmp())
                }
                return e
            }

            private fun parseCmp(): Expr {
                var e = parseAdd()
                while (peek().type == TokType.Lt || peek().type == TokType.Le || peek().type == TokType.Gt || peek().type == TokType.Ge) {
                    val op = next().type
                    e = BinExpr(op, e, parseAdd())
                }
                return e
            }

            private fun parseAdd(): Expr {
                var e = parseMul()
                while (peek().type == TokType.Plus || peek().type == TokType.Minus) {
                    val op = next().type
                    e = BinExpr(op, e, parseMul())
                }
                return e
            }

            private fun parseMul(): Expr {
                var e = parsePow()
                while (peek().type == TokType.Star || peek().type == TokType.Slash || peek().type == TokType.Percent) {
                    val op = next().type
                    e = BinExpr(op, e, parsePow())
                }
                return e
            }

            private fun parsePow(): Expr {
                val e = parseUnary()
                if (match(TokType.Caret)) return BinExpr(TokType.Caret, e, parsePow())
                return e
            }

            private fun parseUnary(): Expr {
                return when (peek().type) {
                    TokType.Plus -> { next(); parseUnary() }
                    TokType.Minus, TokType.Bang, TokType.Tilde -> {
                        val op = next().type
                        UnaryExpr(op, parseUnary())
                    }
                    else -> parsePrimary()
                }
            }

            private fun parsePrimary(): Expr {
                val t = peek()
                return when (t.type) {
                    TokType.Num -> { next(); NumExpr(t.num) }
                    TokType.LParen -> {
                        next()
                        val body = parseBlockExpr()
                        expect(TokType.RParen, "')'")
                        body
                    }
                    TokType.Ident -> {
                        next()
                        val name = t.text.lowercase()
                        if (match(TokType.LParen)) {
                            if (name == "while") {
                                val cond = parseExpr()
                                expect(TokType.RParen, "')'")
                                expect(TokType.LParen, "'('")
                                val body = parseBlockExpr()
                                expect(TokType.RParen, "')'")
                                return WhileExpr(cond, body)
                            }
                            if (name == "loop") {
                                val count = parseExpr()
                                expect(TokType.Comma, "','")
                                val body = parseBlockExpr()
                                expect(TokType.RParen, "')'")
                                return LoopExpr(count, body)
                            }
                            var strArg: String? = null
                            val args = ArrayList<Expr>()
                            if (peek().type != TokType.RParen) {
                                if (peek().type == TokType.Str) {
                                    strArg = next().text
                                    while (match(TokType.Comma)) args += parseExpr()
                                } else {
                                    do {
                                        args += parseExpr()
                                    } while (match(TokType.Comma))
                                }
                            }
                            expect(TokType.RParen, "')'")
                            if (name !in SupportedBuiltins && name !in vm.userFns) {
                                throw CompileError("Unsupported EEL2 opcode: $name() at line ${t.line}")
                            }
                            CallExpr(name, args, strArg)
                        } else {
                            VarExpr(vm.regVar(name))
                        }
                    }
                    else -> throw CompileError("compile: unexpected token '${t.text}' at line ${t.line}")
                }
            }

            companion object {
                private val SupportedBuiltins = setOf(
                    "sin", "cos", "tan", "asin", "acos", "atan", "atan2",
                    "sinh", "cosh", "tanh", "exp", "log", "log10", "pow",
                    "sqrt", "invsqrt", "abs", "sqr", "min", "max", "floor",
                    "ceil", "sign", "clamp", "rand", "printf",
                )
            }
        }

        private class LiveprogRuntime(
            private val vm: VmState,
            private val initExpr: Expr?,
            private val sampleExpr: Expr,
            private val sliderExpr: Expr?,
            private val blockExpr: Expr?,
            private val srateIdx: Int,
            private val spl0Idx: Int,
            private val spl1Idx: Int,
            private val samplesblockIdx: Int,
            private val varIndices: IntArray,
            private val report: ScriptReport?,
            private var rate: Double,
        ) : FxPlugin {
            private var badSamples = 0
            private var slowBlocks = 0

            fun runInitAndSlider(values: FloatArray) {
                if (initExpr != null) eval(initExpr)
                for (i in 0 until min(varIndices.size, values.size)) {
                    val idx = varIndices[i]
                    if (idx >= 0) vm.set(idx, values[i].toDouble())
                }
                if (sliderExpr != null) eval(sliderExpr)
            }

            override fun prepare(rate: Double, maxBlock: Int) {
                this.rate = rate
                vm.set(srateIdx, rate)
            }

            override fun reset() {}

            override fun update(values: FloatArray) {
                for (i in 0 until min(varIndices.size, values.size)) {
                    val idx = varIndices[i]
                    if (idx >= 0) vm.set(idx, values[i].toDouble())
                }
                if (sliderExpr != null) eval(sliderExpr)
            }

            override fun process(left: FloatArray, right: FloatArray, frames: Int) {
                if (report != null && report.paused.get()) return
                val began = System.nanoTime()
                if (blockExpr != null) {
                    vm.set(samplesblockIdx, frames.toDouble())
                    eval(blockExpr)
                }
                for (i in 0 until frames) {
                    vm.set(spl0Idx, left[i].toDouble())
                    vm.set(spl1Idx, right[i].toDouble())
                    eval(sampleExpr)
                    val l = vm.get(spl0Idx).toFloat()
                    val r = vm.get(spl1Idx).toFloat()
                    val good = l.isFinite() && r.isFinite()
                    left[i] = if (good) l else 0f
                    right[i] = if (good) r else 0f
                    if (!good) {
                        vm.set(spl0Idx, 0.0)
                        vm.set(spl1Idx, 0.0)
                        badSamples++
                    }
                }
                if (report == null) return
                if (badSamples > rate.toInt()) {
                    synchronized(report.lock) { report.problem = "bad_numbers" }
                    badSamples = 0
                }
                val spent = (System.nanoTime() - began) * 1e-9
                val budget = frames / rate
                slowBlocks = if (spent > budget * 0.6) slowBlocks + frames else 0
                if (slowBlocks > rate.toInt()) {
                    report.paused.set(true)
                    synchronized(report.lock) { report.problem = "too_slow" }
                }
            }

            private fun eval(e: Expr, locals: HashMap<String, Double>? = null): Double = when (e) {
                is NumExpr -> e.v
                is VarExpr -> vm.get(e.idx)
                is AssignExpr -> {
                    val rhs = eval(e.rhs, locals)
                    val cur = vm.get(e.idx)
                    val next = when (e.op) {
                        TokType.Assign -> rhs
                        TokType.PlusAssign -> cur + rhs
                        TokType.MinusAssign -> cur - rhs
                        TokType.StarAssign -> cur * rhs
                        TokType.SlashAssign -> if (rhs != 0.0) cur / rhs else 0.0
                        TokType.PercentAssign -> if (rhs != 0.0) cur % rhs else 0.0
                        TokType.CaretAssign -> cur.pow(rhs)
                        TokType.AndAssign -> (cur.toLong() and rhs.toLong()).toDouble()
                        TokType.OrAssign -> (cur.toLong() or rhs.toLong()).toDouble()
                        else -> rhs
                    }
                    vm.set(e.idx, next)
                    next
                }
                is UnaryExpr -> {
                    val v = eval(e.rhs, locals)
                    when (e.op) {
                        TokType.Minus -> -v
                        TokType.Bang -> if (v == 0.0) 1.0 else 0.0
                        TokType.Tilde -> v.toLong().inv().toDouble()
                        else -> v
                    }
                }
                is BinExpr -> when (e.op) {
                    TokType.AndAnd -> if (eval(e.lhs, locals) != 0.0 && eval(e.rhs, locals) != 0.0) 1.0 else 0.0
                    TokType.OrOr -> if (eval(e.lhs, locals) != 0.0 || eval(e.rhs, locals) != 0.0) 1.0 else 0.0
                    else -> {
                        val a = eval(e.lhs, locals)
                        val b = eval(e.rhs, locals)
                        when (e.op) {
                            TokType.Plus -> a + b
                            TokType.Minus -> a - b
                            TokType.Star -> a * b
                            TokType.Slash -> if (b != 0.0) a / b else 0.0
                            TokType.Percent -> if (b != 0.0) a % b else 0.0
                            TokType.Caret -> a.pow(b)
                            TokType.Amp -> (a.toLong() and b.toLong()).toDouble()
                            TokType.Pipe -> (a.toLong() or b.toLong()).toDouble()
                            TokType.Eq -> if (a == b) 1.0 else 0.0
                            TokType.Ne -> if (a != b) 1.0 else 0.0
                            TokType.Lt -> if (a < b) 1.0 else 0.0
                            TokType.Le -> if (a <= b) 1.0 else 0.0
                            TokType.Gt -> if (a > b) 1.0 else 0.0
                            TokType.Ge -> if (a >= b) 1.0 else 0.0
                            else -> 0.0
                        }
                    }
                }
                is TernaryExpr -> if (eval(e.cond, locals) != 0.0) eval(e.t, locals) else eval(e.f, locals)
                is WhileExpr -> {
                    var res = 0.0
                    var guard = 0
                    while (eval(e.cond, locals) != 0.0 && guard++ < 65536) {
                        res = eval(e.body, locals)
                    }
                    res
                }
                is LoopExpr -> {
                    val count = eval(e.count, locals).toInt().coerceIn(0, 65536)
                    var res = 0.0
                    for (k in 0 until count) res = eval(e.body, locals)
                    res
                }
                is SeqExpr -> {
                    var res = 0.0
                    for (s in e.stmts) res = eval(s, locals)
                    res
                }
                is CallExpr -> evalCall(e, locals)
            }

            private fun evalCall(c: CallExpr, locals: HashMap<String, Double>?): Double {
                val uf = vm.userFns[c.name]
                if (uf != null) {
                    val saved = HashMap<Int, Double>()
                    val argVals = DoubleArray(uf.params.size) { i ->
                        if (i < c.args.size) eval(c.args[i], locals) else 0.0
                    }
                    for (i in uf.params.indices) {
                        val idx = vm.regVar(uf.params[i])
                        saved[idx] = vm.get(idx)
                        vm.set(idx, argVals[i])
                    }
                    for (loc in uf.locals) {
                        val idx = vm.regVar(loc)
                        saved[idx] = vm.get(idx)
                        vm.set(idx, 0.0)
                    }
                    val res = eval(uf.body, locals)
                    for ((idx, v) in saved) vm.set(idx, v)
                    return res
                }
                fun a0() = if (c.args.isNotEmpty()) eval(c.args[0], locals) else 0.0
                fun a1() = if (c.args.size > 1) eval(c.args[1], locals) else 0.0
                fun a2() = if (c.args.size > 2) eval(c.args[2], locals) else 0.0
                return when (c.name) {
                    "sin" -> sin(a0())
                    "cos" -> cos(a0())
                    "tan" -> tan(a0())
                    "asin" -> asin(a0().coerceIn(-1.0, 1.0))
                    "acos" -> acos(a0().coerceIn(-1.0, 1.0))
                    "atan" -> atan(a0())
                    "atan2" -> atan2(a0(), a1())
                    "sinh" -> sinh(a0())
                    "cosh" -> cosh(a0())
                    "tanh" -> tanh(a0())
                    "exp" -> exp(a0())
                    "log" -> { val x = a0(); if (x > 0.0) ln(x) else -100.0 }
                    "log10" -> { val x = a0(); if (x > 0.0) log10(x) else -100.0 }
                    "pow" -> a0().pow(a1())
                    "sqrt" -> { val x = a0(); if (x >= 0.0) sqrt(x) else 0.0 }
                    "invsqrt" -> { val x = a0(); if (x > 0.0) 1.0 / sqrt(x) else 0.0 }
                    "abs" -> abs(a0())
                    "sqr" -> { val x = a0(); x * x }
                    "min" -> min(a0(), a1())
                    "max" -> max(a0(), a1())
                    "floor" -> floor(a0())
                    "ceil" -> ceil(a0())
                    "sign" -> sign(a0())
                    "clamp" -> a0().coerceIn(a1(), a2())
                    "rand" -> {
                        val bound = a0()
                        if (bound <= 0.0) vm.rng.nextDouble() else vm.rng.nextDouble() * bound
                    }
                    "printf" -> {
                        if (report != null && c.strArg != null) {
                            val vals = c.args.map { eval(it, locals) }
                            report.print(formatPrintf(c.strArg, vals))
                        }
                        0.0
                    }
                    else -> 0.0
                }
            }

            private fun formatPrintf(fmt: String, args: List<Double>): String {
                val out = StringBuilder()
                var argIdx = 0
                var i = 0
                while (i < fmt.length) {
                    if (fmt[i] == '%' && i + 1 < fmt.length) {
                        var j = i + 1
                        while (j < fmt.length && (fmt[j].isDigit() || fmt[j] == '.' || fmt[j] == '-' || fmt[j] == '+')) j++
                        if (j < fmt.length) {
                            val spec = fmt[j]
                            if (spec == '%') {
                                out.append('%')
                            } else {
                                val v = args.getOrNull(argIdx++) ?: 0.0
                                when (spec) {
                                    'd', 'i' -> out.append(v.toLong())
                                    'f', 'g', 'e' -> out.append(String.format(java.util.Locale.US, "%.4f", v))
                                    else -> out.append(v)
                                }
                            }
                            i = j + 1
                            continue
                        }
                    }
                    out.append(fmt[i])
                    i++
                }
                return out.toString()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Shared Mix Model & Topological Multi-Bus Engine
    // -------------------------------------------------------------------------

    private class SlotControl(val uid: Long, val count: Int) {
        private val vals = Array(max(1, count)) { AtomicInteger(0) }
        val version = AtomicInteger(1)
        @Volatile var bypass = false
        private val meters = Array(MixerNative.MaxMeters) { AtomicInteger(0) }
        private val peakBits = AtomicInteger(0)
        private val problemLock = Any()
        private var problemText = ""
        @Volatile var report: ScriptReport? = null

        fun set(v: FloatArray) {
            for (i in 0 until min(v.size, count)) {
                vals[i].set(java.lang.Float.floatToRawIntBits(v[i]))
            }
            version.incrementAndGet()
        }

        fun getValue(i: Int): Float = java.lang.Float.intBitsToFloat(vals[i].get())

        fun setMeter(i: Int, v: Float) {
            if (i in 0 until MixerNative.MaxMeters) {
                meters[i].set(java.lang.Float.floatToRawIntBits(v))
            }
        }

        fun getMeter(i: Int): Float = java.lang.Float.intBitsToFloat(meters[i].get())

        fun recordPeak(p: Float) {
            while (true) {
                val curBits = peakBits.get()
                val cur = java.lang.Float.intBitsToFloat(curBits)
                if (p <= cur) return
                if (peakBits.compareAndSet(curBits, java.lang.Float.floatToRawIntBits(p))) return
            }
        }

        fun takePeak(): Float = java.lang.Float.intBitsToFloat(peakBits.getAndSet(0))

        fun setProblem(why: String) {
            synchronized(problemLock) { problemText = why }
        }

        fun takeProblem(): String {
            var out = synchronized(problemLock) { problemText }
            if (out.isEmpty()) {
                val r = report
                if (r != null) synchronized(r.lock) { out = r.problem }
            }
            return out
        }
    }

    private class BusControl {
        @Volatile var gainDb = 0f
        @Volatile var pan = 0f
        @Volatile var mute = false
        @Volatile var solo = false
    }

    private data class SlotSpec(
        val uid: Long,
        val type: String,
        val source: String,
        val vars: List<String>,
        val revision: Int,
        val control: SlotControl,
    )

    private data class BusSpec(
        val id: Int,
        val songIn: Boolean,
        val focus: Int,
        val sends: Int,
        val slots: List<SlotSpec>,
    )

    private data class MixSpec(
        val enabled: Boolean = false,
        val buses: List<BusSpec> = emptyList(),
        val master: BusSpec = BusSpec(MixerNative.Master, false, MixerNative.FocusAll, 0, emptyList()),
    )

    private object MixerModel {
        private val lock = Any()
        val buses = Array(MixerNative.Master + 1) { BusControl() }
        val sends = Array(MixerNative.MaxBuses) { FloatArray(MixerNative.Master + 1) }
        val metering = AtomicBoolean(false)

        private var buildingBuses: MutableList<BusSpec>? = null
        private var buildingMaster: BusSpec? = null
        private val buildingSlots = HashMap<Int, MutableList<SlotSpec>>()
        @Volatile var currentSpec = MixSpec()
            private set

        private val controls = ConcurrentHashMap<Long, SlotControl>()
        private val attached = ArrayList<EngineInstance>()
        private val worker = Executors.newSingleThreadExecutor { r ->
            Thread(r, "DesktopMixerGraphWorker").apply { isDaemon = true }
        }

        fun begin() {
            synchronized(lock) {
                buildingBuses = ArrayList()
                buildingMaster = null
                buildingSlots.clear()
            }
        }

        fun addBus(id: Int, songIn: Boolean, focus: Int, sendsMask: Int, master: Boolean) {
            synchronized(lock) {
                val list = buildingBuses ?: return
                val busId = if (master) MixerNative.Master else id
                val busFocus = if (master) MixerNative.FocusAll else focus
                val busSends = if (master) 0 else sendsMask
                val slots = buildingSlots.getOrPut(busId) { ArrayList() }
                val spec = BusSpec(busId, songIn, busFocus, busSends, slots)
                if (master) buildingMaster = spec
                else if (id in 0 until MixerNative.MaxBuses) list.add(spec)
            }
        }

        fun addSlot(
            bus: Int,
            uid: Long,
            type: String,
            source: String,
            vars: Array<String>,
            revision: Int,
            values: FloatArray,
        ) {
            synchronized(lock) {
                if (buildingBuses == null) return
                var ctrl = controls[uid]
                if (ctrl == null || ctrl.count != values.size) {
                    ctrl = SlotControl(uid, values.size)
                    ctrl.set(values)
                    controls[uid] = ctrl
                } else {
                    var changed = false
                    for (i in values.indices) {
                        if (ctrl.getValue(i) != values[i]) {
                            changed = true
                            break
                        }
                    }
                    if (changed) ctrl.set(values)
                }
                if (type == MixerKinds.Liveprog && ctrl.report == null) {
                    ctrl.report = ScriptReport()
                }
                val slotList = buildingSlots.getOrPut(bus) { ArrayList() }
                slotList.add(SlotSpec(uid, type, source, vars.toList(), revision, ctrl))
            }
        }

        fun commit(enabled: Boolean) {
            val snapshot: List<EngineInstance>
            val spec: MixSpec
            synchronized(lock) {
                val rawBuses = buildingBuses ?: return
                val finalBuses = rawBuses.map { b -> b.copy(slots = buildingSlots[b.id].orEmpty().toList()) }
                val finalMaster = (buildingMaster ?: BusSpec(MixerNative.Master, false, MixerNative.FocusAll, 0, emptyList()))
                    .let { m -> m.copy(slots = buildingSlots[MixerNative.Master].orEmpty().toList()) }
                spec = MixSpec(enabled, finalBuses, finalMaster)
                currentSpec = spec
                buildingBuses = null
                buildingMaster = null
                buildingSlots.clear()

                val activeUids = HashSet<Long>()
                for (b in finalBuses) for (s in b.slots) activeUids.add(s.uid)
                for (s in finalMaster.slots) activeUids.add(s.uid)
                controls.keys.retainAll(activeUids)

                snapshot = attached.toList()
            }
            if (snapshot.isNotEmpty()) {
                worker.execute {
                    for (e in snapshot) e.rebuild(spec)
                }
            }
        }

        fun control(uid: Long): SlotControl? = controls[uid]

        fun attach(engine: EngineInstance) {
            synchronized(lock) { attached.add(engine) }
            val spec = currentSpec
            worker.execute { engine.rebuild(spec) }
        }

        fun detach(engine: EngineInstance) {
            synchronized(lock) { attached.remove(engine) }
        }

        fun readPeaks(out: FloatArray) {
            val peakCount = (MixerNative.MaxBuses + 1) * 2
            if (out.size < peakCount + 1) return
            out.fill(0f, 0, peakCount + 1)
            var clipped = false
            val snapshot = synchronized(lock) { attached.toList() }
            for (e in snapshot) {
                if (e.takePeaks(out)) clipped = true
            }
            out[peakCount] = if (clipped) 1f else 0f
        }

        fun readLoudness(out: FloatArray) {
            if (out.size < 5) return
            val snapshot = synchronized(lock) { attached.toList() }
            var latest: EngineInstance? = null
            for (e in snapshot) {
                if (latest == null || e.lastActiveMs > latest.lastActiveMs) latest = e
            }
            if (latest != null) latest.readLoudness(out)
            else out.fill(LoudnessMeter.None, 0, 5)
        }

        fun resetLoudness() {
            val snapshot = synchronized(lock) { attached.toList() }
            for (e in snapshot) e.resetLoudness()
        }
    }

    private fun makePlugin(
        slot: SlotSpec,
        rate: Double,
        maxBlock: Int,
        channels: Int,
        problemOut: StringBuilder?,
    ): FxPlugin? {
        if (slot.type == MixerKinds.Liveprog) {
            val values = FloatArray(slot.control.count) { i -> slot.control.getValue(i) }
            val result = LiveprogCompiler.compile(slot.source, slot.vars, values, rate, slot.control.report)
            return result.getOrElse { err ->
                val msg = err.message ?: "Unsupported EEL2 opcode"
                problemOut?.append(msg)
                slot.control.setProblem(msg)
                null
            }
        }
        val desc = BuiltinRegistry.infoOf(slot.type)
        if (desc == null) {
            problemOut?.append("unknown_type")
            return null
        }
        val plugin = desc.factory()
        plugin.prepare(rate, maxBlock)
        return plugin
    }

    private data class Lane(val first: Int, val count: Int)

    private fun lanesFor(channels: Int): List<Lane> {
        if (channels <= 1) return listOf(Lane(0, 1))
        if (channels == 2) return listOf(Lane(0, 2))
        if (channels == 4) return listOf(Lane(0, 2), Lane(2, 2))
        val lanes = ArrayList<Lane>()
        lanes.add(Lane(0, 2))
        lanes.add(Lane(2, 1))
        var next = 3
        if (channels >= 6) lanes.add(Lane(next++, 1))
        if ((channels - next) % 2 == 1) lanes.add(Lane(next++, 1))
        while (next + 1 < channels && lanes.size < MaxLanes) {
            lanes.add(Lane(next, 2))
            next += 2
        }
        return lanes
    }

    private class GraphSlot(
        val uid: Long,
        val revision: Int,
        val type: String,
        val control: SlotControl,
        val desc: PluginDesc?,
        val stereoOnly: Boolean,
        val meterCount: Int,
    ) {
        val instances = arrayOfNulls<FxPlugin>(MaxLanes)
        val seen = IntArray(MaxLanes)
        var reuse = false
        var allChannels = false
        var latency = 0
        val fading = arrayOfNulls<FxPlugin>(MaxLanes)
        var fadeLeft = 0
        var fadeTotal = 1
        var wet = 1f
        var dryDelay: Array<DelayLine> = emptyArray()
        val scratch = FloatArray(max(control.count, desc?.params?.size ?: 0)) { i ->
            if (desc != null && i < desc.params.size) desc.params[i].def else 0f
        }
    }

    private class GraphEdge(
        val from: Int,
        val delay: Int,
        var applied: Float,
        val lines: Array<DelayLine>,
    )

    private class GraphBus(
        val id: Int,
        val focus: Int,
        val sends: Int,
        channels: Int,
    ) {
        val slots = ArrayList<GraphSlot>()
        val inputs = ArrayList<GraphEdge>()
        val buffer = Array(channels) { FloatArray(Chunk) }
        var latency = 0
        var arrival = 0
        var gainApplied = 1f
        var panApplied = 0f
    }

    private class Graph(
        val buses: List<GraphBus>,
        val master: GraphBus,
        val enabled: Boolean,
        val transparent: Boolean,
        val indexOf: IntArray,
    )

    private data class LiveSlot(
        val uid: Long,
        val revision: Int,
        val laneMask: Int,
        val latency: Int,
        val allChannels: Boolean,
    )

    private class EngineInstance(val rate: Int, val channels: Int) {
        private val lanes = lanesFor(channels)
        private var current: Graph? = null
        private val pending = AtomicReference<Graph?>(null)
        private val live = ArrayList<LiveSlot>()

        private val song = Array(channels) { FloatArray(Chunk) }
        private val dry = Array(channels) { FloatArray(Chunk) }
        private val fade = Array(channels) { FloatArray(Chunk) }
        private val mono = FloatArray(Chunk)
        private val chScratch = Array(channels) { FloatArray(Chunk) }
        private val fadePlanes = Array(channels) { FloatArray(Chunk) }
        private val meterScratch = FloatArray(MixerNative.MaxMeters)

        private val peaks = Array((MixerNative.MaxBuses + 1) * 2) { AtomicInteger(0) }
        private val clipped = AtomicBoolean(false)
        private val loudness = LoudnessMeter().apply { configure(rate, channels) }
        private val reading = Array(5) { AtomicInteger(java.lang.Float.floatToRawIntBits(LoudnessMeter.None)) }
        private val loudnessReset = AtomicBoolean(false)
        @Volatile var lastActiveMs = 0L
        private var dither = 0x1234567

        init {
            val g = build(MixerModel.currentSpec, true)
            current = g
            remember(g)
            MixerModel.attach(this)
        }

        fun close() {
            MixerModel.detach(this)
            pending.set(null)
            current = null
        }

        fun process(input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int): Boolean {
            pending.getAndSet(null)?.let { adopt(it) }
            val g = current
            if (g == null || !g.enabled) {
                copyPcm(input, inputOffset, output, frames)
                return false
            }
            lastActiveMs = System.currentTimeMillis()
            if (loudnessReset.getAndSet(false)) loudness.reset()

            if (g.transparent && !MixerModel.metering.get()) {
                val bus = g.buses[0]
                val id = bus.id
                val bc = MixerModel.buses[id]
                val mc = MixerModel.buses[MixerNative.Master]
                val unity = bc.gainDb == 0f && bc.pan == 0f && !bc.mute &&
                    mc.gainDb == 0f && mc.pan == 0f && !mc.mute &&
                    MixerModel.sends[id][MixerNative.Master] == 1f
                val settled = bus.gainApplied == 1f && bus.panApplied == 0f &&
                    g.master.gainApplied == 1f && g.master.panApplied == 0f &&
                    g.master.inputs.isNotEmpty() && g.master.inputs[0].applied == 1f
                if (unity && settled) {
                    copyPcm(input, inputOffset, output, frames)
                    return false
                }
            }

            val inDup = input.duplicate().order(ByteOrder.nativeOrder())
            val outDup = output.duplicate().order(ByteOrder.nativeOrder())
            inDup.position(inputOffset)
            outDup.position(0)

            var done = 0
            while (done < frames) {
                val n = min(Chunk, frames - done)
                processChunk(g, inDup, outDup, n)
                done += n
            }
            return true
        }

        private fun copyPcm(input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int) {
            val bytes = frames * channels * 2
            val src = input.duplicate()
            src.position(inputOffset)
            src.limit(inputOffset + bytes)
            val dst = output.duplicate()
            dst.position(0)
            dst.put(src)
        }

        private fun processChunk(g: Graph, inBuf: ByteBuffer, outBuf: ByteBuffer, n: Int) {
            val scale = 1f / 32768f
            for (i in 0 until n) {
                for (c in 0 until channels) {
                    song[c][i] = inBuf.getShort() * scale
                }
            }

            var anySolo = false
            for (bus in g.buses) {
                if (MixerModel.buses[bus.id].solo) {
                    anySolo = true
                    break
                }
            }
            val feeds = BooleanArray(MixerNative.MaxBuses)
            if (anySolo) {
                for (i in g.buses.indices.reversed()) {
                    val bus = g.buses[i]
                    for (d in 0 until MixerNative.MaxBuses) {
                        if ((bus.sends and (1 shl d)) != 0 && (MixerModel.buses[d].solo || feeds[d])) {
                            feeds[bus.id] = true
                        }
                    }
                }
            }

            for (bus in g.buses) {
                val c = MixerModel.buses[bus.id]
                val audible = !c.mute && (!anySolo || c.solo || feeds[bus.id])
                gather(g, bus, n)
                runBus(bus, n, audible, c.gainDb, c.pan)
                publishPeaks(bus.id, bus, n)
            }
            val mc = MixerModel.buses[MixerNative.Master]
            gather(g, g.master, n)
            runBus(g.master, n, !mc.mute, mc.gainDb, mc.pan)
            publishPeaks(MixerNative.Master, g.master, n)

            if (MixerModel.metering.get()) {
                loudness.process(g.master.buffer, n)
                reading[0].set(java.lang.Float.floatToRawIntBits(loudness.momentary))
                reading[1].set(java.lang.Float.floatToRawIntBits(loudness.shortTerm))
                reading[2].set(java.lang.Float.floatToRawIntBits(loudness.integrated))
                reading[3].set(java.lang.Float.floatToRawIntBits(loudness.range))
                reading[4].set(java.lang.Float.floatToRawIntBits(loudness.truePeakDb))
            }

            var didClip = false
            val masterBuf = g.master.buffer
            for (i in 0 until n) {
                for (c in 0 until channels) {
                    val x = masterBuf[c][i]
                    if (x > 1f || x < -1f) didClip = true
                    dither = dither xor (dither shl 13)
                    dither = dither xor (dither ushr 17)
                    dither = dither xor (dither shl 5)
                    val r1 = (dither and 0xffff) * (1f / 65536f)
                    val r2 = (dither ushr 16) * (1f / 65536f)
                    var v = x * 32767f + (r1 - r2)
                    if (v > 32767f) v = 32767f else if (v < -32768f) v = -32768f
                    val s = if (v.isFinite()) v.roundToInt() else 0
                    outBuf.putShort(s.coerceIn(-32768, 32767).toShort())
                }
            }
            if (didClip) clipped.set(true)
        }

        private fun gather(g: Graph, bus: GraphBus, n: Int) {
            for (c in 0 until channels) bus.buffer[c].fill(0f, 0, n)
            for (e in bus.inputs) {
                val source: Array<FloatArray>
                val target: Float
                if (e.from < 0) {
                    source = song
                    target = 1f
                } else {
                    val index = g.indexOf[e.from]
                    if (index < 0) continue
                    source = g.buses[index].buffer
                    target = MixerModel.sends[e.from][bus.id]
                }
                val start = e.applied
                val step = (target - start) / n
                if (start == 0f && target == 0f && e.delay == 0) continue
                for (c in 0 until channels) {
                    val src = source[c]
                    val dst = bus.buffer[c]
                    val line = if (e.delay > 0) e.lines[c] else null
                    var level = start
                    for (i in 0 until n) {
                        level += step
                        var x = src[i]
                        if (line != null) {
                            val held = line.read(e.delay)
                            line.write(x)
                            x = held
                        }
                        dst[i] += x * level
                    }
                }
                e.applied = target
            }
        }

        private fun runBus(bus: GraphBus, n: Int, audible: Boolean, gainDb: Float, pan: Float) {
            val ch = bus.buffer
            val laneCount = lanes.size
            val activeLanes = IntArray(MaxLanes)
            var count = 0
            val focus = bus.focus
            val front = lanes[0]

            fun silenceExcept(keep: Int) {
                for (l in 0 until laneCount) {
                    if (l == keep) continue
                    for (c in lanes[l].first until lanes[l].first + lanes[l].count) {
                        ch[c].fill(0f, 0, n)
                    }
                }
            }

            if (focus == MixerNative.FocusAll) {
                for (l in 0 until laneCount) activeLanes[count++] = l
            } else if (focus >= MixerNative.FocusLane) {
                val lane = focus - MixerNative.FocusLane
                silenceExcept(if (lane < laneCount) lane else -1)
                if (lane < laneCount) activeLanes[count++] = lane
            } else {
                silenceExcept(0)
                if (front.count == 2) {
                    val l = ch[0]
                    val r = ch[1]
                    for (i in 0 until n) {
                        val a = l[i]
                        val b = r[i]
                        val s = when (focus) {
                            MixerNative.FocusMid -> (a + b) * 0.5f
                            MixerNative.FocusSide -> (a - b) * 0.5f
                            MixerNative.FocusLeft -> a
                            else -> b
                        }
                        l[i] = s
                        r[i] = s
                    }
                } else if (focus == MixerNative.FocusSide) {
                    ch[0].fill(0f, 0, n)
                }
                activeLanes[count++] = 0
            }

            for (slot in bus.slots) {
                runSlot(slot, ch, activeLanes, count, n, focus)
            }

            if (focus != MixerNative.FocusAll && focus < MixerNative.FocusLane && front.count == 2) {
                val l = ch[0]
                val r = ch[1]
                for (i in 0 until n) {
                    val y = (l[i] + r[i]) * 0.5f
                    when (focus) {
                        MixerNative.FocusMid -> { l[i] = y; r[i] = y }
                        MixerNative.FocusSide -> { l[i] = y; r[i] = -y }
                        MixerNative.FocusLeft -> { l[i] = y; r[i] = 0f }
                        else -> { l[i] = 0f; r[i] = y }
                    }
                }
            }

            val gainTarget = if (audible) dbToGain(gainDb) else 0f
            val gainStep = (gainTarget - bus.gainApplied) / n
            val panStep = (pan - bus.panApplied) / n
            for (l in 0 until laneCount) {
                val lane = lanes[l]
                var g = bus.gainApplied
                var p = bus.panApplied
                if (lane.count == 2) {
                    val a = ch[lane.first]
                    val b = ch[lane.first + 1]
                    for (i in 0 until n) {
                        g += gainStep
                        p += panStep
                        a[i] *= g * (if (p > 0f) 1f - p else 1f)
                        b[i] *= g * (if (p < 0f) 1f + p else 1f)
                    }
                } else {
                    val a = ch[lane.first]
                    for (i in 0 until n) {
                        g += gainStep
                        a[i] *= g
                    }
                }
            }
            bus.gainApplied = gainTarget
            bus.panApplied = pan
        }

        private fun runSlot(
            slot: GraphSlot,
            ch: Array<FloatArray>,
            activeLanes: IntArray,
            laneCount: Int,
            n: Int,
            focus: Int,
        ) {
            val control = slot.control
            var any: FxPlugin? = null
            for (p in slot.instances) {
                if (p != null) { any = p; break }
            }
            if (slot.allChannels && focus != MixerNative.FocusAll) any = null
            val target = if (control.bypass || any == null) 0f else 1f

            val version = control.version.get()
            for (l in 0 until MaxLanes) {
                val p = slot.instances[l] ?: continue
                if (slot.seen[l] == version) continue
                val desc = slot.desc
                for (i in 0 until slot.scratch.size) {
                    var v = if (i < control.count) control.getValue(i) else (desc?.params?.getOrNull(i)?.def ?: 0f)
                    if (desc != null && i < desc.params.size) v = desc.params[i].clamp(v)
                    slot.scratch[i] = v
                }
                p.update(slot.scratch)
                slot.seen[l] = version
            }

            val covered = IntArray(MaxChannels)
            var coveredCount = 0
            for (k in 0 until laneCount) {
                val lane = lanes[activeLanes[k]]
                if (!slot.allChannels && slot.stereoOnly && lane.count == 1) continue
                for (c in lane.first until lane.first + lane.count) covered[coveredCount++] = c
            }

            for (k in 0 until coveredCount) {
                val c = covered[k]
                val d = dry[c]
                System.arraycopy(ch[c], 0, d, 0, n)
                if (slot.latency > 0) {
                    val line = slot.dryDelay[c]
                    for (i in 0 until n) {
                        val held = line.read(slot.latency)
                        line.write(d[i])
                        d[i] = held
                    }
                }
            }

            if (slot.wet == 0f && target == 0f && slot.fadeLeft == 0) {
                if (slot.latency > 0) {
                    for (k in 0 until coveredCount) {
                        val c = covered[k]
                        System.arraycopy(dry[c], 0, ch[c], 0, n)
                    }
                }
                return
            }

            val fading = slot.fadeLeft > 0
            if (fading) {
                for (k in 0 until coveredCount) {
                    val c = covered[k]
                    System.arraycopy(ch[c], 0, fade[c], 0, n)
                }
            }

            if (slot.allChannels) {
                any?.processAll(ch, channels, n)
                if (fading) {
                    val oldAll = slot.fading[0]
                    if (oldAll != null) {
                        for (c in 0 until channels) fadePlanes[c] = fade[c]
                        oldAll.processAll(fadePlanes, channels, n)
                    }
                }
            } else {
                for (k in 0 until laneCount) {
                    val index = activeLanes[k]
                    val lane = lanes[index]
                    if (slot.stereoOnly && lane.count == 1) continue
                    fun runLane(p: FxPlugin, bufArray: Array<FloatArray>) {
                        val l = bufArray[lane.first]
                        val r = if (lane.count == 2) bufArray[lane.first + 1] else mono
                        if (lane.count == 1) System.arraycopy(l, 0, r, 0, n)
                        p.process(l, r, n)
                        if (lane.count == 1) {
                            for (i in 0 until n) l[i] = (l[i] + r[i]) * 0.5f
                        }
                    }
                    slot.instances[index]?.let { runLane(it, ch) }
                    if (fading) slot.fading[index]?.let { runLane(it, fade) }
                }
            }

            if (fading) {
                val total = max(1, slot.fadeTotal).toFloat()
                for (k in 0 until coveredCount) {
                    val c = covered[k]
                    val out = ch[c]
                    val old = fade[c]
                    for (i in 0 until n) {
                        val f = clampf((slot.fadeLeft - i) / total, 0f, 1f)
                        out[i] = out[i] * (1f - f) + old[i] * f
                    }
                }
                slot.fadeLeft = max(0, slot.fadeLeft - n)
                if (slot.fadeLeft == 0) slot.fading.fill(null)
            }

            if (slot.wet != 1f || target != 1f) {
                val step = (target - slot.wet) / n
                for (k in 0 until coveredCount) {
                    val c = covered[k]
                    val out = ch[c]
                    val d = dry[c]
                    var w = slot.wet
                    for (i in 0 until n) {
                        w += step
                        out[i] = d[i] * (1f - w) + out[i] * w
                    }
                }
            }
            slot.wet = target

            if (MixerModel.metering.get() && any != null) {
                var peak = 0f
                for (k in 0 until coveredCount) {
                    val out = ch[covered[k]]
                    for (i in 0 until n) {
                        val a = abs(out[i])
                        if (a > peak) peak = a
                    }
                }
                control.recordPeak(peak)
                if (slot.meterCount > 0) {
                    meterScratch.fill(0f)
                    any.readMeters(meterScratch)
                    for (i in 0 until slot.meterCount) control.setMeter(i, meterScratch[i])
                }
            }
        }

        private fun publishPeaks(index: Int, bus: GraphBus, n: Int) {
            if (!MixerModel.metering.get()) return
            var left = 0f
            var right = 0f
            for (lane in lanes) {
                val a = bus.buffer[lane.first]
                val b = if (lane.count == 2) bus.buffer[lane.first + 1] else a
                for (i in 0 until n) {
                    val al = abs(a[i])
                    val ar = abs(b[i])
                    if (al > left) left = al
                    if (ar > right) right = ar
                }
            }
            atomicMax(peaks[index * 2], left)
            atomicMax(peaks[index * 2 + 1], right)
        }

        private fun atomicMax(slot: AtomicInteger, value: Float) {
            while (true) {
                val curBits = slot.get()
                val cur = java.lang.Float.intBitsToFloat(curBits)
                if (value <= cur) return
                if (slot.compareAndSet(curBits, java.lang.Float.floatToRawIntBits(value))) return
            }
        }

        fun takePeaks(out: FloatArray): Boolean {
            for (i in peaks.indices) {
                val v = java.lang.Float.intBitsToFloat(peaks[i].getAndSet(0))
                if (v > out[i]) out[i] = v
            }
            return clipped.getAndSet(false)
        }

        fun readLoudness(out: FloatArray) {
            for (i in 0 until 5) out[i] = java.lang.Float.intBitsToFloat(reading[i].get())
        }

        fun resetLoudness() {
            loudnessReset.set(true)
        }

        fun reset() {
            pending.getAndSet(null)?.let { adopt(it) }
            val g = current ?: return
            fun clearBus(bus: GraphBus) {
                for (slot in bus.slots) {
                    for (p in slot.instances) p?.reset()
                    for (line in slot.dryDelay) line.reset()
                }
                for (e in bus.inputs) {
                    for (line in e.lines) line.reset()
                }
            }
            g.buses.forEach(::clearBus)
            clearBus(g.master)
        }

        fun bitstream(data: ByteBuffer, offset: Int, size: Int, timeUs: Long) {
            val g = current ?: return
            fun visit(bus: GraphBus) {
                for (slot in bus.slots) {
                    for (p in slot.instances) {
                        if (p != null && p.wantsBitstream()) p.bitstream(data, offset, size, timeUs)
                    }
                }
            }
            g.buses.forEach(::visit)
            visit(g.master)
        }

        private fun laneMaskFor(focus: Int): Int {
            if (focus == MixerNative.FocusAll) return (1 shl lanes.size) - 1
            if (focus >= MixerNative.FocusLane) {
                val lane = focus - MixerNative.FocusLane
                return if (lane < lanes.size) 1 shl lane else 0
            }
            return 1
        }

        private fun buildSlot(spec: SlotSpec, laneMask: Int): GraphSlot {
            val desc = BuiltinRegistry.infoOf(if (spec.type == MixerKinds.Native) spec.source else spec.type)
            val stereoOnly = desc?.stereoOnly == true
            val meterCount = min(desc?.meters?.size ?: 0, MixerNative.MaxMeters)
            val slot = GraphSlot(spec.uid, spec.revision, spec.type, spec.control, desc, stereoOnly, meterCount)

            val known = live.firstOrNull { it.uid == spec.uid && it.revision == spec.revision && it.laneMask == laneMask }
            if (known != null) {
                slot.reuse = true
                slot.latency = known.latency
                slot.allChannels = known.allChannels
            } else {
                val prob = StringBuilder()
                for (lane in lanes.indices) {
                    if ((laneMask and (1 shl lane)) == 0) continue
                    val plugin = makePlugin(spec, rate.toDouble(), Chunk, channels, prob)
                    if (plugin == null) {
                        if (prob.isNotEmpty()) spec.control.setProblem(prob.toString())
                        break
                    }
                    slot.latency = plugin.latency()
                    slot.allChannels = plugin.wantsAllChannels()
                    slot.instances[lane] = plugin
                    if (slot.allChannels) break
                }
            }
            if (slot.latency > 0) {
                slot.dryDelay = Array(channels) { DelayLine().apply { prepare(slot.latency + Chunk) } }
            }
            return slot
        }

        private fun buildBus(spec: BusSpec, master: Boolean): GraphBus {
            val bus = GraphBus(
                id = if (master) MixerNative.Master else spec.id,
                focus = if (master) MixerNative.FocusAll else spec.focus,
                sends = spec.sends,
                channels = channels,
            )
            val mask = laneMaskFor(bus.focus)
            for (s in spec.slots) {
                val built = buildSlot(s, mask)
                bus.slots.add(built)
                bus.latency += built.latency
            }
            return bus
        }

        private fun build(spec: MixSpec, first: Boolean): Graph {
            val indexOf = IntArray(MixerNative.MaxBuses) { -1 }
            val pendingBuses = spec.buses.filter { it.id in 0 until MixerNative.MaxBuses }.toMutableList()
            val ordered = ArrayList<BusSpec>(pendingBuses.size)
            while (pendingBuses.isNotEmpty()) {
                val readyIdx = pendingBuses.indexOfFirst { b ->
                    pendingBuses.none { s -> s !== b && (s.sends and (1 shl b.id)) != 0 }
                }
                val pick = if (readyIdx >= 0) readyIdx else 0
                ordered.add(pendingBuses.removeAt(pick))
            }

            val buses = ArrayList<GraphBus>(ordered.size)
            for (b in ordered) {
                indexOf[b.id] = buses.size
                buses.add(buildBus(b, false))
            }
            val master = buildBus(spec.master, true)

            fun connect(to: GraphBus, takesSong: Boolean, toIndex: Int) {
                var arrival = 0
                for (s in ordered) {
                    val fromIndex = indexOf[s.id]
                    val from = buses[fromIndex]
                    if ((from.sends and (1 shl to.id)) != 0 && (toIndex < 0 || fromIndex < toIndex)) {
                        arrival = max(arrival, from.arrival + from.latency)
                    }
                }
                to.arrival = arrival
                fun edge(from: Int, ready: Int) {
                    val applied = if (first) {
                        if (from < 0) 1f else MixerModel.sends[from][to.id]
                    } else 0f
                    val delay = arrival - ready
                    val lines = if (delay > 0) {
                        Array(channels) { DelayLine().apply { prepare(delay + Chunk) } }
                    } else emptyArray()
                    to.inputs.add(GraphEdge(from, delay, applied, lines))
                }
                if (takesSong) edge(-1, 0)
                for (s in ordered) {
                    val fromIndex = indexOf[s.id]
                    val from = buses[fromIndex]
                    if ((from.sends and (1 shl to.id)) != 0 && (toIndex < 0 || fromIndex < toIndex)) {
                        edge(s.id, from.arrival + from.latency)
                    }
                }
            }

            for (i in buses.indices) connect(buses[i], ordered[i].songIn, i)
            connect(master, false, -1)

            val transparent = buses.size == 1 && buses[0].slots.isEmpty() && master.slots.isEmpty() &&
                ordered[0].songIn && buses[0].focus == MixerNative.FocusAll && buses[0].sends == (1 shl MixerNative.Master)

            return Graph(buses, master, spec.enabled, transparent, indexOf)
        }

        fun rebuild(spec: MixSpec) {
            val fresh = build(spec, false)
            pending.getAndSet(null)?.let { stale ->
                visitSlots(fresh) { slot ->
                    if (!slot.reuse) return@visitSlots
                    val old = findSlot(stale, slot.uid)
                    if (old == null || old.reuse || old.revision != slot.revision) return@visitSlots
                    for (i in 0 until MaxLanes) {
                        slot.instances[i] = old.instances[i]
                        slot.seen[i] = old.seen[i]
                        old.instances[i] = null
                    }
                    slot.reuse = false
                }
            }
            remember(fresh)
            pending.set(fresh)
        }

        private fun remember(g: Graph) {
            live.clear()
            fun record(bus: GraphBus) {
                val mask = laneMaskFor(bus.focus)
                for (slot in bus.slots) {
                    live.add(LiveSlot(slot.uid, slot.revision, mask, slot.latency, slot.allChannels))
                }
            }
            g.buses.forEach(::record)
            record(g.master)
        }

        private fun adopt(fresh: Graph) {
            val fadeSamples = (FadeMs * 0.001f * rate.toFloat()).toInt()
            val cur = current
            visitSlots(fresh) { slot ->
                val old = findSlot(cur, slot.uid)
                if (old == null) {
                    slot.wet = 0f
                    return@visitSlots
                }
                if (slot.reuse) {
                    if (old.revision == slot.revision) {
                        for (i in 0 until MaxLanes) {
                            slot.instances[i] = old.instances[i]
                            slot.seen[i] = old.seen[i]
                            slot.fading[i] = old.fading[i]
                            old.instances[i] = null
                            old.fading[i] = null
                        }
                        slot.fadeLeft = old.fadeLeft
                        slot.fadeTotal = old.fadeTotal
                        slot.wet = old.wet
                    }
                    slot.reuse = false
                    return@visitSlots
                }
                if (old.revision != slot.revision) {
                    for (i in 0 until MaxLanes) {
                        slot.fading[i] = old.instances[i]
                        old.instances[i] = null
                    }
                    slot.fadeLeft = fadeSamples
                    slot.fadeTotal = fadeSamples
                }
                slot.wet = old.wet
            }
            for (bus in fresh.buses) {
                val old = findBus(cur, bus.id, false)
                if (old != null) {
                    bus.gainApplied = old.gainApplied
                    bus.panApplied = old.panApplied
                    for (e in bus.inputs) {
                        for (o in old.inputs) {
                            if (o.from == e.from) e.applied = o.applied
                        }
                    }
                }
            }
            if (cur != null) {
                fresh.master.gainApplied = cur.master.gainApplied
                fresh.master.panApplied = cur.master.panApplied
                for (e in fresh.master.inputs) {
                    for (o in cur.master.inputs) {
                        if (o.from == e.from) e.applied = o.applied
                    }
                }
            }
            current = fresh
        }

        private fun visitSlots(g: Graph, fn: (GraphSlot) -> Unit) {
            for (bus in g.buses) for (s in bus.slots) fn(s)
            for (s in g.master.slots) fn(s)
        }

        private fun findSlot(g: Graph?, uid: Long): GraphSlot? {
            if (g == null) return null
            for (bus in g.buses) {
                for (s in bus.slots) if (s.uid == uid) return s
            }
            for (s in g.master.slots) if (s.uid == uid) return s
            return null
        }

        private fun findBus(g: Graph?, id: Int, master: Boolean): GraphBus? {
            if (g == null) return null
            if (master) return g.master
            val idx = if (id in 0 until MixerNative.MaxBuses) g.indexOf[id] else -1
            return if (idx >= 0) g.buses[idx] else null
        }
    }
}

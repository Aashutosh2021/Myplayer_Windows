package com.example.myplayer.myplayerfx.stage

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

private const val STAGE_PI = 3.141592653589793f
private const val SPEED_OF_SOUND = 343f

internal object StageHrtf {
    private const val SINC_HALF = 16
    private const val MAX_TAPS = 1024

    class HrtfSet(
        val taps: Int,
        val count: Int,
        val dirs: FloatArray,
        val left: FloatArray,
        val right: FloatArray,
    ) {
        fun nearest(x: Float, y: Float, z: Float): Int {
            var best = 0
            var bestDot = -2f
            var idx = 0
            for (i in 0 until count) {
                val dot = dirs[idx] * x + dirs[idx + 1] * y + dirs[idx + 2] * z
                if (dot > bestDot) {
                    bestDot = dot
                    best = i
                }
                idx += 3
            }
            return best
        }
    }

    private class Measured(
        val rate: Int,
        val taps: Int,
        val dirs: FloatArray,
        val left: FloatArray,
        val right: FloatArray,
    )

    private val lock = Any()
    private var measured: Measured? = null
    private val byRate = HashMap<Int, HrtfSet>()
    private val loaded = AtomicBoolean(false)

    private fun sinc(x: Float): Float =
        if (abs(x) < 1e-6f) 1f else sin(STAGE_PI * x) / (STAGE_PI * x)

    private fun resample(
        src: FloatArray,
        srcOffset: Int,
        inTaps: Int,
        ratio: Float,
        out: FloatArray,
        outTaps: Int,
    ) {
        val cut = min(1f, 1f / ratio)
        for (t in 0 until outTaps) {
            val p = t / ratio
            val pFloor = floor(p).toInt()
            val from = max(0, pFloor - SINC_HALF)
            val to = min(inTaps - 1, pFloor + SINC_HALF)
            var sum = 0f
            for (k in from..to) {
                val d = p - k
                val w = 0.5f + 0.5f * cos(STAGE_PI * d / (SINC_HALF + 1))
                sum += src[srcOffset + k] * cut * sinc(cut * d) * w
            }
            out[t] = sum / ratio
        }
    }

    private fun build(m: Measured, sampleRate: Int): HrtfSet {
        val ratio = sampleRate.toFloat() / m.rate
        val count = m.dirs.size / 3
        val taps = min(MAX_TAPS, ceil(m.taps * ratio).toInt())
        val leftOut = FloatArray(count * taps)
        val rightOut = FloatArray(count * taps)
        val scratch = FloatArray(taps)
        for (d in 0 until count) {
            val srcOffset = d * m.taps
            val dstOffset = d * taps
            for (ear in 0..1) {
                val src = if (ear == 0) m.left else m.right
                val dst = if (ear == 0) leftOut else rightOut
                if (sampleRate == m.rate) {
                    System.arraycopy(src, srcOffset, scratch, 0, taps)
                } else {
                    resample(src, srcOffset, m.taps, ratio, scratch, taps)
                }
                for (t in 0 until taps) {
                    dst[dstOffset + t] = scratch[taps - 1 - t]
                }
            }
        }
        return HrtfSet(taps, count, m.dirs, leftOut, rightOut)
    }

    fun load(data: ByteArray): Boolean {
        if (loaded.get()) return true
        if (data.size < 24 ||
            data[0] != 'M'.code.toByte() ||
            data[1] != 'H'.code.toByte() ||
            data[2] != 'R'.code.toByte() ||
            data[3] != 'T'.code.toByte()
        ) return false

        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.getInt(4)
        val rate = buf.getInt(8)
        val taps = buf.getInt(12)
        val count = buf.getInt(16)
        val scale = buf.getFloat(20)
        val entry = 4 + taps * 4
        if (version != 1 || taps <= 0 || count <= 0 || data.size < 24L + entry.toLong() * count) return false

        val dirsList = ArrayList<Float>(count * 6)
        val leftList = ArrayList<Float>(count * 2 * taps)
        val rightList = ArrayList<Float>(count * 2 * taps)
        val l = FloatArray(taps)
        val r = FloatArray(taps)

        fun addDirection(elevation: Float, azimuth: Float, lArr: FloatArray, rArr: FloatArray) {
            val el = elevation * STAGE_PI / 180f
            val az = azimuth * STAGE_PI / 180f
            dirsList.add(cos(el) * sin(az))
            dirsList.add(sin(el))
            dirsList.add(cos(el) * cos(az))
            for (t in 0 until taps) leftList.add(lArr[t])
            for (t in 0 until taps) rightList.add(rArr[t])
        }

        var p = 24
        for (i in 0 until count) {
            val elevation = buf.getShort(p).toFloat()
            val azimuth = buf.getShort(p + 2).toFloat()
            for (t in 0 until taps) {
                l[t] = buf.getShort(p + 4 + t * 2) * scale
                r[t] = buf.getShort(p + 4 + (taps + t) * 2) * scale
            }
            addDirection(elevation, azimuth, l, r)
            // symmetric dummy head: mirror right-side measurements to left with ears swapped
            if (azimuth > 0f && azimuth < 180f) {
                addDirection(elevation, -azimuth, r, l)
            }
            p += entry
        }

        val m = Measured(
            rate = rate,
            taps = taps,
            dirs = dirsList.toFloatArray(),
            left = leftList.toFloatArray(),
            right = rightList.toFloatArray(),
        )
        synchronized(lock) {
            measured = m
            byRate.clear()
            loaded.set(true)
        }
        return true
    }

    fun hrtfFor(sampleRate: Int): HrtfSet? {
        if (!loaded.get()) return null
        synchronized(lock) {
            byRate[sampleRate]?.let { return it }
            val m = measured ?: return null
            val set = build(m, sampleRate)
            byRate[sampleRate] = set
            return set
        }
    }
}

private class StageFft(private val n: Int) {
    private val order = IntArray(n)
    private val cosTable = FloatArray(n / 2)
    private val sinTable = FloatArray(n / 2)

    init {
        var bits = 0
        while ((1 shl bits) < n) bits++
        for (i in 0 until n) {
            var r = 0
            for (b in 0 until bits) {
                if ((i and (1 shl b)) != 0) r = r or (1 shl (bits - 1 - b))
            }
            order[i] = r
        }
        for (k in 0 until n / 2) {
            val ang = (2.0 * PI * k / n)
            cosTable[k] = cos(ang).toFloat()
            sinTable[k] = sin(ang).toFloat()
        }
    }

    fun run(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until n) {
            val j = order[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var start = 0
            while (start < n) {
                for (k in 0 until half) {
                    val idx = k * step
                    val wr = cosTable[idx]
                    val wi = if (inverse) sinTable[idx] else -sinTable[idx]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                start += len
            }
            len = len shl 1
        }
    }
}

private class StageBiquad {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var z1 = 0f
    private var z2 = 0f

    fun lowpass(fs: Float, fc: Float) = design(fs, fc, true)
    fun highpass(fs: Float, fc: Float) = design(fs, fc, false)

    fun run(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun clear() {
        z1 = 0f
        z2 = 0f
    }

    private fun design(fs: Float, fc: Float, low: Boolean) {
        val w = 2f * STAGE_PI * fc / fs
        val c = cos(w)
        val alpha = sin(w) / (2f * 0.70710678f)
        val a0 = 1f + alpha
        val edge = if (low) (1f - c) * 0.5f else (1f + c) * 0.5f
        b0 = edge / a0
        b1 = (if (low) 1f - c else -(1f + c)) / a0
        b2 = edge / a0
        a1 = -2f * c / a0
        a2 = (1f - alpha) / a0
    }
}

private fun onePole(fs: Float, fc: Float): Float =
    1f - exp(-2f * STAGE_PI * min(fc, fs * 0.45f) / fs)

private class StageRing(minSize: Int = 1) {
    private var data = FloatArray(1)
    private var mask = 0
    private var write = 0

    init {
        if (minSize > 1) init(minSize)
    }

    fun init(minSize: Int) {
        var n = 1
        while (n < minSize) n = n shl 1
        data = FloatArray(n)
        mask = n - 1
        write = 0
    }

    fun size(): Int = mask + 1

    fun push(x: Float) {
        data[write] = x
        write = (write + 1) and mask
    }

    fun read(delay: Float): Float {
        val pos = (write - 1 + size()).toFloat() - delay
        val i = pos.toInt()
        val f = pos - i.toFloat()
        val a = data[i and mask]
        val b = data[(i + 1) and mask]
        return a + (b - a) * f
    }

    fun clear() {
        data.fill(0f)
    }
}

private class StageSplitter(sampleRate: Int) {
    private val n: Int = frameSize(sampleRate)
    private val hop: Int = n / 4
    private val fft = StageFft(n)
    private val window = FloatArray(n)
    private val voice = FloatArray(n / 2 + 1)
    private val inL = FloatArray(n)
    private val inR = FloatArray(n)
    private val acc = Array(BAND_COUNT) { FloatArray(n) }
    private val ready = Array(BAND_COUNT) { FloatArray(hop) }
    private val pLL = FloatArray(n / 2 + 1)
    private val pRR = FloatArray(n / 2 + 1)
    private val pLRre = FloatArray(n / 2 + 1)
    private val pLRim = FloatArray(n / 2 + 1)
    private val gCenter = FloatArray(n / 2 + 1)
    private val gAmbL = FloatArray(n / 2 + 1)
    private val gAmbR = FloatArray(n / 2 + 1)
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val outRe = Array(3) { FloatArray(n) }
    private val outIm = Array(3) { FloatArray(n) }
    private val alpha: Float
    private val beta: Float
    private val highL = Array(2) { StageBiquad() }
    private val highR = Array(2) { StageBiquad() }
    private val low = Array(2) { StageBiquad() }
    private val subDelay = FloatArray(n)
    private var pos = 0
    private var subPos = 0

    init {
        val fs = sampleRate.toFloat()
        for (i in 0 until n) {
            window[i] = sqrt(0.5f - 0.5f * cos(2f * STAGE_PI * i / n))
        }
        for (k in 0..n / 2) {
            voice[k] = voiceWeight(k * fs / n)
        }
        val hopSeconds = hop / fs
        alpha = exp(-hopSeconds / 0.04f)
        beta = exp(-hopSeconds / 0.02f)
        for (i in 0 until 2) {
            highL[i].highpass(fs, CROSSOVER)
            highR[i].highpass(fs, CROSSOVER)
            low[i].lowpass(fs, CROSSOVER)
        }
    }

    fun push(l: Float, r: Float, bands: FloatArray): Float {
        val hl = highL[1].run(highL[0].run(l))
        val hr = highR[1].run(highR[0].run(r))
        val lo = low[1].run(low[0].run((l + r) * 0.5f))
        inL[n - hop + pos] = hl
        inR[n - hop + pos] = hr
        for (b in 0 until BAND_COUNT) bands[b] = ready[b][pos]
        val sub = subDelay[subPos]
        subDelay[subPos] = lo
        subPos = if (subPos + 1 == n) 0 else subPos + 1
        if (++pos == hop) {
            frame()
            pos = 0
        }
        return sub
    }

    private fun frame() {
        val half = n / 2
        for (i in 0 until n) {
            re[i] = inL[i] * window[i]
            im[i] = inR[i] * window[i]
        }
        fft.run(re, im, false)

        val mask = n - 1
        val quarterPi = STAGE_PI / 4f
        for (k in 0..half) {
            val j = (n - k) and mask
            val lr = (re[k] + re[j]) * 0.5f
            val li = (im[k] - im[j]) * 0.5f
            val rr = (im[k] + im[j]) * 0.5f
            val ri = (re[j] - re[k]) * 0.5f

            val a = alpha
            val oneMinusA = 1f - a
            pLL[k] = a * pLL[k] + oneMinusA * (lr * lr + li * li)
            pRR[k] = a * pRR[k] + oneMinusA * (rr * rr + ri * ri)
            pLRre[k] = a * pLRre[k] + oneMinusA * (lr * rr + li * ri)
            pLRim[k] = a * pLRim[k] + oneMinusA * (li * rr - lr * ri)

            val sum = pLL[k] + pRR[k]
            val diff = pLL[k] - pRR[k]
            val cross = pLRre[k] * pLRre[k] + pLRim[k] * pLRim[k]
            val ambient = max(0f, (sum - sqrt(diff * diff + 4f * cross)) * 0.5f)
            val ambL = min(1f, ambient / (pLL[k] + TINY))
            val ambR = min(1f, ambient / (pRR[k] + TINY))
            val theta = 0.5f * atan2(2f * pLRre[k], diff)
            val pan = abs((theta - quarterPi) / quarterPi)
            val center = if (pan < CENTER_WIDTH) 0.5f + 0.5f * cos(STAGE_PI * pan / CENTER_WIDTH) else 0f

            val b = beta
            val oneMinusB = 1f - b
            gCenter[k] = b * gCenter[k] + oneMinusB * center
            gAmbL[k] = b * gAmbL[k] + oneMinusB * ambL
            gAmbR[k] = b * gAmbR[k] + oneMinusB * ambR

            val gC = gCenter[k]
            val gAL = gAmbL[k]
            val gAR = gAmbR[k]
            val plR = (1f - gAL) * lr
            val plI = (1f - gAL) * li
            val prR = (1f - gAR) * rr
            val prI = (1f - gAR) * ri
            val cR = gC * (plR + prR) * 0.5f
            val cI = gC * (plI + prI) * 0.5f
            val vk = voice[k]
            val oneMinusVk = 1f - vk

            // Pair 0: BandVocal (0) and BandCenter (1)
            run {
                val ar = cR * vk; val ai = cI * vk
                val br = cR * oneMinusVk; val bi = cI * oneMinusVk
                packBin(0, k, half, ar, ai, br, bi)
            }
            // Pair 1: BandLeft (2) and BandRight (3)
            run {
                val ar = plR - cR; val ai = plI - cI
                val br = prR - cR; val bi = prI - cI
                packBin(1, k, half, ar, ai, br, bi)
            }
            // Pair 2: BandAmbL (4) and BandAmbR (5)
            run {
                val ar = gAL * lr; val ai = gAL * li
                val br = gAR * rr; val bi = gAR * ri
                packBin(2, k, half, ar, ai, br, bi)
            }
        }

        val gain = 0.5f / n
        for (p in 0 until 3) {
            fft.run(outRe[p], outIm[p], true)
            val first = acc[p * 2]
            val second = acc[p * 2 + 1]
            val pRe = outRe[p]
            val pIm = outIm[p]
            for (i in 0 until n) {
                val w = window[i] * gain
                first[i] += pRe[i] * w
                second[i] += pIm[i] * w
            }
        }
        for (b in 0 until BAND_COUNT) {
            System.arraycopy(acc[b], 0, ready[b], 0, hop)
            System.arraycopy(acc[b], hop, acc[b], 0, n - hop)
            acc[b].fill(0f, n - hop, n)
        }
        System.arraycopy(inL, hop, inL, 0, n - hop)
        System.arraycopy(inR, hop, inR, 0, n - hop)
    }

    private fun packBin(p: Int, k: Int, half: Int, ar: Float, ai: Float, br: Float, bi: Float) {
        val oRe = outRe[p]
        val oIm = outIm[p]
        if (k == 0 || k == half) {
            oRe[k] = ar
            oIm[k] = br
        } else {
            oRe[k] = ar - bi
            oIm[k] = ai + br
            oRe[n - k] = ar + bi
            oIm[n - k] = br - ai
        }
    }

    fun clear() {
        pos = 0
        subPos = 0
        inL.fill(0f)
        inR.fill(0f)
        for (b in 0 until BAND_COUNT) {
            acc[b].fill(0f)
            ready[b].fill(0f)
        }
        pLL.fill(0f)
        pRR.fill(0f)
        pLRre.fill(0f)
        pLRim.fill(0f)
        gCenter.fill(0f)
        gAmbL.fill(0f)
        gAmbR.fill(0f)
        subDelay.fill(0f)
        for (i in 0 until 2) {
            highL[i].clear()
            highR[i].clear()
            low[i].clear()
        }
    }

    companion object {
        const val BAND_VOCAL = 0
        const val BAND_CENTER = 1
        const val BAND_LEFT = 2
        const val BAND_RIGHT = 3
        const val BAND_AMB_L = 4
        const val BAND_AMB_R = 5
        const val BAND_COUNT = 6

        private const val CROSSOVER = 90f
        private const val CENTER_WIDTH = 0.3f
        private const val TINY = 1e-12f

        private fun frameSize(fs: Int): Int = when {
            fs <= 50000 -> 1024
            fs <= 100000 -> 2048
            else -> 4096
        }

        private fun voiceWeight(f: Float): Float {
            fun ramp(x: Float): Float = 0.5f - 0.5f * cos(STAGE_PI * min(1f, max(0f, x)))
            return ramp((f - 120f) / 100f) * (1f - ramp((f - 7000f) / 3000f))
        }
    }
}

private class StageTail(private val fs: Float) {
    private val lines = Array(LINES) { StageRing((MAX_SECONDS * fs).toInt() + 8) }
    private val pre = StageRing((0.15f * fs).toInt() + 8)
    private val length = FloatArray(LINES)
    private val lengthTarget = FloatArray(LINES)
    private val feedback = FloatArray(LINES)
    private val feedbackTarget = FloatArray(LINES)
    private val damp = FloatArray(LINES)
    private val y = FloatArray(LINES)
    private val h = FloatArray(LINES)
    private var dampCoef = 0.5f
    private var dampTarget = 0.5f
    private var preDelay = 0f
    private var preTarget = 0f
    private var norm = 0f
    private var normTarget = 0f
    private var primed = false

    var left = 0f
        private set
    var right = 0f
        private set

    fun setRoom(width: Float, depth: Float, height: Float, absorption: Float, damping: Float) {
        val volume = width * depth * height
        val surface = 2f * (width * depth + width * height + depth * height)
        val freePath = 4f * volume / surface
        val rt60 = min(3.5f, max(0.15f, 0.161f * volume / (surface * max(0.02f, absorption))))
        val base = 0.025f + 3f * freePath / SPEED_OF_SOUND
        var meanSquare = 0f
        for (i in 0 until LINES) {
            val seconds = min(MAX_SECONDS - 0.01f, base * SPREAD[i])
            lengthTarget[i] = seconds * fs
            feedbackTarget[i] = 10f.pow(-3f * seconds / rt60)
            meanSquare += feedbackTarget[i] * feedbackTarget[i] / LINES
        }
        normTarget = sqrt(max(0f, 1f - meanSquare))
        dampTarget = onePole(fs, 12000f - 9500f * damping)
        preTarget = min(0.14f, freePath / SPEED_OF_SOUND) * fs
        if (!primed) {
            for (i in 0 until LINES) {
                length[i] = lengthTarget[i]
                feedback[i] = feedbackTarget[i]
            }
            norm = normTarget
            dampCoef = dampTarget
            preDelay = preTarget
            primed = true
        }
    }

    fun step(frames: Int) {
        val k = 1f - exp(-frames / (0.08f * fs))
        for (i in 0 until LINES) {
            length[i] += (lengthTarget[i] - length[i]) * k
            feedback[i] += (feedbackTarget[i] - feedback[i]) * k
        }
        norm += (normTarget - norm) * k
        dampCoef += (dampTarget - dampCoef) * k
        preDelay += (preTarget - preDelay) * k
    }

    fun run(input: Float) {
        pre.push(input)
        val x = pre.read(preDelay)
        for (i in 0 until LINES) {
            val raw = lines[i].read(length[i])
            damp[i] += (raw - damp[i]) * dampCoef
            y[i] = damp[i] * feedback[i]
            h[i] = y[i]
        }
        var span = 1
        while (span < LINES) {
            var i = 0
            while (i < LINES) {
                for (j in i until i + span) {
                    val a = h[j]
                    val b = h[j + span]
                    h[j] = a + b
                    h[j + span] = a - b
                }
                i += span * 2
            }
            span = span shl 1
        }
        for (i in 0 until LINES) {
            lines[i].push(x + h[i] * HADAMARD_SCALE + 1e-20f)
        }
        left = (y[0] - y[2] + y[4] - y[6] + y[1] * 0.5f) * norm
        right = (y[1] + y[3] - y[5] - y[7] + y[2] * 0.5f) * norm
    }

    fun clear() {
        for (line in lines) line.clear()
        pre.clear()
        damp.fill(0f)
    }

    companion object {
        private const val LINES = 8
        private const val MAX_SECONDS = 0.6f
        private const val HADAMARD_SCALE = 0.35355339f
        private val SPREAD = floatArrayOf(1.000f, 1.137f, 1.271f, 1.414f, 1.553f, 1.693f, 1.836f, 1.972f)
    }
}

internal class StageEngine(
    private val fs: Int,
    private val channels: Int,
) {
    private enum class Phase { STEADY, FADING_OUT, FADING_IN }

    private class Echo {
        val delay = FloatArray(2)
        val gain = FloatArray(2)
        val coef = floatArrayOf(1f, 1f)
        val state = FloatArray(2)
        val delayStep = FloatArray(2)
        val gainStep = FloatArray(2)
    }

    private class Voice {
        var dir = -1
        var oldDir = -1
        var fade = 1f
        val gain = FloatArray(2)
        val gainStep = FloatArray(2)
        var air = 1f
        val airState = FloatArray(2)
        var send = 0f
        var sendStep = 0f
        val pos = FloatArray(3)
        var placed = false
        var silent = true
        val echoes = Array(WALLS) { Echo() }
    }

    private class Band(fsFloat: Float) {
        val line = StageRing((0.35f * fsFloat).toInt())
        var hist = FloatArray(0)
        var histPos = 0
        var level = 0f
        var peak = 0f
        val copies = Array(COPIES) { Voice() }
    }

    private class SubOut {
        val pos = FloatArray(3)
        var placed = false
        val gain = FloatArray(2)
        val gainStep = FloatArray(2)
        val delay = FloatArray(2)
    }

    private val surround = channels > 2
    private val splitter: StageSplitter? = if (!surround) StageSplitter(fs) else null
    private val role = IntArray(8)
    private var hrtf: StageHrtf.HrtfSet? = null
    private val tail = StageTail(fs.toFloat())
    private val bands = Array(BAND_COUNT) { Band(fs.toFloat()) }
    private val subs = Array(COPIES) { SubOut() }
    private val subLine = StageRing((0.01f * fs).toInt() + 64)
    private var subLevel = 0f
    private var subPeak = 0f
    private val lfe = Array(2) { StageBiquad().apply { lowpass(fs.toFloat(), 120f) } }

    private val target = FloatArray(StageNative.ParamCount)
    private val room = floatArrayOf(4f, 5f, 2.7f)
    private val listener = FloatArray(4)
    private var master = 1f
    private var tailGain = 0f
    private val lastRoom = FloatArray(5)
    private var roomPlaced = false

    private var fresh = true
    private var wet = false
    private var mode = MODE_HEADPHONES
    private var phase = Phase.STEADY
    private var fadeGain = 1f
    private val fadeStep = 1f / (0.012f * fs)
    private val dirFadeStep = 1f / BLOCK

    private val mixL = FloatArray(BLOCK)
    private val mixR = FloatArray(BLOCK)
    private val frameFloats = FloatArray(channels)
    private val bandValues = FloatArray(BAND_COUNT)
    private val headVec = FloatArray(3)
    private var headDist = 0f
    private val roomTargetScratch = FloatArray(3)
    private val listenerTargetScratch = FloatArray(4)
    private val roomNowScratch = FloatArray(5)
    private val voiceTargetScratch = FloatArray(3)
    private val directScratch = FloatArray(2)
    private val imageScratch = FloatArray(3)
    private val echoDirScratch = FloatArray(3)
    private val echoDelaysScratch = FloatArray(2)
    private val echoGainsScratch = FloatArray(2)
    private val echoCutsScratch = FloatArray(2)
    private val subGainsScratch = FloatArray(2)
    private val panScratch = FloatArray(2)
    private val dotScratch = FloatArray(2)

    init {
        if (surround) rolesFor(channels, role)
    }

    fun setParams(params: FloatArray) {
        if (params.size != StageNative.ParamCount) return
        System.arraycopy(params, 0, target, 0, StageNative.ParamCount)
    }

    fun process(input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int): Boolean {
        val inBuf = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        inBuf.position(inputOffset)
        val outBuf = output.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        outBuf.position(0)

        var done = 0
        while (done < frames) {
            val n = min(BLOCK, frames - done)
            block(inBuf, outBuf, n)
            done += n
        }
        return !wet && phase == Phase.STEADY && target[StageNative.Enabled] < 0.5f
    }

    private fun block(inBuf: ByteBuffer, outBuf: ByteBuffer, frames: Int) {
        val want = target[StageNative.Enabled] > 0.5f
        val newMode = if (target[StageNative.Mode] > 0.5f) MODE_SPEAKERS else MODE_HEADPHONES
        if (fresh) {
            fresh = false
            wet = want
            mode = newMode
            if (wet) resetWet()
        } else if (phase == Phase.STEADY && (want != wet || (wet && newMode != mode))) {
            phase = Phase.FADING_OUT
        }

        if (wet) renderWet(inBuf, frames) else renderDry(inBuf, frames)

        for (i in 0 until frames) {
            if (phase == Phase.FADING_OUT) {
                fadeGain = max(0f, fadeGain - fadeStep)
            } else if (phase == Phase.FADING_IN) {
                fadeGain = min(1f, fadeGain + fadeStep)
                if (fadeGain >= 1f) phase = Phase.STEADY
            }
            outBuf.putShort(toPcm(mixL[i] * fadeGain))
            outBuf.putShort(toPcm(mixR[i] * fadeGain))
        }

        if (phase == Phase.FADING_OUT && fadeGain <= 0f) {
            if (want && !wet) resetWet()
            wet = want
            mode = newMode
            phase = Phase.FADING_IN
        }
    }

    private fun renderDry(inBuf: ByteBuffer, frames: Int) {
        val scale = 1f / 32768f
        if (!surround) {
            for (i in 0 until frames) {
                mixL[i] = inBuf.short * scale
                mixR[i] = inBuf.short * scale
            }
            return
        }
        for (i in 0 until frames) {
            var l = 0f
            var r = 0f
            for (c in 0 until channels) {
                val x = inBuf.short * scale
                when (role[c]) {
                    ROLE_LEFT -> l += x
                    ROLE_RIGHT -> r += x
                    ROLE_VOCAL -> {
                        l += 0.707f * x
                        r += 0.707f * x
                    }
                    ROLE_AMB_L -> l += 0.707f * x
                    ROLE_AMB_R -> r += 0.707f * x
                    ROLE_BACK -> {
                        l += 0.5f * x
                        r += 0.5f * x
                    }
                }
            }
            mixL[i] = l * 0.55f
            mixR[i] = r * 0.55f
        }
    }

    private fun readFrame(inBuf: ByteBuffer): Float {
        val scale = 1f / 32768f
        if (!surround) {
            val l = inBuf.short * scale
            val r = inBuf.short * scale
            return splitter!!.push(l, r, bandValues)
        }
        bandValues.fill(0f)
        var lfeSum = 0f
        for (c in 0 until channels) {
            val x = inBuf.short * scale
            when (role[c]) {
                ROLE_LEFT -> bandValues[StageSplitter.BAND_LEFT] += x
                ROLE_RIGHT -> bandValues[StageSplitter.BAND_RIGHT] += x
                ROLE_VOCAL -> bandValues[StageSplitter.BAND_VOCAL] += x
                ROLE_LFE -> lfeSum += x
                ROLE_AMB_L -> bandValues[StageSplitter.BAND_AMB_L] += x
                ROLE_AMB_R -> bandValues[StageSplitter.BAND_AMB_R] += x
                ROLE_BACK -> {
                    bandValues[StageSplitter.BAND_AMB_L] += 0.707f * x
                    bandValues[StageSplitter.BAND_AMB_R] += 0.707f * x
                }
            }
        }
        return lfe[1].run(lfe[0].run(lfeSum)) * 1.4f
    }

    private fun renderWet(inBuf: ByteBuffer, frames: Int) {
        if (hrtf == null) {
            val loadedSet = StageHrtf.hrtfFor(fs)
            if (loadedSet != null) {
                hrtf = loadedSet
                val histSize = loadedSet.taps * 2 + 2
                for (band in bands) {
                    band.hist = FloatArray(histSize)
                    band.histPos = 0
                    for (v in band.copies) v.dir = -1
                }
            }
        }
        place(frames)
        val set = hrtf
        val headphones = mode == MODE_HEADPHONES && set != null
        val taps = set?.taps ?: 0

        for (i in 0 until frames) {
            val sub = readFrame(inBuf)
            var l = 0f
            var r = 0f
            var send = 0f

            for (b in 0 until BAND_COUNT) {
                val band = bands[b]
                val x = bandValues[b]
                band.line.push(x)
                val histOffset = if (headphones) {
                    val hp = band.histPos
                    band.hist[hp] = x
                    band.hist[hp + taps] = x
                    band.histPos = if (hp + 1 == taps) 0 else hp + 1
                    hp + 1
                } else 0
                val ax = abs(x)
                if (ax > band.peak) band.peak = ax

                for (c in 0 until COPIES) {
                    val v = band.copies[c]
                    if (v.silent) continue
                    var yl = x
                    var yr = x
                    if (headphones && set != null) {
                        dot2(set.left, set.right, v.dir * taps, band.hist, histOffset, taps, dotScratch)
                        yl = dotScratch[0]
                        yr = dotScratch[1]
                        if (v.fade < 1f) {
                            dot2(set.left, set.right, v.oldDir * taps, band.hist, histOffset, taps, dotScratch)
                            val ol = dotScratch[0]
                            val orr = dotScratch[1]
                            yl = ol + (yl - ol) * v.fade
                            yr = orr + (yr - orr) * v.fade
                            v.fade = min(1f, v.fade + dirFadeStep)
                        }
                    }
                    v.gain[0] += v.gainStep[0]
                    v.gain[1] += v.gainStep[1]
                    v.airState[0] += (yl * v.gain[0] - v.airState[0]) * v.air
                    v.airState[1] += (yr * v.gain[1] - v.airState[1]) * v.air
                    l += v.airState[0]
                    r += v.airState[1]

                    for (w in 0 until WALLS) {
                        val e = v.echoes[w]
                        for (ear in 0..1) {
                            val s = band.line.read(e.delay[ear]) * e.gain[ear]
                            e.state[ear] += (s - e.state[ear]) * e.coef[ear]
                            e.delay[ear] += e.delayStep[ear]
                            e.gain[ear] += e.gainStep[ear]
                        }
                        l += e.state[0]
                        r += e.state[1]
                    }
                    v.send += v.sendStep
                    send += x * v.send
                }
            }

            subLine.push(sub)
            val aSub = abs(sub)
            if (aSub > subPeak) subPeak = aSub
            for (c in 0 until COPIES) {
                val s = subs[c]
                if (!s.placed) continue
                s.gain[0] += s.gainStep[0]
                s.gain[1] += s.gainStep[1]
                l += subLine.read(s.delay[0]) * s.gain[0]
                r += subLine.read(s.delay[1]) * s.gain[1]
            }

            tail.run(send)
            mixL[i] = (l + tail.left * tailGain) * master
            mixR[i] = (r + tail.right * tailGain) * master
        }
    }

    private fun toHead(world: FloatArray, outHead: FloatArray): Float {
        val vx = world[0] - listener[0]
        val vy = world[1] - listener[1]
        val vz = world[2] - listener[2]
        val yaw = listener[3] * STAGE_PI / 180f
        val c = cos(yaw)
        val s = sin(yaw)
        val hx = vx * c - vz * s
        val hz = vx * s + vz * c
        val dist = max(0.2f, sqrt(hx * hx + vy * vy + hz * hz))
        outHead[0] = hx / dist
        outHead[1] = vy / dist
        outHead[2] = hz / dist
        return dist
    }

    private fun place(frames: Int) {
        val p = target
        val fsFloat = fs.toFloat()
        val k = 1f - exp(-frames / (0.06f * fsFloat))
        roomTargetScratch[0] = max(1f, p[StageNative.RoomWidth])
        roomTargetScratch[1] = max(1f, p[StageNative.RoomDepth])
        roomTargetScratch[2] = max(1f, p[StageNative.RoomHeight])
        listenerTargetScratch[0] = p[StageNative.ListenerX]
        listenerTargetScratch[1] = p[StageNative.ListenerY]
        listenerTargetScratch[2] = p[StageNative.ListenerZ]
        listenerTargetScratch[3] = p[StageNative.ListenerYaw]
        if (!roomPlaced) {
            System.arraycopy(roomTargetScratch, 0, room, 0, 3)
            System.arraycopy(listenerTargetScratch, 0, listener, 0, 4)
            master = p[StageNative.Master]
            roomPlaced = true
        }
        for (i in 0 until 3) room[i] += (roomTargetScratch[i] - room[i]) * k
        for (i in 0 until 3) listener[i] += (listenerTargetScratch[i] - listener[i]) * k
        val turn = wrapDeg(listenerTargetScratch[3] - listener[3])
        listener[3] += turn * k
        master += (p[StageNative.Master] - master) * k
        tailGain += (p[StageNative.RoomAmount] * TAIL_LEVEL - tailGain) * k

        roomNowScratch[0] = room[0]
        roomNowScratch[1] = room[1]
        roomNowScratch[2] = room[2]
        roomNowScratch[3] = p[StageNative.Absorption]
        roomNowScratch[4] = p[StageNative.Damping]
        var moved = false
        for (i in 0 until 5) {
            if (abs(roomNowScratch[i] - lastRoom[i]) > 0.01f) {
                moved = true
                break
            }
        }
        if (moved) {
            tail.setRoom(roomNowScratch[0], roomNowScratch[1], roomNowScratch[2], roomNowScratch[3], roomNowScratch[4])
            System.arraycopy(roomNowScratch, 0, lastRoom, 0, 5)
        }
        tail.step(frames)

        val headphones = mode == MODE_HEADPHONES && hrtf != null
        for (b in 0 until BAND_COUNT) {
            val kind = if (b <= StageSplitter.BAND_RIGHT) b else KIND_AMBIENCE
            val oneSide = b != StageSplitter.BAND_VOCAL && b != StageSplitter.BAND_CENTER
            val band = bands[b]
            for (c in 0 until COPIES) {
                val base = StageNative.Objects + (kind * COPIES + c) * StageNative.ObjectStride
                voiceTargetScratch[0] = p[base]
                voiceTargetScratch[1] = p[base + 1]
                voiceTargetScratch[2] = p[base + 2]
                if (b == StageSplitter.BAND_AMB_L || b == StageSplitter.BAND_AMB_R) {
                    val spread = p[base + 4] * min(3f, room[0] * 0.35f) * (if (b == StageSplitter.BAND_AMB_L) -1f else 1f)
                    voiceTargetScratch[0] = min(room[0] * 0.5f, max(-room[0] * 0.5f, p[base] + spread))
                }
                placeVoice(band.copies[c], band, oneSide, voiceTargetScratch, p[base + 3], frames, headphones)
            }
        }
        for (c in 0 until COPIES) {
            val base = StageNative.Objects + (KIND_SUB * COPIES + c) * StageNative.ObjectStride
            voiceTargetScratch[0] = p[base]
            voiceTargetScratch[1] = p[base + 1]
            voiceTargetScratch[2] = p[base + 2]
            placeSub(subs[c], voiceTargetScratch, p[base + 3], frames, headphones)
        }
        for (band in bands) {
            band.level = max(band.peak, band.level * 0.93f)
            band.peak = 0f
        }
        subLevel = max(subPeak, subLevel * 0.93f)
        subPeak = 0f
    }

    private fun placeVoice(
        v: Voice,
        band: Band,
        fromOneSide: Boolean,
        targetPos: FloatArray,
        userGain: Float,
        frames: Int,
        headphones: Boolean,
    ) {
        if (userGain <= 0f && !v.placed) {
            v.silent = true
            return
        }
        val freshVoice = !v.placed
        val fsFloat = fs.toFloat()
        val k = 1f - exp(-frames / (0.06f * fsFloat))
        for (i in 0 until 3) {
            v.pos[i] = if (freshVoice) targetPos[i] else v.pos[i] + (targetPos[i] - v.pos[i]) * k
        }
        val distance = toHead(v.pos, headVec)
        val near = min(2.5f, max(0.06f, REF_DISTANCE / distance))
        val inv = 1f / frames

        val set = hrtf
        if (headphones && set != null) {
            val ears = if (fromOneSide) ONE_SIDE_TRIM else 1f
            val g = userGain * near * ears
            directScratch[0] = g
            directScratch[1] = g
            val dir = set.nearest(headVec[0], headVec[1], headVec[2])
            if (v.dir < 0 || freshVoice) {
                v.dir = dir
                v.fade = 1f
            } else if (dir != v.dir && v.fade >= 1f) {
                v.oldDir = v.dir
                v.dir = dir
                v.fade = 0f
            }
        } else {
            panGains(headVec[0], directScratch)
            val behind = if (headVec[2] < 0f) 1f + 0.3f * headVec[2] else 1f
            directScratch[0] *= userGain * near * behind
            directScratch[1] *= userGain * near * behind
        }

        v.air = onePole(fsFloat, 22000f / (1f + max(0f, distance - REF_DISTANCE) / 10f))

        val absorb = target[StageNative.Absorption]
        val damp = target[StageNative.Damping]
        val amount = target[StageNative.RoomAmount]
        val reflect = sqrt(max(0f, 1f - absorb))
        val wallCut = 16000f - 12500f * damp
        val maxDelay = (band.line.size() - 8).toFloat()
        val w = room[0]
        val d = room[1]
        val h = room[2]

        for (wall in 0 until WALLS) {
            imageScratch[0] = v.pos[0]
            imageScratch[1] = v.pos[1]
            imageScratch[2] = v.pos[2]
            when (wall) {
                0 -> imageScratch[0] = w - imageScratch[0]
                1 -> imageScratch[0] = -w - imageScratch[0]
                2 -> imageScratch[1] = -imageScratch[1]
                3 -> imageScratch[1] = 2f * h - imageScratch[1]
                4 -> imageScratch[2] = d - imageScratch[2]
                else -> imageScratch[2] = -d - imageScratch[2]
            }
            val far = toHead(imageScratch, echoDirScratch)
            val delay = min(maxDelay, max(0f, (far - distance) / SPEED_OF_SOUND * fsFloat))
            val gain = reflect * min(1.5f, REF_DISTANCE / far) * userGain * amount * ECHO_LEVEL
            echoDelaysScratch[0] = delay
            echoDelaysScratch[1] = delay
            echoCutsScratch[0] = wallCut
            echoCutsScratch[1] = wallCut
            if (headphones) {
                val side = abs(echoDirScratch[0])
                val farEar = if (echoDirScratch[0] >= 0f) 0 else 1
                echoDelaysScratch[farEar] = min(maxDelay, delay + HEAD_RADIUS_SECONDS * fsFloat * side)
                echoGainsScratch[0] = gain
                echoGainsScratch[1] = gain
                echoGainsScratch[farEar] *= 1f - 0.45f * side
                echoCutsScratch[farEar] *= 1f - 0.6f * side
            } else {
                panGains(echoDirScratch[0], panScratch)
                echoGainsScratch[0] = panScratch[0] * gain
                echoGainsScratch[1] = panScratch[1] * gain
            }
            val e = v.echoes[wall]
            for (ear in 0..1) {
                e.coef[ear] = onePole(fsFloat, echoCutsScratch[ear])
                if (freshVoice) {
                    e.delay[ear] = echoDelaysScratch[ear]
                    e.gain[ear] = 0f
                }
                e.delayStep[ear] = (echoDelaysScratch[ear] - e.delay[ear]) * inv
                e.gainStep[ear] = (echoGainsScratch[ear] - e.gain[ear]) * inv
            }
        }

        val send = userGain * near * amount * SEND_LEVEL
        if (freshVoice) {
            v.gain[0] = 0f
            v.gain[1] = 0f
            v.send = 0f
            for (e in v.echoes) {
                e.state[0] = 0f
                e.state[1] = 0f
            }
            v.airState[0] = 0f
            v.airState[1] = 0f
        }
        v.gainStep[0] = (directScratch[0] - v.gain[0]) * inv
        v.gainStep[1] = (directScratch[1] - v.gain[1]) * inv
        v.sendStep = (send - v.send) * inv
        v.placed = true
        v.silent = userGain <= 0f && v.gain[0] <= 1e-5f && v.gain[1] <= 1e-5f
        if (v.silent) v.placed = false
    }

    private fun placeSub(s: SubOut, targetPos: FloatArray, userGain: Float, frames: Int, headphones: Boolean) {
        val inv = 1f / frames
        if (userGain <= 0f && !s.placed) return
        val fsFloat = fs.toFloat()
        val k = 1f - exp(-frames / (0.06f * fsFloat))
        val freshSub = !s.placed
        for (i in 0 until 3) {
            s.pos[i] = if (freshSub) targetPos[i] else s.pos[i] + (targetPos[i] - s.pos[i]) * k
        }
        val distance = toHead(s.pos, headVec)
        val near = min(2f, max(0.1f, SUB_REF_DISTANCE / distance))
        if (headphones) {
            val side = abs(headVec[0])
            val farEar = if (headVec[0] >= 0f) 0 else 1
            subGainsScratch[0] = userGain * near
            subGainsScratch[1] = userGain * near
            subGainsScratch[farEar] *= 1f - 0.25f * side
            s.delay[farEar] = HEAD_RADIUS_SECONDS * fsFloat * side
            s.delay[1 - farEar] = 0f
        } else {
            panGains(headVec[0] * 0.6f, subGainsScratch)
            subGainsScratch[0] *= userGain * near
            subGainsScratch[1] *= userGain * near
            s.delay[0] = 0f
            s.delay[1] = 0f
        }
        if (freshSub) {
            s.gain[0] = 0f
            s.gain[1] = 0f
        }
        s.gainStep[0] = (subGainsScratch[0] - s.gain[0]) * inv
        s.gainStep[1] = (subGainsScratch[1] - s.gain[1]) * inv
        s.placed = true
        if (userGain <= 0f && s.gain[0] <= 1e-5f && s.gain[1] <= 1e-5f) s.placed = false
    }

    fun levels(out: FloatArray) {
        if (out.size < StageNative.Kinds) return
        for (b in 0..StageSplitter.BAND_RIGHT) out[b] = min(1f, bands[b].level)
        out[KIND_AMBIENCE] = min(1f, max(bands[StageSplitter.BAND_AMB_L].level, bands[StageSplitter.BAND_AMB_R].level))
        out[KIND_SUB] = min(1f, subLevel)
    }

    private fun resetWet() {
        splitter?.clear()
        val taps = hrtf?.taps ?: 0
        for (band in bands) {
            band.line.clear()
            band.hist = FloatArray(taps * 2 + 2)
            band.histPos = 0
            for (v in band.copies) {
                v.dir = -1
                v.fade = 1f
                v.placed = false
                v.silent = true
                v.gain[0] = 0f; v.gain[1] = 0f
                v.airState[0] = 0f; v.airState[1] = 0f
                for (e in v.echoes) {
                    e.state[0] = 0f
                    e.state[1] = 0f
                }
            }
        }
        for (s in subs) s.placed = false
        subLine.clear()
        for (f in lfe) f.clear()
        tail.clear()
        roomPlaced = false
    }

    fun clear() {
        fresh = true
        wet = false
        phase = Phase.STEADY
        fadeGain = 1f
        resetWet()
    }

    companion object {
        private const val BLOCK = 128
        private const val WALLS = 6
        private const val COPIES = StageNative.Copies
        private const val BAND_COUNT = StageSplitter.BAND_COUNT
        private const val KIND_AMBIENCE = 4
        private const val KIND_SUB = 5
        private const val MODE_HEADPHONES = 0
        private const val MODE_SPEAKERS = 1

        private const val REF_DISTANCE = 2f
        private const val SUB_REF_DISTANCE = 3f
        private const val HEAD_RADIUS_SECONDS = 0.00066f
        private const val ECHO_LEVEL = 0.7f
        private const val SEND_LEVEL = 0.35f
        private const val TAIL_LEVEL = 0.55f
        private const val KNEE = 0.9f
        private const val ONE_SIDE_TRIM = 0.7071f

        private const val ROLE_LEFT = 0
        private const val ROLE_RIGHT = 1
        private const val ROLE_VOCAL = 2
        private const val ROLE_LFE = 3
        private const val ROLE_AMB_L = 4
        private const val ROLE_AMB_R = 5
        private const val ROLE_BACK = 6

        private fun rolesFor(channels: Int, roles: IntArray) {
            val table = when (channels) {
                3 -> intArrayOf(ROLE_LEFT, ROLE_RIGHT, ROLE_VOCAL)
                4 -> intArrayOf(ROLE_LEFT, ROLE_RIGHT, ROLE_AMB_L, ROLE_AMB_R)
                5 -> intArrayOf(ROLE_LEFT, ROLE_RIGHT, ROLE_VOCAL, ROLE_AMB_L, ROLE_AMB_R)
                6 -> intArrayOf(ROLE_LEFT, ROLE_RIGHT, ROLE_VOCAL, ROLE_LFE, ROLE_AMB_L, ROLE_AMB_R)
                7 -> intArrayOf(ROLE_LEFT, ROLE_RIGHT, ROLE_VOCAL, ROLE_LFE, ROLE_BACK, ROLE_AMB_L, ROLE_AMB_R)
                else -> intArrayOf(ROLE_LEFT, ROLE_RIGHT, ROLE_VOCAL, ROLE_LFE, ROLE_AMB_L, ROLE_AMB_R, ROLE_AMB_L, ROLE_AMB_R)
            }
            for (c in 0 until min(channels, 8)) roles[c] = table[c]
        }

        private fun dot2(
            a: FloatArray,
            b: FloatArray,
            dirOffset: Int,
            x: FloatArray,
            histOffset: Int,
            n: Int,
            out: FloatArray,
        ) {
            var sumA = 0f
            var sumB = 0f
            for (i in 0 until n) {
                val xi = x[histOffset + i]
                sumA += a[dirOffset + i] * xi
                sumB += b[dirOffset + i] * xi
            }
            out[0] = sumA
            out[1] = sumB
        }

        private fun panGains(lateral: Float, out: FloatArray) {
            val pan = min(1f, max(-1f, 2f * lateral))
            out[0] = min(1f, 1f - pan)
            out[1] = min(1f, 1f + pan)
        }

        private fun wrapDeg(deg: Float): Float {
            var d = deg % 360f
            if (d > 180f) d -= 360f
            if (d < -180f) d += 360f
            return d
        }

        private fun toPcm(sample: Float): Short {
            var s = sample
            val a = abs(s)
            if (a > KNEE) {
                val shaped = KNEE + (1f - KNEE) * tanh((a - KNEE) / (1f - KNEE))
                s = if (s < 0f) -shaped else shaped
            }
            return (s * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

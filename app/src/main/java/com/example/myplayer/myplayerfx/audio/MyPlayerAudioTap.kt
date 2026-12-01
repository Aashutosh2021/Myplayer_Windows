package com.example.myplayer.myplayerfx.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the Audio Lab pictures listen to: the playback output folded to mono into a ring,
 * only filled while a page is looking (wanted) so playback pays nothing otherwise.
 */
object MyPlayerAudioTap {

    private const val RingSize = 1 shl 15
    private const val Mask = RingSize - 1

    /** audio is processed ahead of the speaker, so pictures read this far behind to line up with what is heard */
    private const val PlaybackLagSeconds = 0.2

    private val ring = FloatArray(RingSize)

    @Volatile private var writeIndex = 0L
    @Volatile var sampleRate = 44_100
        private set
    @Volatile private var lastWriteNanos = 0L

    @Volatile private var listeners = 0

    /** newest loudness-reduction the loudness engine applied (db, <= 0), for the FX meter */
    @Volatile var loudnessReductionDb = 0f

    fun listen() { synchronized(this) { listeners++ } }
    fun stopListening() { synchronized(this) { listeners = max(0, listeners - 1) } }

    val wanted: Boolean get() = listeners > 0

    /** whether music went through recently: pictures settle into their idle motion when not */
    val isLive: Boolean get() = System.nanoTime() - lastWriteNanos < 400_000_000L

    /** audio thread: folds a pcm16 interleaved buffer to mono into the ring, without moving the original buffer */
    fun feed(input: ByteBuffer, channels: Int, rate: Int) {
        if (!wanted || channels == 0 || rate <= 0) return
        lastWriteNanos = System.nanoTime()
        sampleRate = rate
        val dup = input.duplicate().order(ByteOrder.nativeOrder())
        val frames = dup.remaining() / (2 * channels)
        val inv = 1f / channels
        val scale = 1f / 32768f
        var w = writeIndex
        repeat(frames) {
            var sum = 0f
            for (c in 0 until channels) sum += dup.short * scale
            ring[(w and Mask.toLong()).toInt()] = sum * inv
            w++
        }
        writeIndex = w
    }

    /** copies the newest count samples into into, oldest first */
    fun read(into: FloatArray, count: Int = into.size): Boolean {
        if (!isLive) return false
        val lag = (sampleRate * PlaybackLagSeconds).toLong()
        val end = writeIndex - lag
        if (end < count) return false
        var r = end - count
        for (i in 0 until count) {
            into[i] = ring[(r and Mask.toLong()).toInt()]
            r++
        }
        return true
    }

    /** rms of the newest samples heard (scratch.size of them), 0..1 */
    fun level(scratch: FloatArray): Float {
        if (!read(scratch)) return 0f
        var sum = 0.0
        for (v in scratch) sum += v * v
        return sqrt(sum / scratch.size).toFloat().coerceIn(0f, 1f)
    }
}

/** turns the tap into a smoothed log-frequency spectrum (db) for the equalizer graph, runs on the ui frame clock where a 2048-point fft is well under a millisecond */
class SpectrumAnalyzer(private val bands: DoubleArray) {
    private val size = 2048
    private val samples = FloatArray(size)
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2.0 * PI * it / (size - 1)) }
    val levels = FloatArray(bands.size) { -90f }

    /** returns false (and lets the levels fall) when nothing is playing */
    fun update(): Boolean {
        val live = MyPlayerAudioTap.read(samples)
        if (!live) {
            for (i in levels.indices) levels[i] = max(-90f, levels[i] - 2.5f)
            return false
        }
        for (i in 0 until size) {
            re[i] = samples[i] * window[i]
            im[i] = 0.0
        }
        fft(re, im)
        val rate = MyPlayerAudioTap.sampleRate.toDouble()
        val binHz = rate / size
        val norm = 2.0 / (size * 0.5)
        for (b in bands.indices) {
            // each band spans halfway to its neighbours, at least one bin wide
            val lo = if (b == 0) bands[0] / 1.12 else sqrt(bands[b - 1] * bands[b])
            val hi = if (b == bands.lastIndex) bands[b] * 1.12 else sqrt(bands[b] * bands[b + 1])
            var from = (lo / binHz).toInt().coerceIn(1, size / 2 - 1)
            val to = (hi / binHz).toInt().coerceIn(from, size / 2 - 1)
            var peak = 0.0
            while (from <= to) {
                val m = sqrt(re[from] * re[from] + im[from] * im[from]) * norm
                if (m > peak) peak = m
                from++
            }
            val db = (20.0 * log10(max(peak, 1e-6))).toFloat()
            // quick to rise, slow to fall, like a meter
            levels[b] = if (db > levels[b]) levels[b] + (db - levels[b]) * 0.6f else max(db, levels[b] - 1.6f)
        }
        return true
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                val half = len / 2
                for (k in 0 until half) {
                    val ur = re[i + k]
                    val ui = im[i + k]
                    val vr = re[i + k + half] * cr - im[i + k + half] * ci
                    val vi = re[i + k + half] * ci + im[i + k + half] * cr
                    re[i + k] = ur + vr
                    im[i + k] = ui + vi
                    re[i + k + half] = ur - vr
                    im[i + k + half] = ui - vi
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }
}


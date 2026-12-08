package com.example.myplayer.stems.engine

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact, zero-dependency Radix-2 Short-Time Fourier Transform (STFT) and Inverse STFT (iSTFT)
 * matching Meta AI's Hybrid Transformer Demucs (`htdemucs.py` `_spec`, `_magnitude`, `_mask`, `_ispec`).
 *
 * Parameters matching `htdemucs`:
 * - `n_fft = 4096`, `hop_length = 1024` (`n_fft / 4`), periodic Hann window, `normalized = true` (`1 / sqrt(4096)`).
 * - Pre-padding: 1D reflection pad by `(1536, 1536 + ceil(L / 1024) * 1024 - L)` so frame centers align
 *   identically with the time-domain U-Net branch (`336` frames for `L = 343980`).
 * - Nyquist bin (`k = 2048`) dropped -> `2048` frequency bins, Complex-as-Channels (CaC) layout:
 *   `[L_real, L_imag, R_real, R_imag]` (`[1, 4, 2048, frames]`).
 * - Uses Stereo-in-One-Complex-FFT packing so both Left and Right channels are transformed in a single
 *   4096-point Cooley-Tukey butterfly pass, cutting FFT compute in half.
 */
internal class HtDemucsStft {

    companion object {
        const val N_FFT = 4096
        const val HOP_LENGTH = 1024
        const val FREQ_BINS = N_FFT / 2 // 2048 (Nyquist bin 2048 dropped)
        private const val HALF_FFT = N_FFT / 2
        private const val LOG2_N = 12
        private val ORTHO_SCALE = (1.0 / sqrt(N_FFT.toDouble())).toFloat() // 1 / 64

        // Periodic Hann window matching `torch.hann_window(4096, periodic=True)`
        private val HANN_WINDOW = FloatArray(N_FFT) { n ->
            (0.5 * (1.0 - cos(2.0 * PI * n / N_FFT))).toFloat()
        }

        private val HANN_SQ = FloatArray(N_FFT) { n ->
            val w = HANN_WINDOW[n]
            w * w
        }

        private val BIT_REV = IntArray(N_FFT) { i ->
            var x = i
            var r = 0
            for (b in 0 until LOG2_N) {
                r = (r shl 1) or (x and 1)
                x = x ushr 1
            }
            r
        }

        private val TWIDDLE_COS = FloatArray(HALF_FFT) { k ->
            cos(2.0 * PI * k / N_FFT).toFloat()
        }

        private val TWIDDLE_SIN = FloatArray(HALF_FFT) { k ->
            sin(2.0 * PI * k / N_FFT).toFloat()
        }

        fun frameCountForLength(length: Int): Int {
            require(length > 0) { "length must be positive" }
            return ceil(length.toDouble() / HOP_LENGTH).toInt()
        }

        /**
         * Reflect-pads a 1D signal `src[0 until length]` by `(padLeft, padRight)` into `dst`,
         * matching `torch.nn.functional.pad(..., mode='reflect')` / Demucs `pad1d`.
         */
        fun reflectPad1d(
            src: FloatArray,
            length: Int,
            padLeft: Int,
            padRight: Int,
            dst: FloatArray
        ): Int {
            val total = padLeft + length + padRight
            if (length <= 1) {
                val v = if (length == 1) src[0] else 0f
                for (i in 0 until total) dst[i] = v
                return total
            }
            val maxIdx = length - 1
            for (i in 0 until padLeft) {
                dst[i] = src[reflectIndex(i - padLeft, maxIdx)]
            }
            System.arraycopy(src, 0, dst, padLeft, length)
            for (i in 0 until padRight) {
                dst[padLeft + length + i] = src[reflectIndex(length + i, maxIdx)]
            }
            return total
        }

        private fun reflectIndex(idx: Int, maxIdx: Int): Int {
            var k = idx
            while (k < 0 || k > maxIdx) {
                if (k < 0) k = -k
                if (k > maxIdx) k = 2 * maxIdx - k
            }
            return k
        }

        /**
         * IEEE-754 binary16 (FP16) -> binary32 (FP32) conversion for ONNX `FLOAT16` tensors.
         */
        fun float16ToFloat32(halfBits: Short): Float {
            val h = halfBits.toInt() and 0xFFFF
            val sign = (h and 0x8000) shl 16
            val exp = (h ushr 10) and 0x1F
            val mant = h and 0x03FF
            val bits = when (exp) {
                0 -> {
                    if (mant == 0) {
                        sign
                    } else {
                        var m = mant
                        var e = -14 + 127
                        while ((m and 0x0400) == 0) {
                            m = m shl 1
                            e--
                        }
                        m = m and 0x03FF
                        sign or (e shl 23) or (m shl 13)
                    }
                }
                0x1F -> sign or 0x7F800000 or (mant shl 13)
                else -> sign or ((exp - 15 + 127) shl 23) or (mant shl 13)
            }
            return Float.fromBits(bits)
        }

        /**
         * IEEE-754 binary32 (FP32) -> binary16 (FP16) round-to-nearest-even conversion.
         */
        fun float32ToFloat16(value: Float): Short {
            val fbits = value.toRawBits()
            val sign = (fbits ushr 16) and 0x8000
            val exp = ((fbits ushr 23) and 0xFF) - 127 + 15
            var mant = fbits and 0x007FFFFF

            if ((fbits ushr 23) and 0xFF == 0xFF) {
                return (sign or 0x7C00 or if (mant != 0) 0x0200 else 0).toShort()
            }
            if (exp <= 0) {
                if (exp < -10) return sign.toShort()
                mant = mant or 0x00800000
                val shift = 14 - exp
                val halfMant = mant ushr shift
                val roundBit = 1 shl (shift - 1)
                val rem = mant and ((1 shl shift) - 1)
                val rounded = if (rem > roundBit || (rem == roundBit && (halfMant and 1) != 0)) {
                    halfMant + 1
                } else {
                    halfMant
                }
                return (sign or rounded).toShort()
            }
            if (exp >= 31) {
                return (sign or 0x7C00).toShort()
            }
            val halfMant = mant ushr 13
            val rem = mant and 0x1FFF
            val rounded = if (rem > 0x1000 || (rem == 0x1000 && (halfMant and 1) != 0)) {
                halfMant + 1
            } else {
                halfMant
            }
            var outExp = exp
            var outMant = rounded
            if (outMant >= 0x0400) {
                outMant = 0
                outExp++
                if (outExp >= 31) return (sign or 0x7C00).toShort()
            }
            return (sign or (outExp shl 10) or outMant).toShort()
        }
    }

    // Reusable scratch buffers (not thread-shared; one instance per separation session)
    private val fftRe = FloatArray(N_FFT)
    private val fftIm = FloatArray(N_FFT)
    private var padBufL = FloatArray(0)
    private var padBufR = FloatArray(0)
    private var olaL = FloatArray(0)
    private var olaR = FloatArray(0)
    private var nolaDenom = FloatArray(0)
    private var cachedDenomFrames = -1

    /**
     * Computes HTDemucs Complex-as-Channels spectrogram `outMag` of shape `[1, 4, 2048, frames]`
     * (`[L_re, L_im, R_re, R_im]`) from stereo planar arrays `left[0 until length]` and `right[0 until length]`.
     */
    fun computeCaCSpectrogram(
        left: FloatArray,
        right: FloatArray,
        length: Int,
        outMag: FloatArray
    ): Int {
        val le = frameCountForLength(length)
        val pad = (HOP_LENGTH / 2) * 3 // 1536
        val padRight = pad + le * HOP_LENGTH - length
        val paddedLen = pad + length + padRight // For 343980 -> 347136

        if (padBufL.size < paddedLen) {
            padBufL = FloatArray(paddedLen)
            padBufR = FloatArray(paddedLen)
        }
        reflectPad1d(left, length, pad, padRight, padBufL)
        reflectPad1d(right, length, pad, padRight, padBufR)

        val planeStride = FREQ_BINS * le
        val lImBase = planeStride
        val rReBase = 2 * planeStride
        val rImBase = 3 * planeStride

        val re = fftRe
        val im = fftIm
        val win = HANN_WINDOW
        val pL = padBufL
        val pR = padBufR

        for (m in 0 until le) {
            val base = m * HOP_LENGTH
            for (n in 0 until N_FFT) {
                val w = win[n]
                val rev = BIT_REV[n]
                re[rev] = pL[base + n] * w
                im[rev] = pR[base + n] * w
            }
            fftRadix2BitReversed(re, im, inverse = false)

            // Unpack L and R spectra from single complex FFT of (L + j*R)
            outMag[m] = re[0]
            outMag[lImBase + m] = 0f
            outMag[rReBase + m] = im[0]
            outMag[rImBase + m] = 0f

            for (k in 1 until FREQ_BINS) {
                val nk = N_FFT - k
                val rk = re[k]
                val ik = im[k]
                val rnk = re[nk]
                val ink = im[nk]

                val idx = k * le + m
                outMag[idx] = 0.5f * (rk + rnk)
                outMag[lImBase + idx] = 0.5f * (ik - ink)
                outMag[rReBase + idx] = 0.5f * (ik + ink)
                outMag[rImBase + idx] = 0.5f * (rnk - rk)
            }
        }
        return le
    }

    /**
     * Reconstructs stereo time-domain waveform `outLeft[0 until length]` and `outRight[0 until length]`
     * for one stem `stemIndex` (`0..3`) from `spec` of shape `[1, numStems, 4, 2048, frames]`,
     * matching `htdemucs._mask(cac=True)` + `htdemucs._ispec(..., length)`.
     */
    fun inverseCaCSpectrogramStem(
        spec: FloatArray,
        stemIndex: Int,
        frames: Int,
        length: Int,
        outLeft: FloatArray,
        outRight: FloatArray,
        addToExisting: Boolean = false
    ) {
        val totalFramesPadded = frames + 4 // F.pad(z, (2, 2))
        val olaLen = N_FFT + (totalFramesPadded - 1) * HOP_LENGTH
        ensureInverseBuffers(totalFramesPadded, olaLen)

        olaL.fill(0f, 0, olaLen)
        olaR.fill(0f, 0, olaLen)

        val planeStride = FREQ_BINS * frames
        val stemBase = stemIndex * 4 * planeStride
        val lReBase = stemBase
        val lImBase = stemBase + planeStride
        val rReBase = stemBase + 2 * planeStride
        val rImBase = stemBase + 3 * planeStride

        val re = fftRe
        val im = fftIm
        val win = HANN_WINDOW
        val accL = olaL
        val accR = olaR

        for (m in 0 until frames) {
            re[0] = spec[lReBase + m]
            im[0] = spec[rReBase + m]
            val revNyquist = BIT_REV[HALF_FFT]
            re[revNyquist] = 0f
            im[revNyquist] = 0f

            for (k in 1 until FREQ_BINS) {
                val idx = k * frames + m
                val lRe = spec[lReBase + idx]
                val lIm = spec[lImBase + idx]
                val rRe = spec[rReBase + idx]
                val rIm = spec[rImBase + idx]

                val revK = BIT_REV[k]
                re[revK] = lRe - rIm
                im[revK] = lIm + rRe

                val revNk = BIT_REV[N_FFT - k]
                re[revNk] = lRe + rIm
                im[revNk] = -lIm + rRe
            }

            fftRadix2BitReversed(re, im, inverse = true)

            val base = (m + 2) * HOP_LENGTH
            for (n in 0 until N_FFT) {
                val w = win[n]
                accL[base + n] += re[n] * w
                accR[base + n] += im[n] * w
            }
        }

        val trimOffset = (N_FFT / 2) + ((HOP_LENGTH / 2) * 3) // 2048 + 1536 = 3584
        val denom = nolaDenom
        if (addToExisting) {
            for (i in 0 until length) {
                val p = trimOffset + i
                val invD = denom[p]
                outLeft[i] += accL[p] * invD
                outRight[i] += accR[p] * invD
            }
        } else {
            for (i in 0 until length) {
                val p = trimOffset + i
                val invD = denom[p]
                outLeft[i] = accL[p] * invD
                outRight[i] = accR[p] * invD
            }
        }
    }

    private fun ensureInverseBuffers(totalFramesPadded: Int, olaLen: Int) {
        if (olaL.size < olaLen) {
            olaL = FloatArray(olaLen)
            olaR = FloatArray(olaLen)
        }
        if (cachedDenomFrames != totalFramesPadded || nolaDenom.size < olaLen) {
            val den = FloatArray(olaLen)
            for (t in 0 until totalFramesPadded) {
                val base = t * HOP_LENGTH
                for (n in 0 until N_FFT) {
                    den[base + n] += HANN_SQ[n]
                }
            }
            for (i in 0 until olaLen) {
                val d = den[i]
                den[i] = if (d > 1e-8f) 1f / d else 0f
            }
            nolaDenom = den
            cachedDenomFrames = totalFramesPadded
        }
    }

    private fun fftRadix2BitReversed(re: FloatArray, im: FloatArray, inverse: Boolean) {
        var b = 0
        if (inverse) {
            while (b < N_FFT) {
                val r0 = re[b]; val i0 = im[b]
                val r1 = re[b + 1]; val i1 = im[b + 1]
                val r2 = re[b + 2]; val i2 = im[b + 2]
                val r3 = re[b + 3]; val i3 = im[b + 3]

                val a0r = r0 + r1; val a0i = i0 + i1
                val a1r = r0 - r1; val a1i = i0 - i1
                val a2r = r2 + r3; val a2i = i2 + i3
                val a3r = r2 - r3; val a3i = i2 - i3

                re[b] = a0r + a2r; im[b] = a0i + a2i
                re[b + 2] = a0r - a2r; im[b + 2] = a0i - a2i
                re[b + 1] = a1r - a3i; im[b + 1] = a1i + a3r
                re[b + 3] = a1r + a3i; im[b + 3] = a1i - a3r
                b += 4
            }
        } else {
            while (b < N_FFT) {
                val r0 = re[b]; val i0 = im[b]
                val r1 = re[b + 1]; val i1 = im[b + 1]
                val r2 = re[b + 2]; val i2 = im[b + 2]
                val r3 = re[b + 3]; val i3 = im[b + 3]

                val a0r = r0 + r1; val a0i = i0 + i1
                val a1r = r0 - r1; val a1i = i0 - i1
                val a2r = r2 + r3; val a2i = i2 + i3
                val a3r = r2 - r3; val a3i = i2 - i3

                re[b] = a0r + a2r; im[b] = a0i + a2i
                re[b + 2] = a0r - a2r; im[b + 2] = a0i - a2i
                re[b + 1] = a1r + a3i; im[b + 1] = a1i - a3r
                re[b + 3] = a1r - a3i; im[b + 3] = a1i + a3r
                b += 4
            }
        }

        var len = 8
        while (len <= N_FFT) {
            val half = len ushr 1
            val step = N_FFT / len
            var base = 0
            if (inverse) {
                while (base < N_FFT) {
                    for (m in 0 until half) {
                        val r = m * step
                        val wRe = TWIDDLE_COS[r]
                        val wIm = TWIDDLE_SIN[r]
                        val u = base + m
                        val v = u + half
                        val vr = re[v]
                        val vi = im[v]
                        val tRe = vr * wRe - vi * wIm
                        val tIm = vr * wIm + vi * wRe
                        val ur = re[u]
                        val ui = im[u]
                        re[v] = ur - tRe
                        im[v] = ui - tIm
                        re[u] = ur + tRe
                        im[u] = ui + tIm
                    }
                    base += len
                }
            } else {
                while (base < N_FFT) {
                    for (m in 0 until half) {
                        val r = m * step
                        val wRe = TWIDDLE_COS[r]
                        val wIm = -TWIDDLE_SIN[r]
                        val u = base + m
                        val v = u + half
                        val vr = re[v]
                        val vi = im[v]
                        val tRe = vr * wRe - vi * wIm
                        val tIm = vr * wIm + vi * wRe
                        val ur = re[u]
                        val ui = im[u]
                        re[v] = ur - tRe
                        im[v] = ui - tIm
                        re[u] = ur + tRe
                        im[u] = ui + tIm
                    }
                    base += len
                }
            }
            len = len shl 1
        }

        val scale = ORTHO_SCALE
        for (i in 0 until N_FFT) {
            re[i] *= scale
            im[i] *= scale
        }
    }
}

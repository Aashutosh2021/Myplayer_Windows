package com.example.myplayer.stems.engine

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.util.Log
import com.example.myplayer.stems.data.StemAudioDecoder
import com.example.myplayer.stems.model.StemModelTier
import com.example.myplayer.stems.model.StemType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos

/**
 * Memory-bounded, studio-grade Windows Desktop 4-Stem Separation inference engine powered by ONNX Runtime JVM.
 *
 * Features:
 * 1. **Dual-Branch HTDemucs Support**: Handles both time-domain waveform and Complex-as-Channels (CaC)
 *    STFT spectrogram branches with exact PyTorch-parity reflection padding & NOLA reconstruction.
 * 2. **Desktop-Tuned Multi-Core CPU Execution**: Scales intra-op thread count to the PC's CPU cores,
 *    enables denormal-as-zero (`session.set_denormal_as_zero = "1"`), and falls back automatically to
 *    low-RAM `NO_OPT` mode on 4 GB machines.
 * 3. **Lossless 32-Bit IEEE Float Streaming OLA + Official Meta Demucs `refMean`/`refStd` Calibration**.
 */
@Singleton
class OnnxStemSeparator @Inject constructor(
    @Suppress("UNUSED_PARAMETER") private val context: Context
) {
    companion object {
        private const val TAG = "OnnxStemSeparator"

        // Standard Demucs/HTDemucs 4-stem output channel order: 0=drums, 1=bass, 2=other, 3=vocals
        internal val DEMUCS_STEM_ORDER = arrayOf(
            StemType.DRUMS,
            StemType.BASS,
            StemType.OTHER,
            StemType.VOCALS
        )

        internal fun buildRaisedCosineWindow(chunkFrames: Int, overlapFrames: Int): FloatArray {
            val w = FloatArray(chunkFrames) { 1f }
            val fade = overlapFrames.coerceAtMost(chunkFrames / 2)
            if (fade <= 1) return w
            for (i in 0 until fade) {
                val t = (0.5 * (1.0 - cos(PI * i / (fade - 1)))).toFloat().coerceIn(0.001f, 1f)
                w[i] = t
                w[chunkFrames - 1 - i] = (1f - t).coerceIn(0.001f, 1f)
            }
            w[fade - 1] = 1f
            w[chunkFrames - fade] = 1f
            return w
        }

        internal fun computeTotalChunks(totalFrames: Long, chunkFrames: Int, hopFrames: Int): Int {
            if (totalFrames <= chunkFrames.toLong()) return 1
            val remaining = (totalFrames - chunkFrames.toLong()).toDouble()
            return 1 + ceil(remaining / hopFrames.toDouble()).toInt()
        }

        /**
         * Pure streaming disk-backed Overlap-Add pipeline: reads stereo `Float32` frames from [pcmFile],
         * applies Demucs unit-variance calibration (`refMean`, `refStd`), invokes [inferChunk] on each
         * `chunkFrames` window, and writes 4 phase-locked 32-bit IEEE Float WAV files into [outputDir].
         */
        internal suspend fun runStreamingOverlapAdd(
            pcmFile: File,
            totalFrames: Long,
            sampleRateHz: Int,
            chunkFrames: Int,
            overlapFrames: Int,
            outputDir: File,
            refMean: Float = 0f,
            refStd: Float = 1f,
            useFloat32Wav: Boolean = true,
            onChunkProgress: (completedChunks: Int, totalChunks: Int) -> Unit,
            inferChunk: (
                chunkLeft: FloatArray,
                chunkRight: FloatArray,
                outStemLeft: Array<FloatArray>,
                outStemRight: Array<FloatArray>
            ) -> Unit
        ): LinkedHashMap<StemType, File> {
            require(totalFrames > 0L) { "Decoded audio is empty" }
            val safeOverlap = overlapFrames.coerceIn(0, chunkFrames / 2)
            val hopFrames = (chunkFrames - safeOverlap).coerceAtLeast(1)
            val totalChunks = computeTotalChunks(totalFrames, chunkFrames, hopFrames)
            val window = buildRaisedCosineWindow(chunkFrames, safeOverlap)

            val cleanRefStd = if (refStd.isFinite() && refStd > 1e-4f) refStd else 1f
            val invRefStd = 1f / cleanRefStd
            val cleanRefMean = if (refMean.isFinite()) refMean else 0f

            outputDir.mkdirs()
            val writers = LinkedHashMap<StemType, StemAudioDecoder.WavStreamWriter>(4)
            val outFiles = LinkedHashMap<StemType, File>(4)

            val chunkLeft = FloatArray(chunkFrames)
            val chunkRight = FloatArray(chunkFrames)
            val inferOutL = Array(4) { FloatArray(chunkFrames) }
            val inferOutR = Array(4) { FloatArray(chunkFrames) }

            val accL = Array(4) { FloatArray(chunkFrames) }
            val accR = Array(4) { FloatArray(chunkFrames) }
            val accW = FloatArray(chunkFrames)

            val batchFrames = 16384
            val ioBytes = ByteArray(batchFrames * 8)
            val ioByteBuf = ByteBuffer.wrap(ioBytes).order(ByteOrder.LITTLE_ENDIAN)
            val ioFloats = FloatArray(batchFrames * 2)

            try {
                for (stem in DEMUCS_STEM_ORDER) {
                    val target = File(outputDir, stem.fileName)
                    outFiles[stem] = target
                    writers[stem] = StemAudioDecoder.WavStreamWriter(
                        targetFile = target,
                        sampleRateHz = sampleRateHz,
                        expectedTotalFrames = totalFrames,
                        useFloat32 = useFloat32Wav
                    )
                }

                onChunkProgress(0, totalChunks)

                RandomAccessFile(pcmFile, "r").use { raf ->
                    for (chunkIdx in 0 until totalChunks) {
                        coroutineContext.ensureActive()

                        val startFrame = chunkIdx.toLong() * hopFrames.toLong()
                        val validFrames = minOf(chunkFrames.toLong(), totalFrames - startFrame)
                            .coerceAtLeast(0L)
                            .toInt()
                        if (validFrames <= 0) break

                        raf.seek(startFrame * 8L)
                        var readSoFar = 0
                        while (readSoFar < validFrames) {
                            val batch = minOf(batchFrames, validFrames - readSoFar)
                            val bytesToRead = batch * 8
                            var got = 0
                            while (got < bytesToRead) {
                                val r = raf.read(ioBytes, got, bytesToRead - got)
                                if (r <= 0) break
                                got += r
                            }
                            val actualFrames = got / 8
                            if (actualFrames <= 0) break
                            ioByteBuf.position(0)
                            ioByteBuf.limit(actualFrames * 8)
                            ioByteBuf.asFloatBuffer().get(ioFloats, 0, actualFrames * 2)
                            for (i in 0 until actualFrames) {
                                chunkLeft[readSoFar + i] = (ioFloats[i * 2] - cleanRefMean) * invRefStd
                                chunkRight[readSoFar + i] = (ioFloats[i * 2 + 1] - cleanRefMean) * invRefStd
                            }
                            readSoFar += actualFrames
                            if (actualFrames < batch) break
                        }

                        if (readSoFar < chunkFrames) {
                            if (readSoFar <= 1) {
                                val fillL = if (readSoFar == 1) chunkLeft[0] else 0f
                                val fillR = if (readSoFar == 1) chunkRight[0] else 0f
                                chunkLeft.fill(fillL, readSoFar, chunkFrames)
                                chunkRight.fill(fillR, readSoFar, chunkFrames)
                            } else {
                                val maxIdx = readSoFar - 1
                                for (p in readSoFar until chunkFrames) {
                                    var k = p
                                    while (k < 0 || k > maxIdx) {
                                        if (k < 0) k = -k
                                        if (k > maxIdx) k = 2 * maxIdx - k
                                    }
                                    chunkLeft[p] = chunkLeft[k]
                                    chunkRight[p] = chunkRight[k]
                                }
                            }
                        }

                        for (s in 0 until 4) {
                            inferOutL[s].fill(0f)
                            inferOutR[s].fill(0f)
                        }

                        inferChunk(chunkLeft, chunkRight, inferOutL, inferOutR)

                        val isLastChunk = (chunkIdx == totalChunks - 1)
                        for (i in 0 until validFrames) {
                            val w = if (isLastChunk && i >= safeOverlap) 1f else window[i]
                            accW[i] += w
                            for (s in 0 until 4) {
                                val l = inferOutL[s][i]
                                val r = inferOutR[s][i]
                                if (l.isFinite()) accL[s][i] += l * w
                                if (r.isFinite()) accR[s][i] += r * w
                            }
                        }

                        val flushFrames = if (isLastChunk) validFrames else hopFrames
                        for (s in 0 until 4) {
                            val stem = DEMUCS_STEM_ORDER[s]
                            writers[stem]!!.writeNormalizedChunk(
                                accL = accL[s],
                                accR = accR[s],
                                accW = accW,
                                count = flushFrames,
                                outputScale = cleanRefStd
                            )
                        }

                        if (!isLastChunk) {
                            val carry = chunkFrames - hopFrames
                            if (carry > 0) {
                                System.arraycopy(accW, hopFrames, accW, 0, carry)
                                accW.fill(0f, carry, chunkFrames)
                                for (s in 0 until 4) {
                                    System.arraycopy(accL[s], hopFrames, accL[s], 0, carry)
                                    accL[s].fill(0f, carry, chunkFrames)
                                    System.arraycopy(accR[s], hopFrames, accR[s], 0, carry)
                                    accR[s].fill(0f, carry, chunkFrames)
                                }
                            } else {
                                accW.fill(0f)
                                for (s in 0 until 4) {
                                    accL[s].fill(0f)
                                    accR[s].fill(0f)
                                }
                            }
                        }

                        onChunkProgress(chunkIdx + 1, totalChunks)
                    }
                }

                val orderedResult = LinkedHashMap<StemType, File>(4)
                for (stem in StemType.ORDERED) {
                    writers[stem]!!.finishAndCommit()
                    orderedResult[stem] = outFiles[stem]!!
                }
                return orderedResult
            } finally {
                writers.values.forEach { runCatching { it.close() } }
            }
        }
    }

    data class SeparatedWavResult(
        val sampleRateHz: Int,
        val durationMs: Long,
        val stemFiles: Map<StemType, File>
    )

    private data class InputPortSpec(
        val name: String,
        val type: OnnxJavaType,
        val shape: LongArray
    )

    suspend fun separateToWavFiles(
        modelFile: File,
        tier: StemModelTier,
        decodedPcm: StemAudioDecoder.DecodedPcmFile,
        outputDir: File,
        availRamMb: Int = 4096,
        onChunkProgress: (completedChunks: Int, totalChunks: Int) -> Unit
    ): SeparatedWavResult = withContext(Dispatchers.Default) {
        if (!modelFile.exists() || modelFile.length() <= 0L) {
            throw IllegalStateException("ONNX stem model file missing: ${modelFile.name}")
        }
        if (decodedPcm.frameCount <= 0L || !decodedPcm.file.exists()) {
            throw IllegalArgumentException("Decoded PCM stream is empty")
        }

        val env = OrtEnvironment.getEnvironment()
        var session: OrtSession? = null

        try {
            session = openSessionWithLowMemoryFallback(env, modelFile, tier, availRamMb)

            val inputSpecs = session.inputInfo.map { (name, nodeInfo) ->
                val ti = nodeInfo.info as? TensorInfo
                    ?: throw IllegalStateException("Unsupported non-tensor ONNX input: $name")
                InputPortSpec(name = name, type = ti.type, shape = ti.shape)
            }
            if (inputSpecs.isEmpty()) {
                throw IllegalStateException("ONNX model declares 0 inputs")
            }

            val specInput = inputSpecs.firstOrNull { spec ->
                spec.shape.size == 4 ||
                    spec.name.contains("mag", ignoreCase = true) ||
                    spec.name.contains("spec", ignoreCase = true) ||
                    spec.name.contains("stft", ignoreCase = true)
            }

            val waveInput = inputSpecs.firstOrNull { it !== specInput && it.shape.size == 3 }
                ?: inputSpecs.firstOrNull { it !== specInput }

            val channelsFirst = waveInput?.let { wi ->
                wi.shape.size >= 3 && wi.shape[1] == 2L
            } ?: true

            val modelFixedSamples = waveInput?.let { wi ->
                when {
                    wi.shape.size >= 3 && channelsFirst && wi.shape[2] > 0L -> wi.shape[2].toInt()
                    wi.shape.size >= 3 && !channelsFirst && wi.shape[1] > 0L -> wi.shape[1].toInt()
                    else -> -1
                }
            } ?: -1

            val chunkFrames = if (modelFixedSamples > 0) {
                modelFixedSamples
            } else {
                (tier.segmentSeconds * tier.sampleRateHz).toInt()
                    .coerceIn(tier.sampleRateHz * 2, tier.sampleRateHz * 15)
            }
            val overlapFrames = (chunkFrames * tier.overlapRatio.coerceIn(0.05f, 0.45f)).toInt()

            val waveElemBytes = if (waveInput?.type == OnnxJavaType.FLOAT16) 2 else 4
            val waveDirectBuf = if (waveInput != null) {
                ByteBuffer.allocateDirect(chunkFrames * 2 * waveElemBytes).order(ByteOrder.nativeOrder())
            } else {
                null
            }

            val stft = if (specInput != null) HtDemucsStft() else null
            val specFrames = if (specInput != null) {
                val fixedFrames = specInput.shape.getOrNull(3)?.toInt() ?: -1
                if (fixedFrames > 0) fixedFrames else HtDemucsStft.frameCountForLength(chunkFrames)
            } else {
                0
            }
            val specFloatCount = if (specInput != null) 4 * HtDemucsStft.FREQ_BINS * specFrames else 0
            val specScratchFloats = if (specInput != null) FloatArray(specFloatCount) else null
            val specElemBytes = if (specInput?.type == OnnxJavaType.FLOAT16) 2 else 4
            val specDirectBuf = if (specInput != null) {
                ByteBuffer.allocateDirect(specFloatCount * specElemBytes).order(ByteOrder.nativeOrder())
            } else {
                null
            }

            val singleStemSpecScratch = if (specInput != null) FloatArray(specFloatCount) else FloatArray(0)
            val singleStemWaveScratch = FloatArray(chunkFrames * 2)

            Log.i(
                TAG,
                "4-stem desktop ONNX session ready (${tier.fileName}): frames=${decodedPcm.frameCount}, " +
                    "chunk=$chunkFrames, overlap=$overlapFrames, availRam=${availRamMb}MB, refStd=${decodedPcm.refStd}"
            )

            val activeSession = session
            val stemFiles = runStreamingOverlapAdd(
                pcmFile = decodedPcm.file,
                totalFrames = decodedPcm.frameCount,
                sampleRateHz = decodedPcm.sampleRateHz,
                chunkFrames = chunkFrames,
                overlapFrames = overlapFrames,
                outputDir = outputDir,
                refMean = decodedPcm.refMean,
                refStd = decodedPcm.refStd,
                useFloat32Wav = true,
                onChunkProgress = onChunkProgress
            ) { chunkLeft, chunkRight, outStemL, outStemR ->
                val inputsMap = HashMap<String, OnnxTensor>(2)
                try {
                    if (waveInput != null && waveDirectBuf != null) {
                        fillWaveformDirectBuffer(
                            directBuf = waveDirectBuf,
                            left = chunkLeft,
                            right = chunkRight,
                            chunkFrames = chunkFrames,
                            channelsFirst = channelsFirst,
                            type = waveInput.type
                        )
                        val waveShape = if (channelsFirst) {
                            longArrayOf(1L, 2L, chunkFrames.toLong())
                        } else {
                            longArrayOf(1L, chunkFrames.toLong(), 2L)
                        }
                        inputsMap[waveInput.name] = createTensorFromDirectBuffer(
                            env = env,
                            directBuf = waveDirectBuf,
                            shape = waveShape,
                            type = waveInput.type
                        )
                    }

                    if (specInput != null && stft != null && specScratchFloats != null && specDirectBuf != null) {
                        stft.computeCaCSpectrogram(
                            left = chunkLeft,
                            right = chunkRight,
                            length = chunkFrames,
                            outMag = specScratchFloats
                        )
                        fillFloatArrayDirectBuffer(
                            directBuf = specDirectBuf,
                            src = specScratchFloats,
                            count = specFloatCount,
                            type = specInput.type
                        )
                        val specShape = longArrayOf(
                            1L,
                            4L,
                            HtDemucsStft.FREQ_BINS.toLong(),
                            specFrames.toLong()
                        )
                        inputsMap[specInput.name] = createTensorFromDirectBuffer(
                            env = env,
                            directBuf = specDirectBuf,
                            shape = specShape,
                            type = specInput.type
                        )
                    }

                    activeSession.run(inputsMap).use { result ->
                        var wroteAnyBranch = false
                        for (entry in result) {
                            val outTensor = entry.value as? OnnxTensor ?: continue
                            val outShape = outTensor.info.shape
                            val isSpecBranch = isSpectrogramOutput(entry.key, outShape)

                            if (isSpecBranch && stft != null) {
                                extractAndInvertSpectrogramOutput(
                                    tensor = outTensor,
                                    shape = outShape,
                                    stft = stft,
                                    defaultSpecFrames = specFrames,
                                    chunkFrames = chunkFrames,
                                    stemSpecScratch = singleStemSpecScratch,
                                    outStemL = outStemL,
                                    outStemR = outStemR,
                                    addToExisting = wroteAnyBranch
                                )
                                wroteAnyBranch = true
                            } else {
                                extractWaveformOutput(
                                    tensor = outTensor,
                                    shape = outShape,
                                    chunkFrames = chunkFrames,
                                    stemWaveScratch = singleStemWaveScratch,
                                    outStemL = outStemL,
                                    outStemR = outStemR,
                                    addToExisting = wroteAnyBranch
                                )
                                wroteAnyBranch = true
                            }
                        }
                    }
                } finally {
                    inputsMap.values.forEach { runCatching { it.close() } }
                }
            }

            SeparatedWavResult(
                sampleRateHz = decodedPcm.sampleRateHz,
                durationMs = decodedPcm.durationMs,
                stemFiles = stemFiles
            )
        } finally {
            runCatching { session?.close() }
        }
    }

    private fun openSessionWithLowMemoryFallback(
        env: OrtEnvironment,
        modelFile: File,
        tier: StemModelTier,
        availRamMb: Int
    ): OrtSession {
        val ampleRamThreshold = when (tier) {
            StemModelTier.LITE_4GB -> 1600
            StemModelTier.BALANCED_6GB -> 2600
            StemModelTier.PRO_6GB_PLUS -> 3000
        }
        val preferBasicOpt = availRamMb >= ampleRamThreshold
        val threads = computeOptimalThreads(availRamMb, tier)

        if (preferBasicOpt) {
            val topOpt = if (availRamMb >= 2800) {
                OrtSession.SessionOptions.OptLevel.ALL_OPT
            } else {
                OrtSession.SessionOptions.OptLevel.BASIC_OPT
            }
            runCatching {
                return createConfiguredSession(
                    env = env,
                    modelPath = modelFile.absolutePath,
                    optLevel = topOpt,
                    threads = threads,
                    allowArena = availRamMb >= 4096
                )
            }.onFailure { err ->
                Log.w(TAG, "$topOpt session init failed (${err.message}); retrying with NO_OPT low-RAM mode")
                runCatching { System.gc() }
            }
        }

        return createConfiguredSession(
            env = env,
            modelPath = modelFile.absolutePath,
            optLevel = OrtSession.SessionOptions.OptLevel.NO_OPT,
            threads = threads.coerceAtMost(2),
            allowArena = false
        )
    }

    private fun createConfiguredSession(
        env: OrtEnvironment,
        modelPath: String,
        optLevel: OrtSession.SessionOptions.OptLevel,
        threads: Int,
        allowArena: Boolean
    ): OrtSession {
        val opts = OrtSession.SessionOptions()
        try {
            opts.setOptimizationLevel(optLevel)
            opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            opts.setCPUArenaAllocator(allowArena)
            opts.setMemoryPatternOptimization(allowArena)
            opts.setIntraOpNumThreads(threads)
            opts.setInterOpNumThreads(1)

            runCatching { opts.addConfigEntry("session.set_denormal_as_zero", "1") }
            if (!allowArena) {
                runCatching { opts.addConfigEntry("session.intra_op.allow_spinning", "0") }
                runCatching { opts.addConfigEntry("session.disable_prepacking", "1") }
                runCatching { opts.addConfigEntry("session.use_env_allocators", "1") }
                runCatching { opts.addConfigEntry("memory.enable_memory_arena_shrinkage", "cpu:0") }
            }

            return env.createSession(modelPath, opts)
        } finally {
            runCatching { opts.close() }
        }
    }

    private fun fillWaveformDirectBuffer(
        directBuf: ByteBuffer,
        left: FloatArray,
        right: FloatArray,
        chunkFrames: Int,
        channelsFirst: Boolean,
        type: OnnxJavaType
    ) {
        directBuf.clear()
        if (type == OnnxJavaType.FLOAT16) {
            val sb = directBuf.asShortBuffer()
            if (channelsFirst) {
                for (i in 0 until chunkFrames) sb.put(HtDemucsStft.float32ToFloat16(left[i]))
                for (i in 0 until chunkFrames) sb.put(HtDemucsStft.float32ToFloat16(right[i]))
            } else {
                for (i in 0 until chunkFrames) {
                    sb.put(HtDemucsStft.float32ToFloat16(left[i]))
                    sb.put(HtDemucsStft.float32ToFloat16(right[i]))
                }
            }
        } else {
            val fb = directBuf.asFloatBuffer()
            if (channelsFirst) {
                fb.put(left, 0, chunkFrames)
                fb.put(right, 0, chunkFrames)
            } else {
                for (i in 0 until chunkFrames) {
                    fb.put(left[i])
                    fb.put(right[i])
                }
            }
        }
        directBuf.rewind()
    }

    private fun fillFloatArrayDirectBuffer(
        directBuf: ByteBuffer,
        src: FloatArray,
        count: Int,
        type: OnnxJavaType
    ) {
        directBuf.clear()
        if (type == OnnxJavaType.FLOAT16) {
            val sb = directBuf.asShortBuffer()
            for (i in 0 until count) {
                sb.put(HtDemucsStft.float32ToFloat16(src[i]))
            }
        } else {
            directBuf.asFloatBuffer().put(src, 0, count)
        }
        directBuf.rewind()
    }

    private fun createTensorFromDirectBuffer(
        env: OrtEnvironment,
        directBuf: ByteBuffer,
        shape: LongArray,
        type: OnnxJavaType
    ): OnnxTensor {
        directBuf.rewind()
        return if (type == OnnxJavaType.FLOAT16) {
            OnnxTensor.createTensor(env, directBuf, shape, OnnxJavaType.FLOAT16)
        } else {
            OnnxTensor.createTensor(env, directBuf.asFloatBuffer(), shape)
        }
    }

    private fun isSpectrogramOutput(name: String, shape: LongArray): Boolean {
        if (shape.size == 5) return true
        if (shape.size == 4 && shape[0] == 4L && shape[1] == 4L && shape[2] == HtDemucsStft.FREQ_BINS.toLong()) {
            return true
        }
        return name.equals("spec", ignoreCase = true)
    }

    private fun extractAndInvertSpectrogramOutput(
        tensor: OnnxTensor,
        shape: LongArray,
        stft: HtDemucsStft,
        defaultSpecFrames: Int,
        chunkFrames: Int,
        stemSpecScratch: FloatArray,
        outStemL: Array<FloatArray>,
        outStemR: Array<FloatArray>,
        addToExisting: Boolean
    ) {
        val dims = if (shape.size == 5 && shape[0] == 1L) {
            longArrayOf(shape[1], shape[2], shape[3], shape[4])
        } else {
            shape
        }
        val numStems = dims.getOrElse(0) { 4L }.toInt().coerceIn(1, 4)
        val cacCh = dims.getOrElse(1) { 4L }.toInt()
        val freqBins = dims.getOrElse(2) { HtDemucsStft.FREQ_BINS.toLong() }.toInt()
        val frames = dims.getOrElse(3) { defaultSpecFrames.toLong() }.toInt()
        if (cacCh != 4 || freqBins != HtDemucsStft.FREQ_BINS || frames <= 0) return

        val perStemCount = 4 * freqBins * frames
        val scratch = if (stemSpecScratch.size >= perStemCount) stemSpecScratch else FloatArray(perStemCount)

        for (s in 0 until numStems) {
            readTensorSliceAsFloat(
                tensor = tensor,
                offsetElements = s * perStemCount,
                count = perStemCount,
                dst = scratch
            )
            stft.inverseCaCSpectrogramStem(
                spec = scratch,
                stemIndex = 0,
                frames = frames,
                length = chunkFrames,
                outLeft = outStemL[s],
                outRight = outStemR[s],
                addToExisting = addToExisting
            )
        }
    }

    private fun extractWaveformOutput(
        tensor: OnnxTensor,
        shape: LongArray,
        chunkFrames: Int,
        stemWaveScratch: FloatArray,
        outStemL: Array<FloatArray>,
        outStemR: Array<FloatArray>,
        addToExisting: Boolean
    ) {
        val dims = if (shape.size == 4 && shape[0] == 1L) {
            longArrayOf(shape[1], shape[2], shape[3])
        } else {
            shape
        }
        val numStems = dims.getOrElse(0) { 4L }.toInt().coerceIn(1, 4)
        val isChannelsFirst = dims.size >= 3 && dims[1] == 2L
        val outFrames = if (isChannelsFirst) {
            dims.getOrElse(2) { chunkFrames.toLong() }.toInt()
        } else {
            dims.getOrElse(1) { chunkFrames.toLong() }.toInt()
        }
        if (outFrames <= 0) return

        val perStemCount = 2 * outFrames
        val scratch = if (stemWaveScratch.size >= perStemCount) stemWaveScratch else FloatArray(perStemCount)
        val copyFrames = minOf(chunkFrames, outFrames)

        for (s in 0 until numStems) {
            readTensorSliceAsFloat(
                tensor = tensor,
                offsetElements = s * perStemCount,
                count = perStemCount,
                dst = scratch
            )
            val dstL = outStemL[s]
            val dstR = outStemR[s]
            if (isChannelsFirst) {
                if (addToExisting) {
                    for (i in 0 until copyFrames) {
                        dstL[i] += scratch[i]
                        dstR[i] += scratch[outFrames + i]
                    }
                } else {
                    System.arraycopy(scratch, 0, dstL, 0, copyFrames)
                    System.arraycopy(scratch, outFrames, dstR, 0, copyFrames)
                }
            } else {
                if (addToExisting) {
                    for (i in 0 until copyFrames) {
                        dstL[i] += scratch[i * 2]
                        dstR[i] += scratch[i * 2 + 1]
                    }
                } else {
                    for (i in 0 until copyFrames) {
                        dstL[i] = scratch[i * 2]
                        dstR[i] = scratch[i * 2 + 1]
                    }
                }
            }
        }
    }

    private fun readTensorSliceAsFloat(
        tensor: OnnxTensor,
        offsetElements: Int,
        count: Int,
        dst: FloatArray
    ) {
        val fb = tensor.floatBuffer
        if (fb != null) {
            val avail = (fb.limit() - offsetElements).coerceAtLeast(0)
            val toRead = minOf(count, avail)
            if (toRead > 0) {
                val dup = fb.duplicate()
                dup.position(offsetElements)
                dup.get(dst, 0, toRead)
            }
            if (toRead < count) dst.fill(0f, toRead, count)
            return
        }

        val sb = tensor.shortBuffer
            ?: tensor.byteBuffer?.order(ByteOrder.nativeOrder())?.asShortBuffer()
        if (sb != null) {
            val avail = (sb.limit() - offsetElements).coerceAtLeast(0)
            val toRead = minOf(count, avail)
            val dup = sb.duplicate()
            for (i in 0 until toRead) {
                dst[i] = HtDemucsStft.float16ToFloat32(dup.get(offsetElements + i))
            }
            if (toRead < count) dst.fill(0f, toRead, count)
        } else {
            dst.fill(0f, 0, count)
        }
    }

    private fun computeOptimalThreads(availRamMb: Int, tier: StemModelTier): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 16)
        if (tier != StemModelTier.LITE_4GB && availRamMb < 1800) {
            return 2
        }
        return ((cores * 3) / 4).coerceIn(2, 8)
    }
}

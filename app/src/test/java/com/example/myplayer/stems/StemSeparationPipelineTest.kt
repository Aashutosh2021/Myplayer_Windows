package com.example.myplayer.stems

import com.example.myplayer.stems.data.StemAudioDecoder
import com.example.myplayer.stems.engine.HtDemucsStft
import com.example.myplayer.stems.engine.OnnxStemSeparator
import com.example.myplayer.stems.model.StemType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class StemSeparationPipelineTest {

    @Test
    fun htDemucsStft_forwardThenInverseRoundTrip_reconstructsStereoSignalAccurately() {
        val len = 16_384
        val sampleRate = 44_100.0
        val left = FloatArray(len) { i ->
            (0.5 * sin(2.0 * PI * 440.0 * i / sampleRate) +
                0.25 * cos(2.0 * PI * 1760.0 * i / sampleRate)).toFloat()
        }
        val right = FloatArray(len) { i ->
            (0.45 * cos(2.0 * PI * 330.0 * i / sampleRate) -
                0.2 * sin(2.0 * PI * 2500.0 * i / sampleRate)).toFloat()
        }

        val stft = HtDemucsStft()
        val frames = HtDemucsStft.frameCountForLength(len)
        val mag = FloatArray(4 * HtDemucsStft.FREQ_BINS * frames)
        val actualFrames = stft.computeCaCSpectrogram(left, right, len, mag)
        assertEquals(frames, actualFrames)

        val recL = FloatArray(len)
        val recR = FloatArray(len)
        stft.inverseCaCSpectrogramStem(
            spec = mag,
            stemIndex = 0,
            frames = frames,
            length = len,
            outLeft = recL,
            outRight = recR
        )

        assertEquals(0.5f * left[0], recL[0], 2e-3f)
        assertEquals(0.5f * right[0], recR[0], 2e-3f)

        val edgePad = 1536
        var maxErrL = 0f
        var maxErrR = 0f
        for (i in edgePad until (len - edgePad)) {
            maxErrL = max(maxErrL, abs(recL[i] - left[i]))
            maxErrR = max(maxErrR, abs(recR[i] - right[i]))
        }

        assertTrue("Left interior STFT round-trip max error $maxErrL exceeded 1e-5f", maxErrL < 1e-5f)
        assertTrue("Right interior STFT round-trip max error $maxErrR exceeded 1e-5f", maxErrR < 1e-5f)
    }

    @Test
    fun float16Conversion_roundTripsFiniteZeroSubnormalAndSpecialValues() {
        val posZero = HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(0f))
        assertEquals(0, posZero.toRawBits())

        val negZero = HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(-0f))
        assertEquals((-0f).toRawBits(), negZero.toRawBits())

        assertEquals(1f, HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(1f)), 0f)
        assertEquals(-1f, HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(-1f)), 0f)
        assertEquals(
            0.33325195f,
            HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(0.33325195f)),
            1e-4f
        )
        assertEquals(
            -0.875f,
            HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(-0.875f)),
            0f
        )

        val subnormal = HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(1e-6f))
        assertEquals(1e-6f, subnormal, 1e-7f)

        val posInf = HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(Float.POSITIVE_INFINITY))
        assertTrue(posInf.isInfinite() && posInf > 0f)

        val negInf = HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(Float.NEGATIVE_INFINITY))
        assertTrue(negInf.isInfinite() && negInf < 0f)

        val nan = HtDemucsStft.float16ToFloat32(HtDemucsStft.float32ToFloat16(Float.NaN))
        assertTrue(nan.isNaN())
    }

    @Test
    fun streamingOverlapAdd_multiChunkDecomposition_writesExact4StemWavsThatSumToOriginal() {
        val tempDir = Files.createTempDirectory("stem_ola_test").toFile()
        try {
            val totalFrames = 25_000L
            val frameCountInt = totalFrames.toInt()
            val sampleRateHz = 44_100
            val chunkFrames = 8_000
            val overlapFrames = 2_000
            val refMean = 0.015f
            val refStd = 0.18f

            val srcL = FloatArray(frameCountInt)
            val srcR = FloatArray(frameCountInt)
            for (i in 0 until frameCountInt) {
                val drumsL = (0.18 * sin(2.0 * PI * 110.0 * i / sampleRateHz)).toFloat()
                val bassL = (0.22 * cos(2.0 * PI * 65.0 * i / sampleRateHz)).toFloat()
                val otherL = (0.20 * sin(2.0 * PI * 880.0 * i / sampleRateHz)).toFloat()
                val vocalsL = (0.25 * cos(2.0 * PI * 1480.0 * i / sampleRateHz)).toFloat()
                srcL[i] = drumsL + bassL + otherL + vocalsL

                val drumsR = (0.16 * cos(2.0 * PI * 130.0 * i / sampleRateHz)).toFloat()
                val bassR = (0.24 * sin(2.0 * PI * 80.0 * i / sampleRateHz)).toFloat()
                val otherR = (0.21 * cos(2.0 * PI * 1120.0 * i / sampleRateHz)).toFloat()
                val vocalsR = (0.24 * sin(2.0 * PI * 1760.0 * i / sampleRateHz)).toFloat()
                srcR[i] = drumsR + bassR + otherR + vocalsR
            }

            val pcmFile = File(tempDir, "decoded_stereo.pcm")
            BufferedOutputStream(FileOutputStream(pcmFile), 64 * 1024).use { bos ->
                val bb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until frameCountInt) {
                    bb.clear()
                    bb.putFloat(srcL[i] + refMean)
                    bb.putFloat(srcR[i] + refMean)
                    bos.write(bb.array())
                }
            }

            val outputDir = File(tempDir, "stems")
            val progressEvents = mutableListOf<Pair<Int, Int>>()
            val leftShares = floatArrayOf(1.35f, -0.45f, 0.04f, 0.06f)
            val rightShares = floatArrayOf(1.30f, -0.40f, 0.05f, 0.05f)

            val resultMap = runBlocking {
                OnnxStemSeparator.runStreamingOverlapAdd(
                    pcmFile = pcmFile,
                    totalFrames = totalFrames,
                    sampleRateHz = sampleRateHz,
                    chunkFrames = chunkFrames,
                    overlapFrames = overlapFrames,
                    outputDir = outputDir,
                    refMean = refMean,
                    refStd = refStd,
                    onChunkProgress = { completed, total -> progressEvents.add(completed to total) },
                    inferChunk = { chunkLeft, chunkRight, outStemLeft, outStemRight ->
                        for (s in 0 until 4) {
                            val shareL = leftShares[s]
                            val shareR = rightShares[s]
                            val dstL = outStemLeft[s]
                            val dstR = outStemRight[s]
                            for (i in chunkLeft.indices) {
                                dstL[i] = chunkLeft[i] * shareL
                                dstR[i] = chunkRight[i] * shareR
                            }
                        }
                    }
                )
            }

            assertTrue(progressEvents.isNotEmpty())
            assertEquals(0, progressEvents.first().first)
            assertEquals(progressEvents.last().second, progressEvents.last().first)

            val expectedSize = 44L + totalFrames * 8L
            val expectedDurationMs = totalFrames * 1000L / sampleRateHz
            val decodedLeftSum = FloatArray(frameCountInt)
            val decodedRightSum = FloatArray(frameCountInt)
            var drumsMaxAbsPeak = 0f

            for (stem in StemType.ORDERED) {
                val wavFile = resultMap[stem]
                assertTrue("Missing output entry for $stem", wavFile != null && wavFile.exists())
                wavFile!!
                assertEquals(stem.fileName, wavFile.name)
                assertEquals(expectedSize, wavFile.length())

                val hdr = ByteArray(44)
                RandomAccessFile(wavFile, "r").use { raf ->
                    raf.readFully(hdr)
                    assertEquals("RIFF", String(hdr, 0, 4, Charsets.US_ASCII))
                    assertEquals("WAVE", String(hdr, 8, 4, Charsets.US_ASCII))
                    val hdrBb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
                    assertEquals(
                        "Expected 32-bit IEEE Float WAV format tag (3) for ${stem.fileName}",
                        StemAudioDecoder.WAV_FORMAT_IEEE_FLOAT.toShort(),
                        hdrBb.getShort(20)
                    )
                    assertEquals(
                        "Expected 32 bits/sample for ${stem.fileName}",
                        32.toShort(),
                        hdrBb.getShort(34)
                    )

                    val pcmBytes = ByteArray(frameCountInt * 8)
                    raf.readFully(pcmBytes)
                    val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until frameCountInt) {
                        val l = bb.getFloat()
                        val r = bb.getFloat()
                        if (stem == StemType.DRUMS) {
                            drumsMaxAbsPeak = max(drumsMaxAbsPeak, max(abs(l), abs(r)))
                        }
                        decodedLeftSum[i] += l
                        decodedRightSum[i] += r
                    }
                }

                val (wavRate, wavDuration) = StemAudioDecoder.readWavDurationMs(wavFile)
                assertEquals(sampleRateHz, wavRate)
                assertEquals(expectedDurationMs, wavDuration)
            }

            assertTrue(
                "Expected unclipped > 1.02f float32 peak in drums.wav, got $drumsMaxAbsPeak",
                drumsMaxAbsPeak > 1.02f
            )

            var maxSumErrL = 0f
            var maxSumErrR = 0f
            for (i in 0 until frameCountInt) {
                maxSumErrL = max(maxSumErrL, abs(decodedLeftSum[i] - srcL[i]))
                maxSumErrR = max(maxSumErrR, abs(decodedRightSum[i] - srcR[i]))
            }
            assertTrue("Sum of 4 stems Left error $maxSumErrL exceeded 1e-4f", maxSumErrL < 1e-4f)
            assertTrue("Sum of 4 stems Right error $maxSumErrR exceeded 1e-4f", maxSumErrR < 1e-4f)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun streamingStereoResampler_48kTo44k1_preservesPassbandAndSuppressesAliasing() {
        val (rms1k, rmsAlias1) = measureResampledStereoRms(
            leftFreqHz = 1_000.0,
            rightFreqHz = 23_200.0
        )
        assertTrue("Passband 1kHz RMS $rms1k should be > 0.41f", rms1k > 0.41f)
        assertTrue("Aliasing 23.2kHz RMS $rmsAlias1 should be strongly suppressed (< 0.02f)", rmsAlias1 < 0.02f)

        val (rms16k, rmsAlias2) = measureResampledStereoRms(
            leftFreqHz = 16_000.0,
            rightFreqHz = 23_200.0
        )
        assertTrue(
            "High-treble 16kHz RMS $rms16k should stay > 0.41f (< 0.3 dB loss vs 0.42426f)",
            rms16k > 0.41f
        )
        assertTrue("Aliasing 23.2kHz RMS $rmsAlias2 should be strongly suppressed (< 0.02f)", rmsAlias2 < 0.02f)
        assertTrue("Right channel RMS ($rmsAlias2) should be < 5% of 16kHz Left RMS ($rms16k)", rmsAlias2 < rms16k * 0.05f)
    }

    private fun measureResampledStereoRms(leftFreqHz: Double, rightFreqHz: Double): Pair<Float, Float> {
        val srcRate = 48_000
        val dstRate = 44_100
        val srcTotalFrames = 48_000
        val blockFrames = 511

        val resampler = StemAudioDecoder.StreamingStereoResampler(srcRate, dstRate)
        val outSamples = ArrayList<Float>(dstRate * 2 + 128)
        val blockIn = FloatArray(blockFrames * 2)
        val blockOut = FloatArray(resampler.estimateOutputFrames(blockFrames) * 2)

        var idx = 0
        while (idx < srcTotalFrames) {
            val count = minOf(blockFrames, srcTotalFrames - idx)
            for (i in 0 until count) {
                val n = idx + i
                blockIn[i * 2] = (0.6 * sin(2.0 * PI * leftFreqHz * n / srcRate)).toFloat()
                blockIn[i * 2 + 1] = (0.6 * sin(2.0 * PI * rightFreqHz * n / srcRate)).toFloat()
            }
            val produced = resampler.process(blockIn, count, blockOut)
            for (j in 0 until produced * 2) {
                outSamples.add(blockOut[j])
            }
            idx += count
        }

        val flushBuf = FloatArray(resampler.estimateOutputFrames(1) * 2)
        val flushed = resampler.flush(flushBuf)
        for (j in 0 until flushed * 2) {
            outSamples.add(flushBuf[j])
        }

        val totalOutFrames = outSamples.size / 2
        val expectedOutFrames = (srcTotalFrames.toDouble() * dstRate / srcRate).toInt()
        assertTrue(
            "Output frame count $totalOutFrames drifted too far from $expectedOutFrames",
            abs(totalOutFrames - expectedOutFrames) <= 10
        )

        val settleFrames = 200
        var sumSqL = 0.0
        var sumSqR = 0.0
        val evalFrames = totalOutFrames - settleFrames
        for (f in settleFrames until totalOutFrames) {
            val l = outSamples[f * 2].toDouble()
            val r = outSamples[f * 2 + 1].toDouble()
            sumSqL += l * l
            sumSqR += r * r
        }

        return sqrt(sumSqL / evalFrames).toFloat() to sqrt(sumSqR / evalFrames).toFloat()
    }

    @Test
    fun multiChannelAndFloatPcmDecode_5Point1PreservesCenterChannelVocals() {
        val frameCount = 32
        val channels = 6
        val byteCount = frameCount * channels * 4
        val buf = ByteBuffer.allocate(byteCount).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frameCount) {
            buf.putFloat(0f)   // FL
            buf.putFloat(0f)   // FR
            buf.putFloat(0.8f) // FC (center vocals)
            buf.putFloat(0.4f) // LFE
            buf.putFloat(0f)   // SL
            buf.putFloat(0f)   // SR
        }
        buf.flip()

        val outStereo = FloatArray(frameCount * 2)
        val decodedFrames = StemAudioDecoder.decodeBufferToStereoFloat(
            buf = buf,
            byteCount = byteCount,
            srcChannels = channels,
            pcmEncoding = StemAudioDecoder.ENCODING_PCM_FLOAT,
            outStereo = outStereo
        )

        assertEquals(frameCount, decodedFrames)
        for (f in 0 until frameCount) {
            val l = outStereo[f * 2]
            val r = outStereo[f * 2 + 1]
            assertTrue("Expected Left > 0.3f from 5.1 center+LFE downmix, got $l", l > 0.3f)
            assertTrue("Expected Right > 0.3f from 5.1 center+LFE downmix, got $r", r > 0.3f)
            assertEquals(l, r, 1e-6f)
        }
    }

    @Test
    fun repairWavHeaderIfNeeded_patchesZeroDataSizeUnfinalizedVlcWav_andDecodesFullPcm() = runBlocking {
        val tempDir = Files.createTempDirectory("stem_unfinalized_wav_test").toFile()
        try {
            val wavFile = File(tempDir, "unfinalized_vlc.wav")
            val frames = 11_025 // 0.25s @ 44.1 kHz
            // Write exact unfinalized VLC mux_wav header (riffSize = 36, dataSize = 0)
            val badHeader = StemAudioDecoder.buildWavHeader(
                sampleRateHz = 44_100,
                totalFrames = 0L,
                useFloat32 = false
            )
            FileOutputStream(wavFile).use { fos ->
                fos.write(badHeader)
                val pcm = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until frames) {
                    val s = (sin(2.0 * PI * 440.0 * i / 44_100.0) * 16_000.0).toInt().toShort()
                    pcm.putShort(s)
                    pcm.putShort(s)
                }
                fos.write(pcm.array())
            }

            StemAudioDecoder.repairWavHeaderIfNeeded(wavFile)

            val ctx = android.content.Context()
            StemAudioDecoder.decodeToStereoPcmFile(
                context = ctx,
                sourcePathOrUri = wavFile.absolutePath,
                targetSampleRateHz = 44_100
            ).use { decoded ->
                assertEquals(frames.toLong(), decoded.frameCount)
                assertTrue("Expected non-zero refStd, got ${decoded.refStd}", decoded.refStd > 0.05f)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun decodeToStereoPcmFile_realLibVlcAndOnnxSmoke_completesWithoutDeadlock() = runBlocking {
        val vlcDir = com.example.myplayer.playback.DesktopAudioBackend.discoverWindowsVlcPath() ?: return@runBlocking
        assertTrue(vlcDir.exists())
        val musicDir = File(System.getProperty("user.home"), ".myplayer/files/Music")
        val sampleM4a = musicDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("m4a", ignoreCase = true) && it.length() in 100_000L..4_000_000L }
            ?.minByOrNull { it.length() }
            ?: return@runBlocking

        val progressValues = mutableListOf<Float>()
        val ctx = android.content.Context()
        val videoIdMatch = Regex("\\[([a-zA-Z0-9_-]{11})]").find(sampleM4a.name)?.groupValues?.getOrNull(1)
        val inputUri = if (videoIdMatch != null) "online://$videoIdMatch" else sampleM4a.absolutePath

        kotlinx.coroutines.withTimeout(45_000L) {
            StemAudioDecoder.decodeToStereoPcmFile(
                context = ctx,
                sourcePathOrUri = inputUri,
                targetSampleRateHz = 44_100,
                onProgress = { p -> synchronized(progressValues) { progressValues.add(p) } }
            ).use { decoded ->
                assertTrue("Expected >44100 decoded frames from ${sampleM4a.name}, got ${decoded.frameCount}", decoded.frameCount > 44_100L)
                assertTrue("Expected progress updates reaching 1.0f, got $progressValues", progressValues.isNotEmpty() && progressValues.last() >= 0.99f)

                // Also verify real ONNX Runtime JVM session + 1-chunk separation if model is downloaded on disk
                val realModel = File(System.getProperty("user.home"), ".myplayer/files/stem_models/htdemucs_fp32.onnx")
                if (realModel.exists() && realModel.length() > 100_000_000L) {
                    val clipDir = Files.createTempDirectory("stem_real_onnx_smoke").toFile()
                    try {
                        val shortClipPcm = File(clipDir, "short_clip.pcm")
                        val clipFrames = 88_200L // 2 seconds @ 44.1 kHz (1 fast chunk)
                        RandomAccessFile(decoded.file, "r").use { srcRaf ->
                            val startByte = ((decoded.frameCount / 3L) * 8L).coerceAtLeast(0L)
                            srcRaf.seek(startByte)
                            val buf = ByteArray((clipFrames * 8L).toInt())
                            val got = srcRaf.read(buf)
                            FileOutputStream(shortClipPcm).use { it.write(buf, 0, got.coerceAtLeast(0)) }
                        }
                        val shortDecoded = StemAudioDecoder.DecodedPcmFile(
                            file = shortClipPcm,
                            frameCount = shortClipPcm.length() / 8L,
                            sampleRateHz = 44_100,
                            durationMs = 2_000L,
                            refMean = decoded.refMean,
                            refStd = decoded.refStd
                        )
                        val outStemsDir = File(clipDir, "out_stems")
                        val separator = OnnxStemSeparator(ctx)
                        val separated = separator.separateToWavFiles(
                            modelFile = realModel,
                            tier = com.example.myplayer.stems.model.StemModelTier.PRO_6GB_PLUS,
                            decodedPcm = shortDecoded,
                            outputDir = outStemsDir,
                            availRamMb = 4096
                        ) { _, _ -> }
                        assertEquals(4, separated.stemFiles.size)
                        for (stem in StemType.ORDERED) {
                            val wav = separated.stemFiles[stem]!!
                            assertTrue("Missing stem WAV ${stem.fileName}", wav.exists() && wav.length() > 44L + 44_100L * 4L)
                        }
                    } finally {
                        clipDir.deleteRecursively()
                    }
                }
            }
        }
    }
}

package com.example.myplayer

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.myplayer.data.local.entity.PlaylistTransitionEntity
import com.example.myplayer.data.preferences.AudioPlaybackState
import com.example.myplayer.mixit.MixItPlanner
import com.example.myplayer.myplayerfx.AudioFxService
import com.example.myplayer.myplayerfx.EightDSettings
import com.example.myplayer.myplayerfx.audio.EightDAudioProcessor
import com.example.myplayer.myplayerfx.audio.EightDParams
import com.example.myplayer.myplayerfx.audio.Multiband8d16dAudioProcessor
import com.example.myplayer.myplayerfx.audio.SpatialImager8dParams
import com.example.myplayer.myplayerfx.audio.SpatialOrbitMode
import com.example.myplayer.playback.AudioHeaderInspector
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.playback.LosslessStreamResolver
import com.example.myplayer.playback.automix.AutoMixCamelotClassifier
import com.example.myplayer.playback.automix.CrossmixPlanner
import com.example.myplayer.playback.automix.CrossmixRole
import com.example.myplayer.playback.automix.CrossmixSettings
import com.example.myplayer.playback.automix.CrossmixTrackInput
import com.example.myplayer.playback.automix.HarmonicCompatibilityTier
import com.example.myplayer.playback.automix.TrackAnalysis
import com.example.myplayer.playback.automix.Vibe
import com.example.myplayer.playback.dsp.MasterAudioDspProcessor
import com.example.myplayer.playback.dsp.MyPlayerCrossmixAudioProcessor
import com.example.myplayer.playback.dsp.MyPlayerCrossmixRole
import com.example.myplayer.playback.dsp.MyPlayerCrossmixStyle
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import com.example.myplayer.ui.myplayer.MyPlayerUiStateHolder
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class WindowsParityDspTest {

    @Test
    fun `audio header inspector parses WAV FLAC AIFF DSF and DFF headers`() {
        // 1. WAV 24-bit 96kHz stereo
        val wav = buildWavHeader(sampleRateHz = 96_000, channels = 2, bitsPerSample = 24, dataSize = 96_000 * 6)
        val wavInfo = AudioHeaderInspector.inspectStream(ByteArrayInputStream(wav), "track.wav")
        assertNotNull(wavInfo)
        assertEquals("WAV", wavInfo!!.containerLabel)
        assertEquals(96_000, wavInfo.sampleRateHz)
        assertEquals(24, wavInfo.bitDepth)
        assertEquals(2, wavInfo.channels)
        assertTrue(wavInfo.isLossless)

        // 2. FLAC 24-bit 192kHz
        val flac = buildFlacHeader(sampleRateHz = 192_000, channels = 2, bitsPerSample = 24, totalSamples = 192_000L * 5L)
        val flacInfo = AudioHeaderInspector.inspectStream(ByteArrayInputStream(flac), "track.flac")
        assertNotNull(flacInfo)
        assertEquals("FLAC", flacInfo!!.containerLabel)
        assertEquals(192_000, flacInfo.sampleRateHz)
        assertEquals(24, flacInfo.bitDepth)
        assertTrue(flacInfo.isLossless)

        // 3. AIFF 16-bit 88.2kHz (IEEE 80-bit extended sample rate)
        val aiff = buildAiffHeader(sampleRateHz = 88_200, channels = 2, bitsPerSample = 16, numFrames = 88_200)
        val aiffInfo = AudioHeaderInspector.inspectStream(ByteArrayInputStream(aiff), "track.aiff")
        assertNotNull(aiffInfo)
        assertEquals("AIFF", aiffInfo!!.containerLabel)
        assertEquals(88_200, aiffInfo.sampleRateHz)
        assertEquals(16, aiffInfo.bitDepth)
        assertTrue(aiffInfo.isLossless)

        // 4. DSF DSD64 (2,822,400 Hz -> 176,400 Hz decimated output)
        val dsf = buildDsfHeader(dsdRateHz = 2_822_400, channels = 2, sampleCount = 2_822_400L * 10L)
        val dsfInfo = AudioHeaderInspector.inspectStream(ByteArrayInputStream(dsf), "track.dsf")
        assertNotNull(dsfInfo)
        assertEquals("DSD64", dsfInfo!!.containerLabel)
        assertTrue(dsfInfo.isDsd)
        assertEquals("DSD64", dsfInfo.dsdBadge)
        assertEquals(2_822_400, dsfInfo.sampleRateHz)
        assertEquals(176_400, dsfInfo.dsdOutputRateHz)

        // 5. DFF DSD128 (5,644,800 Hz)
        val dff = buildDffHeader(dsdRateHz = 5_644_800, channels = 2)
        val dffInfo = AudioHeaderInspector.inspectStream(ByteArrayInputStream(dff), "track.dff")
        assertNotNull(dffInfo)
        assertEquals("DSD128", dffInfo!!.containerLabel)
        assertTrue(dffInfo.isDsd)
        assertEquals("DSD128", dffInfo.dsdBadge)
        assertEquals(5_644_800, dffInfo.sampleRateHz)
    }

    @Test
    fun `lossless stream resolver classifies DSD and AIFF URLs`() {
        val resolver = LosslessStreamResolver(OkHttpClient())
        val dsf = resolver.inspectQuality("https://example.com/master/track.dsf?token=1")
        assertTrue(dsf.isLossless)
        assertEquals("DSD", dsf.format)

        val dff = resolver.inspectQuality("https://example.com/master/track.dff")
        assertTrue(dff.isLossless)
        assertEquals("DSD", dff.format)

        val aiff = resolver.inspectQuality("https://example.com/master/track.aiff")
        assertTrue(aiff.isLossless)
        assertEquals("AIFF", aiff.format)
    }

    @Test
    fun `automix camelot classifier and crossmix plus mixit planners produce valid plans`() {
        val k8a = AutoMixCamelotClassifier.parseToCamelotKey("8A")
        val k9a = AutoMixCamelotClassifier.parseToCamelotKey("9A")
        val k3b = AutoMixCamelotClassifier.parseToCamelotKey("3B")
        assertEquals(HarmonicCompatibilityTier.PERFECT_LOCK, AutoMixCamelotClassifier.evaluateCompatibility(k8a, k8a).tier)
        assertEquals(HarmonicCompatibilityTier.PERFECT_LOCK, AutoMixCamelotClassifier.evaluateCompatibility(k8a, k9a).tier)
        assertEquals(HarmonicCompatibilityTier.DISSONANT, AutoMixCamelotClassifier.evaluateCompatibility(k8a, k3b).tier)

        val outAnalysis = syntheticTrackAnalysis(bpm = 124f, key = "8A", durationMs = 180_000L)
        val inAnalysis = syntheticTrackAnalysis(bpm = 126f, key = "9A", durationMs = 180_000L)

        val autoPlan = CrossmixPlanner.plan(
            outgoing = CrossmixTrackInput("song_out", 180_000L, outAnalysis, lyrics = null),
            incoming = CrossmixTrackInput("song_in", 180_000L, inAnalysis, lyrics = null),
            settings = CrossmixSettings.Default,
        )
        assertTrue(autoPlan.effectiveLengthBeats >= 1f)
        assertTrue(autoPlan.outStartMs in 100_000L until 180_000L)

        val entity = PlaylistTransitionEntity(
            playlistId = 42L,
            fromSongId = "song_out",
            toSongId = "song_in",
            outStartMs = 160_000L,
            inStartMs = 12_000L,
            durationMs = 8_000L,
            outEffect = "FILTER",
            inEffect = "ECHO",
            beatMatchMode = "AUTO",
            bassSwap = true,
        )
        val mixItPlan = MixItPlanner.buildPlan(
            transition = entity,
            outDurationMs = 180_000L,
            inDurationMs = 180_000L,
            outAnalysis = outAnalysis,
            inAnalysis = inAnalysis,
        )
        assertNotNull(mixItPlan.mixIt)
        assertTrue(mixItPlan.outStartMs > 140_000L)
        assertTrue(mixItPlan.effectiveLengthBeats > 2f)
    }

    @Test
    fun `crossmix audio processor renders legacy and scripted transitions cleanly`() {
        val proc = MyPlayerCrossmixAudioProcessor()
        val fmt = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        proc.configure(fmt)
        proc.flush()

        val pcm = ByteBuffer.allocateDirect(480 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until 480) {
            val s = (sin(2.0 * PI * 440.0 * i / 48_000.0) * 14000.0).toInt().toShort()
            pcm.putShort(s)
            pcm.putShort(s)
        }

        // Legacy mode
        proc.arm(MyPlayerCrossmixRole.Incoming, MyPlayerCrossmixStyle.BassSwap, initialProgress = 0.5f)
        assertFalse(proc.idle)
        pcm.rewind()
        proc.queueInput(pcm)
        val legacyOut = proc.getOutput()
        assertEquals(480 * 4, legacyOut.remaining())

        // Scripted mode
        proc.arm(
            MyPlayerCrossmixAudioProcessor.Script(
                role = CrossmixRole.Outgoing,
                style = com.example.myplayer.playback.automix.CrossmixStyle.SilkBlend,
                variation = 0,
                lengthBeats = 8f,
                anchorMs = 0.0,
                mediaPerBeatMs = 500.0,
                musicalBeatMs = 500.0,
                endBeat = 10f,
                calibrationMs = 0.0,
                calibrationNanos = System.nanoTime(),
            )
        )
        pcm.rewind()
        proc.onInputTimestamp(500_000L)
        proc.queueInput(pcm)
        val scriptedOut = proc.getOutput()
        assertEquals(480 * 4, scriptedOut.remaining())

        proc.clear()
        assertTrue(proc.idle)
    }

    @Test
    fun `fx bridge keeps orbit mode synced with legacy 8D fields and migrates prefs`() {
        val fx = AudioFxService()
        val ctx = Context.DEFAULT
        val prefs = ctx.getSharedPreferences("myplayer_ui_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .clear()
            .putBoolean("fx_eight_d_on", true)
            .commit()

        MyPlayerAudioFxDspBridge.orbitMode = SpatialOrbitMode.OFF
        MyPlayerAudioFxDspBridge.eightDEnabled = false
        try {
            MyPlayerAudioFxDspBridge.attach(fx = fx, context = ctx)
            MyPlayerAudioFxDspBridge.loadFineTune(ctx)
            assertEquals(SpatialOrbitMode.MODE_8D, MyPlayerAudioFxDspBridge.orbitMode)
            assertTrue(MyPlayerAudioFxDspBridge.eightDEnabled)

            MyPlayerAudioFxDspBridge.crossmixStyle = MyPlayerCrossmixStyle.FilterSweep
            MyPlayerAudioFxDspBridge.saveFineTune(ctx)
            assertEquals(MyPlayerCrossmixStyle.FilterSweep, MyPlayerAudioFxDspBridge.crossmixStyle)

            val state = MyPlayerUiStateHolder(ctx)
            MyPlayerAudioFxDspBridge.eightDEnabled = true
            MyPlayerAudioFxDspBridge.orbitMode = SpatialOrbitMode.MODE_16D
            MyPlayerAudioFxDspBridge.saveFxPreset(ctx, "TestPreset")
            val savedId = MyPlayerAudioFxDspBridge.pickedFxPresetId.value!!
            MyPlayerAudioFxDspBridge.orbitMode = SpatialOrbitMode.OFF
            MyPlayerAudioFxDspBridge.eightDEnabled = false
            MyPlayerAudioFxDspBridge.applyFxPreset(ctx, savedId, state)
            assertTrue(MyPlayerAudioFxDspBridge.eightDEnabled)
            assertEquals(SpatialOrbitMode.MODE_16D, MyPlayerAudioFxDspBridge.orbitMode)
        } finally {
            // Reset clean state so global singleton doesn't affect other tests
            MyPlayerAudioFxDspBridge.eightDEnabled = false
            MyPlayerAudioFxDspBridge.orbitMode = SpatialOrbitMode.OFF
            MyPlayerAudioFxDspBridge.crossmixStyle = MyPlayerCrossmixStyle.SilkBlend
            MyPlayerAudioFxDspBridge.pushFx()
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun `eight d processor skips duplicate panning when multiband orbit is active`() {
        val fx = AudioFxService()
        fx.eightD = EightDParams(enabled = true, rotationSpeedHz = 0.25f, depth = 0.9f, reverbLevel = 0f)
        val proc = EightDAudioProcessor(fx)
        proc.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        proc.flush()

        val frames = 1024
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 300.0 * i / 48_000.0) * 12000.0).toInt().toShort()
            input.putShort(s)
            input.putShort(s)
        }

        // Orbit active -> EightDAudioProcessor avoids duplicate panning
        fx.imager8d = SpatialImager8dParams(orbitMode = SpatialOrbitMode.MODE_8D)
        input.rewind()
        proc.queueInput(input)
        val passOut = proc.getOutput().order(ByteOrder.nativeOrder())
        var maxDiff = 0
        for (i in 0 until frames) {
            val l = passOut.getShort().toInt()
            val r = passOut.getShort().toInt()
            maxDiff = maxOf(maxDiff, abs(l - r))
        }
        assertEquals(0, maxDiff)

        // Orbit OFF -> EightDAudioProcessor applies stereo panning
        fx.imager8d = SpatialImager8dParams(orbitMode = SpatialOrbitMode.OFF)
        input.rewind()
        proc.queueInput(input)
        val panOut = proc.getOutput().order(ByteOrder.nativeOrder())
        var panDiff = 0
        for (i in 0 until frames) {
            val l = panOut.getShort().toInt()
            val r = panOut.getShort().toInt()
            panDiff = maxOf(panDiff, abs(l - r))
        }
        assertTrue(panDiff > 100)
    }

    @Test
    fun `16d multiband split preserves midWidth stereo image when imagerEnabled is true`() {
        val frames = 4096
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / 48_000.0) * 10000.0).toInt().toShort()
            input.putShort(s)
            input.putShort((-s).toShort())
        }

        fun runMode16d(imagerEnabled: Boolean, midWidth: Float = 1f): Int {
            val fx = AudioFxService()
            fx.imager8d = SpatialImager8dParams(
                orbitMode = SpatialOrbitMode.MODE_16D,
                orbitDepth = 0f,
                imagerEnabled = imagerEnabled,
                lowWidth = 1f,
                midWidth = midWidth,
                highWidth = 1f,
            )
            val proc = Multiband8d16dAudioProcessor(fx)
            proc.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
            proc.flush()
            input.rewind()
            proc.queueInput(input)
            val out = proc.getOutput().order(ByteOrder.nativeOrder())
            var maxSide = 0
            for (i in 0 until frames) {
                val l = out.getShort().toInt()
                val r = out.getShort().toInt()
                if (i >= frames - 512) {
                    maxSide = maxOf(maxSide, abs(l - r))
                }
            }
            return maxSide
        }

        val sideWithImager = runMode16d(imagerEnabled = true, midWidth = 1f)
        val sideWithoutImager = runMode16d(imagerEnabled = false, midWidth = 1f)
        val sideWideMid = runMode16d(imagerEnabled = true, midWidth = 1.8f)
        val sideMonoMid = runMode16d(imagerEnabled = true, midWidth = 0f)
        // Neutral 1.0x width when imagerEnabled=false matches imagerEnabled=true with midWidth=1.0f; widening boosts side and 0f collapses to mono
        assertEquals("Expected imagerEnabled=false ($sideWithoutImager) and midWidth=1.0f ($sideWithImager) to preserve 1.0x stereo width", sideWithoutImager, sideWithImager)
        assertTrue("Expected midWidth=1.8f ($sideWideMid) to widen stereo side over 1.0x ($sideWithImager)", sideWideMid > (sideWithImager * 1.4).toInt())
        assertTrue("Expected midWidth=0 ($sideMonoMid) to collapse mid-band side energy vs ($sideWithImager)", sideMonoMid < sideWithImager / 4)
    }

    @Test
    fun `master dsp auto headroom prevents positive eq boost from clipping`() {
        val dsp = MasterAudioDspProcessor()
        dsp.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        dsp.flush()

        // Single 15-band +12 dB peak at 1 kHz (index 8) with auto-headroom (-12 dB) -> 0 dB net gain (no +1 dB boost)
        dsp.updateState(
            AudioPlaybackState(
                eqEnabled = true,
                eqBandGains = List(15) { if (it == 8) 12f else 0f }
            )
        )

        val frames = 2048
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / 48_000.0) * 24000.0).toInt().toShort()
            input.putShort(s)
            input.putShort(s)
        }
        input.rewind()
        dsp.queueInput(input)
        val out = dsp.getOutput().order(ByteOrder.nativeOrder())
        var maxPeak = 0
        for (i in 0 until frames) {
            val l = abs(out.getShort().toInt())
            val r = abs(out.getShort().toInt())
            if (i >= frames - 512) {
                maxPeak = maxOf(maxPeak, l, r)
            }
        }
        assertTrue("Expected unity peak <= 24800, got $maxPeak", maxPeak <= 24_800)
        assertTrue("Expected signal preserved >= 23000, got $maxPeak", maxPeak >= 23_000)

        // Also verify 10-band autoPreamp reduces output peak compared to autoPreamp=false (below soft-limiter threshold)
        val quietInput = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / 48_000.0) * 8000.0).toInt().toShort()
            quietInput.putShort(s)
            quietInput.putShort(s)
        }
        dsp.updateState(AudioPlaybackState(eqEnabled = false))
        val gains10 = FloatArray(10) { if (it == 5) 6f else 0f }
        dsp.updateFromAudioLab10Band(enabled = true, gains10 = gains10, preampDb = 0f, autoPreamp = true)
        quietInput.rewind()
        dsp.queueInput(quietInput)
        val autoOut = dsp.getOutput().order(ByteOrder.nativeOrder())
        var autoPeak = 0
        for (i in 0 until frames) {
            val l = abs(autoOut.getShort().toInt())
            if (i >= frames - 512) autoPeak = maxOf(autoPeak, l)
        }

        dsp.updateFromAudioLab10Band(enabled = true, gains10 = gains10, preampDb = 0f, autoPreamp = false)
        quietInput.rewind()
        dsp.queueInput(quietInput)
        val manualOut = dsp.getOutput().order(ByteOrder.nativeOrder())
        var manualPeak = 0
        for (i in 0 until frames) {
            val l = abs(manualOut.getShort().toInt())
            if (i >= frames - 512) manualPeak = maxOf(manualPeak, l)
        }
        assertTrue("Expected autoPreamp=true peak ($autoPeak) < autoPreamp=false peak ($manualPeak)", autoPeak < (manualPeak * 0.6).toInt())
    }

    @Test
    fun `desktop audio backend matches source sample rate for online streams in bit-perfect mode`() {
        assertTrue(DesktopAudioBackend.isOnlineUri("https://example.com/audio.webm"))
        assertTrue(DesktopAudioBackend.isOnlineUri("http://example.com/audio.m4a"))
        assertTrue(DesktopAudioBackend.isOnlineUri("online://abc12345678"))
        assertFalse(DesktopAudioBackend.isOnlineUri("C:\\Music\\track.flac"))

        // True bit-perfect matches the source sample rate (no fake 96 kHz upsampling)
        assertEquals(
            48_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 48_000,
                isOnline = true,
                wantsBitPerfect = true,
                lineSupportCheck = { it == 96_000 || it == 48_000 }
            )
        )
        assertEquals(
            44_100,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 44_100,
                isOnline = true,
                wantsBitPerfect = true,
                lineSupportCheck = { it == 96_000 || it == 44_100 }
            )
        )
        assertEquals(
            96_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 96_000,
                isOnline = true,
                wantsBitPerfect = true,
                lineSupportCheck = { it == 96_000 || it == 48_000 }
            )
        )

        // Fallback when source rate not supported
        assertEquals(
            48_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 44_100,
                isOnline = true,
                wantsBitPerfect = true,
                lineSupportCheck = { it == 48_000 }
            )
        )

        // Local lossless stays bit-exact at native rate
        assertEquals(
            44_100,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 44_100,
                isOnline = false,
                wantsBitPerfect = true,
                lineSupportCheck = { true }
            )
        )
        assertEquals(
            192_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 192_000,
                isOnline = false,
                wantsBitPerfect = true,
                lineSupportCheck = { true }
            )
        )

        // Bit-perfect off -> 48 kHz default callback rate
        assertEquals(
            48_000,
            DesktopAudioBackend.resolveTargetSampleRateHz(
                inputSampleRateHz = 96_000,
                isOnline = true,
                wantsBitPerfect = false,
                lineSupportCheck = { true }
            )
        )
    }

    private fun syntheticTrackAnalysis(bpm: Float, key: String, durationMs: Long): TrackAnalysis {
        val beatMs = 60_000.0 / bpm
        val beatCount = (durationMs / beatMs).toInt()
        val beats = LongArray(beatCount) { i -> (i * beatMs).toLong() }
        val bars = IntArray((beatCount + 3) / 4) { it * 4 }
        val secs = (durationMs / 1000L).toInt().coerceAtLeast(1)
        return TrackAnalysis(
            analyzedMs = durationMs,
            complete = true,
            bpm = bpm,
            bpmConfidence = 0.92f,
            beatsMs = beats,
            barBeats = bars,
            sectionBars = intArrayOf(0, bars.size / 2),
            key = key,
            keyConfidence = 0.85f,
            leadingSilenceEndMs = 0L,
            trailingSilenceStartMs = durationMs - 500L,
            energy = FloatArray(secs) { 0.65f },
            bass = FloatArray(secs) { 0.55f },
            brightness = FloatArray(secs) { 0.50f },
            vibe = Vibe(energy = 0.65f, danceability = 0.72f, brightness = 0.50f, bassWeight = 0.55f, minor = true),
            vocal = FloatArray(secs) { 0.20f },
            waveform = FloatArray(secs * 10) { 0.5f },
        )
    }

    private fun buildWavHeader(sampleRateHz: Int, channels: Int, bitsPerSample: Int, dataSize: Int): ByteArray {
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(channels.toShort())
        buf.putInt(sampleRateHz)
        buf.putInt(sampleRateHz * channels * (bitsPerSample / 8))
        buf.putShort((channels * (bitsPerSample / 8)).toShort())
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        return buf.array()
    }

    private fun buildFlacHeader(sampleRateHz: Int, channels: Int, bitsPerSample: Int, totalSamples: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        out.write(0x80) // last metadata block, STREAMINFO (0)
        out.write(0); out.write(0); out.write(34)
        val info = ByteArray(34)
        val sr = sampleRateHz and 0xFFFFF
        val chBits = (channels - 1) and 0x7
        val bpsBits = (bitsPerSample - 1) and 0x1F
        info[10] = ((sr ushr 12) and 0xFF).toByte()
        info[11] = ((sr ushr 4) and 0xFF).toByte()
        info[12] = (((sr and 0xF) shl 4) or (chBits shl 1) or ((bpsBits ushr 4) and 0x1)).toByte()
        info[13] = (((bpsBits and 0xF) shl 4) or ((totalSamples ushr 32) and 0xF).toInt()).toByte()
        info[14] = ((totalSamples ushr 24) and 0xFF).toByte()
        info[15] = ((totalSamples ushr 16) and 0xFF).toByte()
        info[16] = ((totalSamples ushr 8) and 0xFF).toByte()
        info[17] = (totalSamples and 0xFF).toByte()
        out.write(info)
        return out.toByteArray()
    }

    private fun buildAiffHeader(sampleRateHz: Int, channels: Int, bitsPerSample: Int, numFrames: Int): ByteArray {
        val buf = ByteBuffer.allocate(54).order(ByteOrder.BIG_ENDIAN)
        buf.put("FORM".toByteArray(Charsets.US_ASCII))
        buf.putInt(46)
        buf.put("AIFF".toByteArray(Charsets.US_ASCII))
        buf.put("COMM".toByteArray(Charsets.US_ASCII))
        buf.putInt(18)
        buf.putShort(channels.toShort())
        buf.putInt(numFrames)
        buf.putShort(bitsPerSample.toShort())
        // 80-bit IEEE extended float for sampleRateHz
        var exp = 16383 + 63
        var mantissa = sampleRateHz.toLong()
        while ((mantissa and (1L shl 63)) == 0L) {
            mantissa = mantissa shl 1
            exp--
        }
        buf.putShort(exp.toShort())
        buf.putLong(mantissa)
        return buf.array()
    }

    private fun buildDsfHeader(dsdRateHz: Int, channels: Int, sampleCount: Long): ByteArray {
        val buf = ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("DSD ".toByteArray(Charsets.US_ASCII))
        buf.putLong(28L)
        buf.putLong(256L)
        buf.putLong(0L)
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putLong(52L)
        buf.putInt(1)
        buf.putInt(0)
        buf.putInt(2)
        buf.putInt(channels)
        buf.putInt(dsdRateHz)
        buf.putInt(1)
        buf.putLong(sampleCount)
        buf.putInt(4096)
        buf.putInt(0)
        return buf.array()
    }

    private fun buildDffHeader(dsdRateHz: Int, channels: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun beInt(v: Int) {
            out.write((v ushr 24) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write(v and 0xFF)
        }
        fun beLong(v: Long) {
            beInt((v ushr 32).toInt())
            beInt(v.toInt())
        }
        out.write("FRM8".toByteArray(Charsets.US_ASCII)); beLong(64L)
        out.write("DSD ".toByteArray(Charsets.US_ASCII))
        // FVER chunk
        out.write("FVER".toByteArray(Charsets.US_ASCII)); beLong(4L); beInt(0x01050000)
        // PROP chunk
        val propDataLen = 4L + (12L + 4L) + (12L + 2L + 2L * channels)
        out.write("PROP".toByteArray(Charsets.US_ASCII)); beLong(propDataLen)
        out.write("SND ".toByteArray(Charsets.US_ASCII))
        out.write("FS  ".toByteArray(Charsets.US_ASCII)); beLong(4L); beInt(dsdRateHz)
        out.write("CHNL".toByteArray(Charsets.US_ASCII)); beLong((2 + 2 * channels).toLong())
        out.write((channels ushr 8) and 0xFF); out.write(channels and 0xFF)
        repeat(channels) { out.write("SLFT".toByteArray(Charsets.US_ASCII).copyOf(2)) }
        return out.toByteArray()
    }
}

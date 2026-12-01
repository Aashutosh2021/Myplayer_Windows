package com.example.myplayer.myplayerfx

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.myplayer.myplayerfx.audio.EightDAudioProcessor
import com.example.myplayer.myplayerfx.audio.EightDParams
import com.example.myplayer.myplayerfx.audio.Multiband8d16dAudioProcessor
import com.example.myplayer.myplayerfx.audio.SpatialAudioProcessor
import com.example.myplayer.myplayerfx.audio.SpatialImager8dParams
import com.example.myplayer.myplayerfx.audio.SpatialMode
import com.example.myplayer.myplayerfx.audio.SpatialOrbitMode
import com.example.myplayer.myplayerfx.audio.SpatialParams
import com.example.myplayer.myplayerfx.audio.VolumeCurve
import com.example.myplayer.myplayerfx.mixer.FxKind
import com.example.myplayer.myplayerfx.mixer.KindOrigin
import com.example.myplayer.myplayerfx.mixer.MixerNative
import com.example.myplayer.myplayerfx.mixer.MixerStore
import com.example.myplayer.myplayerfx.stage.StageListener
import com.example.myplayer.myplayerfx.stage.StageNative
import com.example.myplayer.myplayerfx.stage.StageObject
import com.example.myplayer.myplayerfx.stage.StageParams
import com.example.myplayer.myplayerfx.stage.StagePresets
import com.example.myplayer.myplayerfx.stage.StageSettings
import com.example.myplayer.myplayerfx.stage.StageSource
import com.example.myplayer.myplayerfx.stage.StageSpeakers
import com.example.myplayer.myplayerfx.stage.StageWalls
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

@UnstableApi
class MochiDesktopAudioFxTest {

    private val stereoFormat = AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)

    private fun makeSineStereoShorts(
        frames: Int = 4800,
        sampleRate: Int = 48000,
        amplitude: Int = 16000,
        freqHz: Double = 440.0,
    ): ShortArray {
        val pcm = ShortArray(frames * 2)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toInt().toShort()
            pcm[i * 2] = s
            pcm[i * 2 + 1] = s
        }
        return pcm
    }

    private fun makeAsymmetricStereoShorts(
        frames: Int = 1024,
        leftVal: Short = 14000,
        rightVal: Short = -4000,
    ): ShortArray {
        val pcm = ShortArray(frames * 2)
        for (i in 0 until frames) {
            pcm[i * 2] = leftVal
            pcm[i * 2 + 1] = rightVal
        }
        return pcm
    }

    private fun shortsToBytes(samples: ShortArray): ByteArray {
        val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder())
        for (s in samples) buf.putShort(s)
        return buf.array()
    }

    private fun processBytes(processor: AudioProcessor, inputBytes: ByteArray): ByteArray {
        val inBuf = ByteBuffer.allocateDirect(inputBytes.size).order(ByteOrder.nativeOrder())
        inBuf.put(inputBytes)
        inBuf.flip()
        processor.queueInput(inBuf)
        val outBuf = processor.getOutput().order(ByteOrder.nativeOrder())
        val out = ByteArray(outBuf.remaining())
        outBuf.get(out)
        return out
    }

    private fun bytesToShorts(bytes: ByteArray): ShortArray {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
        val shorts = ShortArray(bytes.size / 2)
        for (i in shorts.indices) {
            shorts[i] = buf.getShort()
        }
        return shorts
    }

    // -------------------------------------------------------------------------
    // 1. EightDAudioProcessor (Panning + Built-in Freeverb Tail + Bit-Perfect)
    // -------------------------------------------------------------------------

    @Test
    fun eightD_activePanningAndRoomTailModifiesStereoSmoothlyWithoutClipping() {
        val service = AudioFxService().apply {
            eightD = EightDParams(
                enabled = true,
                rotationSpeedHz = 0.5f,
                depth = 1.0f,
                reverbLevel = 0.5f,
            )
        }
        val processor = EightDAudioProcessor(service)
        assertEquals(stereoFormat, processor.configure(stereoFormat))
        processor.flush()

        assertFalse("Active 8D must not report canBypass()", processor.canBypass())

        val dry1 = makeSineStereoShorts(frames = 4800, amplitude = 28000)
        val dry2 = makeSineStereoShorts(frames = 4800, amplitude = 28000)
        val out1 = bytesToShorts(processBytes(processor, shortsToBytes(dry1)))
        val out2 = bytesToShorts(processBytes(processor, shortsToBytes(dry2)))

        assertEquals(dry1.size, out1.size)
        assertEquals(dry2.size, out2.size)
        assertFalse("8D output after ramp-up must differ from dry input", dry2.contentEquals(out2))

        var maxChannelDelta = 0
        for (i in 0 until 4800) {
            val l = out2[i * 2].toInt()
            val r = out2[i * 2 + 1].toInt()
            assertTrue("Left sample in range", l in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt())
            assertTrue("Right sample in range", r in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt())
            val delta = abs(l - r)
            if (delta > maxChannelDelta) maxChannelDelta = delta
        }
        assertTrue("8D panning should create clear L/R separation (delta=$maxChannelDelta)", maxChannelDelta > 1000)

        // Built-in Freeverb room tail should continue briefly on silent buffer when reverbLevel > 0
        val silence = ShortArray(2048 * 2)
        val tailOut = bytesToShorts(processBytes(processor, shortsToBytes(silence)))
        val maxTail = tailOut.maxOf { abs(it.toInt()) }
        assertTrue("Built-in Freeverb room tail should decay after signal (maxTail=$maxTail)", maxTail > 50)
    }

    @Test
    fun eightD_bitPerfectBypass_reportsCanBypassAndCopiesBitForBit() {
        val service = AudioFxService().apply {
            eightD = EightDParams(enabled = true, rotationSpeedHz = 0.5f, depth = 1.0f, reverbLevel = 0.6f)
            bitPerfectBypass = true
        }
        val processor = EightDAudioProcessor(service)
        processor.configure(stereoFormat)
        processor.flush()

        assertTrue("bitPerfectBypass must make canBypass() return true", processor.canBypass())
        val dryBytes = shortsToBytes(makeSineStereoShorts(frames = 2048, amplitude = 24000))
        val outBytes = processBytes(processor, dryBytes)
        assertArrayEquals("bitPerfectBypass must copy PCM bit-for-bit untouched", dryBytes, outBytes)
    }

    // -------------------------------------------------------------------------
    // 2. StageNative + StageAudioProcessor (Pure-Kotlin 3D Sims + /stage_hrtf.bin)
    // -------------------------------------------------------------------------

    @Test
    fun stage_loadsHrtfProcessesAudioPopulatesLevelsAndRespectsBitPerfect() {
        assertTrue("stage_hrtf.bin must load on JVM classpath", StageNative.ensureHrtfLoaded(Context.DEFAULT))

        val service = AudioFxService().apply {
            stage = StagePresets.All.first { it.id == "front_row" }
                .let { preset -> StagePresets.apply(StageSettings(enabled = true), preset) }
                .toParams(speaker = false)
        }
        val processor = com.example.myplayer.myplayerfx.audio.StageAudioProcessor(service, Context.DEFAULT)
        assertEquals(stereoFormat, processor.configure(stereoFormat))
        processor.flush()

        assertFalse("Active 3D Sims must not report canBypass()", processor.canBypass())
        val dryBytes = shortsToBytes(makeSineStereoShorts(frames = 4096, amplitude = 20000, freqHz = 520.0))
        val outBytes = processBytes(processor, dryBytes)
        assertEquals(dryBytes.size, outBytes.size)
        assertFalse("Stage output must differ from dry stereo", dryBytes.contentEquals(outBytes))
        assertTrue("Stage levels should report non-zero signal energy", service.stageLevels.any { it > 0.001f })

        service.bitPerfectBypass = true
        assertTrue("bitPerfectBypass must force StageAudioProcessor canBypass()", processor.canBypass())
        val bypassOut = processBytes(processor, dryBytes)
        assertArrayEquals("Stage bitPerfectBypass must copy PCM bit-for-bit untouched", dryBytes, bypassOut)
        processor.reset()
    }

    // -------------------------------------------------------------------------
    // 3. Multiband8d16dAudioProcessor (16D Split + 3-Band Imager + Surround+)
    // -------------------------------------------------------------------------

    @Test
    fun multiband16d_processesAudioAndRespectsBitPerfectBypass() {
        val service = AudioFxService().apply {
            imager8d = SpatialImager8dParams(
                orbitMode = SpatialOrbitMode.MODE_16D,
                orbitSpeedHz = 0.25f,
                orbitDepth = 0.9f,
                imagerEnabled = true,
                lowWidth = 0.2f,
                midWidth = 1.4f,
                highWidth = 1.6f,
                headphoneSurroundPlus = true,
            )
        }
        val processor = Multiband8d16dAudioProcessor(service)
        assertEquals(stereoFormat, processor.configure(stereoFormat))
        processor.flush()

        val dryBytes = shortsToBytes(makeAsymmetricStereoShorts(frames = 2048, leftVal = 12000, rightVal = -3000))
        val wetBytes = processBytes(processor, dryBytes)
        assertEquals(dryBytes.size, wetBytes.size)
        assertFalse("16D + Imager must modify asymmetric stereo", dryBytes.contentEquals(wetBytes))

        service.bitPerfectBypass = true
        val bypassBytes = processBytes(processor, dryBytes)
        assertArrayEquals("bitPerfectBypass must pass PCM bit-for-bit untouched", dryBytes, bypassBytes)
    }

    // -------------------------------------------------------------------------
    // 4. SpatialAudioProcessor
    // -------------------------------------------------------------------------

    @Test
    fun spatial_stageActiveForcesStereoCrossfeedAndSpeakersToStepAside_whileMonoStillFoldsDown() {
        for (mode in listOf(SpatialMode.Crossfeed, SpatialMode.Speakers)) {
            val service = AudioFxService().apply {
                spatial = SpatialParams(enabled = true, mode = mode, mono = false, amount = 1f)
                stage = StageSettings(enabled = true).toParams(speaker = false)
            }
            val processor = SpatialAudioProcessor(service)
            assertEquals(stereoFormat, processor.configure(stereoFormat))
            processor.flush()

            assertTrue("Stage active with mono=false must allow Spatial ($mode) to bypass", processor.canBypass())
            val asymmetricBytes = shortsToBytes(makeAsymmetricStereoShorts(frames = 512, leftVal = 14000, rightVal = -4000))
            val steppedAsideOut = processBytes(processor, asymmetricBytes)
            assertArrayEquals("Spatial ($mode) must pass audio bit-for-bit when Stage is active and mono=false", asymmetricBytes, steppedAsideOut)

            service.spatial = SpatialParams(enabled = true, mode = mode, mono = true, amount = 1f)
            processor.flush()
            assertFalse("mono=true must disable bypass even when Stage is active ($mode)", processor.canBypass())

            val monoOut = bytesToShorts(processBytes(processor, asymmetricBytes))
            val expectedMono = (14000 + (-4000)) / 2
            for (f in 0 until 512) {
                val l = monoOut[f * 2].toInt()
                val r = monoOut[f * 2 + 1].toInt()
                assertTrue("Mono fold-down left expected ~$expectedMono, got $l", abs(l - expectedMono) <= 2)
                assertTrue("Mono fold-down right expected ~$expectedMono, got $r", abs(r - expectedMono) <= 2)
            }

            service.bitPerfectBypass = true
            assertTrue("bitPerfectBypass must override mono=true ($mode)", processor.canBypass())
            val bitPerfectOut = processBytes(processor, asymmetricBytes)
            assertArrayEquals("bitPerfectBypass must pass original untouched", asymmetricBytes, bitPerfectOut)
        }
    }

    // -------------------------------------------------------------------------
    // 5. Pure-Kotlin Mixer Engine (All 13 Built-ins, Routing, Tail, Liveprog)
    // -------------------------------------------------------------------------

    @Test
    fun mixerEngine_registersAll13BuiltinsProcessesAudioRendersTailAndChecksScripts() {
        val kinds = FxKind.parseAll(MixerNative.builtins(), KindOrigin.BuiltIn, null)
        assertEquals("Mixer must register all 13 built-in FX", 13, kinds.size)
        val keys = kinds.map { it.key }.toSet()
        assertTrue(keys.contains("mochy.space"))
        assertTrue(keys.contains("mochy.progenitor"))
        assertTrue(keys.contains("mochy.eq"))
        assertTrue(keys.contains("mochy.utility"))

        // Render reverb impulse tail for mochy.progenitor
        val reverbKind = kinds.first { it.key == "mochy.progenitor" }
        val tail = MixerNative.renderTail(
            type = reverbKind.engineType,
            source = reverbKind.engineSource,
            vars = emptyArray(),
            values = reverbKind.defaults.toFloatArray(),
            rate = 48000,
            seconds = 0.8f,
            points = 32,
        )
        assertEquals(32 * 4 + 4, tail.size)
        val bandPoints = tail.take(32 * 4)
        assertTrue(
            "Rendered tail must contain finite dB samples above floor",
            bandPoints.all { it.isFinite() } && bandPoints.any { it > -119f },
        )

        // EEL2 script validation
        val validCheck = MixerNative.checkScript("@init\ng = 1.0;\n@sample\nspl0 = spl0 * g;\nspl1 = spl1 * g;")
        assertTrue("Valid EEL2 script check must return empty error: '$validCheck'", validCheck.isEmpty())

        // Process PCM through active Mixer bus chain with utility +6 dB gain
        val utilKind = kinds.first { it.key == "mochy.utility" }
        val utilValues = utilKind.defaults.toFloatArray().apply { this[0] = 6.0f }
        MixerNative.begin()
        MixerNative.bus(0, songIn = true, focus = MixerNative.FocusAll, sends = 1 shl MixerNative.Master, master = false)
        MixerNative.bus(MixerNative.Master, songIn = false, focus = MixerNative.FocusAll, sends = 0, master = true)
        MixerNative.slot(0, uid = 101L, type = utilKind.engineType, source = utilKind.engineSource, vars = emptyArray(), revision = 1, values = utilValues)
        MixerNative.sendLevel(0, MixerNative.Master, 1f)
        MixerNative.commit(enabled = true)

        val handle = MixerNative.create(48000, 2)
        assertTrue("MixerNative.create must return valid handle", handle != 0L)
        val inSamples = makeSineStereoShorts(frames = 2048, amplitude = 6000)
        val inBuf = ByteBuffer.allocateDirect(inSamples.size * 2).order(ByteOrder.nativeOrder())
        for (s in inSamples) inBuf.putShort(s)
        inBuf.flip()
        val outBuf = ByteBuffer.allocateDirect(inSamples.size * 2).order(ByteOrder.nativeOrder())

        // Allow async graph worker to finish initial rebuild if needed, then process
        var processed = false
        for (attempt in 0 until 20) {
            outBuf.clear()
            if (MixerNative.process(handle, inBuf, 0, outBuf, 2048)) {
                processed = true
                break
            }
            Thread.sleep(10)
        }
        assertTrue("MixerNative.process should process active graph", processed)
        outBuf.order(ByteOrder.nativeOrder())
        val outShorts = ShortArray(inSamples.size) { outBuf.getShort() }
        val inPeak = inSamples.maxOf { abs(it.toInt()) }
        val outPeak = outShorts.maxOf { abs(it.toInt()) }
        assertTrue("Utility +6dB bus must amplify output ($outPeak vs $inPeak)", outPeak > inPeak * 1.4)
        MixerNative.destroy(handle)
    }

    // -------------------------------------------------------------------------
    // 6. VolumeCurve & FxPreset JSON Round-Trip
    // -------------------------------------------------------------------------

    @Test
    fun volumeCurve_and_fxPresetRoundTripPreserveAllFields() {
        val curve = VolumeCurve(enabled = true, exponent = 2f, limit = 0.8f)
        assertEquals(0.2f, curve.gain(0.5f), 1e-6f)
        assertEquals(0.8f, curve.gain(1f), 1e-6f)

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val original = FxPreset(
            id = "preset-win-custom",
            name = "Desktop Studio",
            reverb = ReverbSettings(enabled = true, mix = 0.42f, roomSize = 0.72f, damping = 0.38f, wet = 0.65f, dry = 0.95f, width = 0.9f, preDelayMs = 18f, lowCutHz = 210f, presetId = "hall"),
            eightD = EightDSettings(enabled = true, rotationSpeedHz = 0.25f, depth = 0.92f, reverbLevel = 0.55f),
            loudness = LoudnessSettings(enabled = true, boostDb = 6.5f, compression = 0.45f, presetName = "Warm"),
            spatial = SpatialSettings(enabled = true, isSpeakersMode = true, headShadowHz = 850f, crossfeedDb = -6.0f, speakerAngleDeg = 42f, amount = 0.88f, mono = false, surround = true),
            playback = PlaybackSettings(speed = 1.15f, preservePitch = false, pitchSemitones = -2.0f),
            volume = VolumeSettings(enabled = true, exponent = 2.6f, limit = 0.85f),
            stage = StageSettings(
                enabled = true,
                presetId = "front_row",
                objects = listOf(StageObject(id = 10, source = StageSource.Vocal, x = 0.1f, y = 0.4f, z = 0.5f, levelDb = 1.5f, width = 0.8f)),
                listener = StageListener(x = -0.05f, y = 0.33f, z = -0.25f, yaw = -12f),
                roomSize = 0.64f,
                walls = StageWalls.Concrete,
                roomAmount = 0.52f,
                levelDb = -1.5f,
                onSpeakers = StageSpeakers.Keep3D,
                outputKinds = mapOf("default" to false),
            ),
        )
        val encoded = json.encodeToString(FxPreset.serializer(), original)
        val decoded = json.decodeFromString(FxPreset.serializer(), encoded)
        assertEquals(original, decoded)
    }
}

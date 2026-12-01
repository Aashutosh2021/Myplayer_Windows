package com.example.myplayer.myplayerfx.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.myplayer.myplayerfx.AudioFxService
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

data class EightDParams(
    val enabled: Boolean = false,
    val rotationSpeedHz: Float = 0.15f,
    val depth: Float = 0.85f,
    val reverbLevel: Float = 0.4f,
)

/**
 * Pans the song slowly around the head with equal-power panning plus a built-in stereo Freeverb
 * room tail modulated by [EightDParams.reverbLevel] (since Windows lacks Android's PresetReverb).
 */
@UnstableApi
class EightDAudioProcessor(private val audioFx: AudioFxService) : BaseAudioProcessor() {
    private var sampleRate = 0
    private var phase = 0.0
    private var smoothedEnabled = 0f
    private var smoothedDepth = 0f
    private var smoothedWet = 0f
    private var pcm = ShortArray(0)

    private var combsL: Array<Comb> = emptyArray()
    private var combsR: Array<Comb> = emptyArray()
    private var allpassL: Array<Allpass> = emptyArray()
    private var allpassR: Array<Allpass> = emptyArray()
    private var builtSampleRate = 0
    private var roomEmpty = true

    // skips the buffer copy while 8d panning is turned off and settled or bit-perfect bypass is active.
    // When Multiband8d16dAudioProcessor handles 8D/16D panning (orbitMode != OFF), EightDAudioProcessor
    // only contributes its Freeverb room tail when reverbLevel > 0.
    fun canBypass(): Boolean {
        if (audioFx.bitPerfectBypass) {
            smoothedEnabled = 0f
            smoothedWet = 0f
            if (!roomEmpty) clearRoom()
            return true
        }
        val multibandHandlesPan = audioFx.imager8d.orbitMode != SpatialOrbitMode.OFF
        if (multibandHandlesPan && audioFx.eightD.reverbLevel <= 0f && smoothedWet == 0f) {
            if (!roomEmpty) clearRoom()
            return true
        }
        return sampleRate <= 0 || (!audioFx.eightD.enabled && smoothedEnabled == 0f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            sampleRate = 0
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        if (builtSampleRate != sampleRate) {
            buildRoom(sampleRate)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val byteCount = input.remaining()
        if (byteCount == 0) return
        if (sampleRate <= 0 || audioFx.bitPerfectBypass) {
            if (audioFx.bitPerfectBypass) {
                smoothedEnabled = 0f
                smoothedWet = 0f
                if (!roomEmpty) clearRoom()
            }
            val output = replaceOutputBuffer(byteCount)
            output.put(input)
            output.flip()
            return
        }

        val settings = audioFx.eightD
        val targetEnabled = if (settings.enabled) 1f else 0f
        // off and faded out, so the song goes through untouched instead of sin/cos + reverb per sample
        if (targetEnabled == 0f && smoothedEnabled == 0f) {
            if (!roomEmpty) clearRoom()
            val output = replaceOutputBuffer(byteCount)
            output.put(input)
            output.flip()
            return
        }

        if (builtSampleRate != sampleRate) buildRoom(sampleRate)
        roomEmpty = false

        val targetDepth = settings.depth.coerceIn(0f, 1f)
        val reverbLevel = settings.reverbLevel.coerceIn(0f, 1f)
        val roomSize: Float
        val damping: Float
        val targetWet: Float
        when {
            reverbLevel <= 0f -> {
                roomSize = 0.35f
                damping = 0.6f
                targetWet = 0f
            }
            reverbLevel < 0.4f -> {
                // Small Room
                roomSize = 0.45f
                damping = 0.55f
                targetWet = reverbLevel * 0.55f
            }
            reverbLevel < 0.75f -> {
                // Medium Room
                roomSize = 0.68f
                damping = 0.40f
                targetWet = reverbLevel * 0.65f
            }
            else -> {
                // Large Hall
                roomSize = 0.86f
                damping = 0.25f
                targetWet = reverbLevel * 0.75f
            }
        }
        val feedback = roomSize * ScaleRoom + OffsetRoom
        val damp = damping * ScaleDamp
        for (c in combsL) c.set(feedback, damp)
        for (c in combsR) c.set(feedback, damp)

        val speed = settings.rotationSpeedHz.coerceIn(0.05f, 0.5f).toDouble()
        val multibandHandlesPan = audioFx.imager8d.orbitMode != SpatialOrbitMode.OFF
        val smoothingStep = 1f / (sampleRate * SmoothingSeconds).coerceAtLeast(1f)
        val reverbSmoothStep = 1f / (sampleRate * ReverbSmoothSeconds).coerceAtLeast(1f)
        val output = replaceOutputBuffer(byteCount).order(ByteOrder.nativeOrder())
        val frameCount = byteCount / StereoFrameBytes
        val sampleCount = frameCount * 2
        if (pcm.size < sampleCount) pcm = ShortArray(sampleCount)
        input.asShortBuffer().get(pcm, 0, sampleCount)
        input.position(input.position() + sampleCount * 2)
        val phaseStep = TwoPi * speed / sampleRate
        val scale = 1f / 32768f

        var idx = 0
        var frame = 0
        while (frame < frameCount) {
            val block = min(TrigBlockFrames, frameCount - frame)
            val gainLeft: Float
            val gainRight: Float
            if (multibandHandlesPan) {
                gainLeft = 1f
                gainRight = 1f
            } else {
                val pan = sin(phase) * smoothedDepth
                val theta = (pan + 1.0) * PI / 4.0
                gainLeft = cos(theta).toFloat()
                gainRight = sin(theta).toFloat()
            }
            for (b in 0 until block) {
                smoothedEnabled = approach(smoothedEnabled, targetEnabled, smoothingStep)
                smoothedDepth = approach(smoothedDepth, targetDepth, smoothingStep)
                smoothedWet = approach(smoothedWet, targetWet, reverbSmoothStep)

                val dryL = pcm[idx] * scale
                val dryR = pcm[idx + 1] * scale
                val panL = dryL * gainLeft
                val panR = dryR * gainRight

                val finalL: Float
                val finalR: Float
                if (smoothedWet > 1e-5f || targetWet > 0f) {
                    val send = (panL + panR) * FixedGain + AntiDenormal
                    var accL = 0f
                    var accR = 0f
                    for (c in combsL) accL += c.process(send)
                    for (a in allpassL) accL = a.process(accL)
                    for (c in combsR) accR += c.process(send)
                    for (a in allpassR) accR = a.process(accR)

                    val wetL = accL * Wet1 + accR * Wet2
                    val wetR = accR * Wet1 + accL * Wet2
                    val roomL = panL * (1f - smoothedWet * 0.25f) + wetL * smoothedWet
                    val roomR = panR * (1f - smoothedWet * 0.25f) + wetR * smoothedWet
                    finalL = dryL + (roomL - dryL) * smoothedEnabled
                    finalR = dryR + (roomR - dryR) * smoothedEnabled
                } else {
                    finalL = dryL + (panL - dryL) * smoothedEnabled
                    finalR = dryR + (panR - dryR) * smoothedEnabled
                }

                pcm[idx] = toPcm(finalL)
                pcm[idx + 1] = toPcm(finalR)
                idx += 2
            }
            phase = (phase + phaseStep * block) % TwoPi
            frame += block
        }
        output.asShortBuffer().put(pcm, 0, sampleCount)
        output.position(sampleCount * 2)
        output.put(input)
        output.flip()
    }

    override fun onFlush() {
        phase = 0.0
        smoothedEnabled = 0f
        smoothedDepth = audioFx.eightD.depth.coerceIn(0f, 1f)
        smoothedWet = 0f
        clearRoom()
    }

    override fun onReset() {
        sampleRate = 0
        builtSampleRate = 0
        phase = 0.0
        smoothedEnabled = 0f
        smoothedDepth = 0f
        smoothedWet = 0f
        clearRoom()
    }

    private fun buildRoom(rate: Int) {
        val k = rate / 44_100f
        combsL = Array(CombTuning.size) { Comb((CombTuning[it] * k).roundToInt()) }
        combsR = Array(CombTuning.size) { Comb(((CombTuning[it] + StereoSpread) * k).roundToInt()) }
        allpassL = Array(AllpassTuning.size) { Allpass((AllpassTuning[it] * k).roundToInt()) }
        allpassR = Array(AllpassTuning.size) { Allpass(((AllpassTuning[it] + StereoSpread) * k).roundToInt()) }
        builtSampleRate = rate
        roomEmpty = false
        clearRoom()
    }

    private fun clearRoom() {
        combsL.forEach { it.clear() }
        combsR.forEach { it.clear() }
        allpassL.forEach { it.clear() }
        allpassR.forEach { it.clear() }
        roomEmpty = true
    }

    private fun approach(current: Float, target: Float, step: Float): Float = when {
        current < target -> min(target, current + step)
        current > target -> max(target, current - step)
        else -> current
    }

    private class Comb(size: Int) {
        private val line = FloatArray(size.coerceAtLeast(1))
        private var index = 0
        private var store = 0f
        private var feedback = 0.84f
        private var damp1 = 0.2f
        private var damp2 = 0.8f

        fun set(feedback: Float, damp: Float) {
            this.feedback = feedback
            damp1 = damp
            damp2 = 1f - damp
        }

        fun process(input: Float): Float {
            val output = line[index]
            store = output * damp2 + store * damp1
            line[index] = input + store * feedback
            index = if (index + 1 == line.size) 0 else index + 1
            return output
        }

        fun clear() {
            line.fill(0f)
            store = 0f
        }
    }

    private class Allpass(size: Int) {
        private val line = FloatArray(size.coerceAtLeast(1))
        private var index = 0

        fun process(input: Float): Float {
            val buffered = line[index]
            line[index] = input + buffered * 0.5f
            index = if (index + 1 == line.size) 0 else index + 1
            return buffered - input
        }

        fun clear() = line.fill(0f)
    }

    private companion object {
        const val StereoFrameBytes = 4
        const val TrigBlockFrames = 16
        const val SmoothingSeconds = 0.01f
        const val ReverbSmoothSeconds = 0.05f
        const val TwoPi = 2.0 * PI

        val CombTuning = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val AllpassTuning = intArrayOf(556, 441, 341, 225)
        const val StereoSpread = 23
        const val FixedGain = 0.015f
        const val ScaleWet = 1.8f
        const val Wet1 = ScaleWet * 0.85f
        const val Wet2 = ScaleWet * 0.15f
        const val ScaleDamp = 0.4f
        const val ScaleRoom = 0.28f
        const val OffsetRoom = 0.7f
        const val AntiDenormal = 1e-18f
        const val Knee = 0.90f

        fun toPcm(sample: Float): Short {
            val a = abs(sample)
            val shaped = if (a <= Knee) sample else {
                (Knee + (1f - Knee) * tanh((a - Knee) / (1f - Knee))) * if (sample < 0f) -1f else 1f
            }
            return (shaped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

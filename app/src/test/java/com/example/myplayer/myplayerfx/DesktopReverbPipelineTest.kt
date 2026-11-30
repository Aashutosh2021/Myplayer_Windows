package com.example.myplayer.myplayerfx

import com.example.myplayer.playback.dsp.MasterAudioDspProcessor
import com.example.myplayer.playback.dsp.SpatialAudioProcessor
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DesktopReverbPipelineTest {

    private fun makeStereoPcmBytes(frames: Int, withTone: Boolean, sampleRate: Int = 48000): ByteArray {
        val buf = ByteBuffer.allocate(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = if (withTone) {
                (sin(2.0 * PI * 440.0 * i / sampleRate) * 16000.0).toInt().toShort()
            } else {
                0
            }
            buf.putShort(s)
            buf.putShort(s)
        }
        return buf.array()
    }

    private fun maxAbsSample(pcm: ByteArray): Int {
        val buf = ByteBuffer.wrap(pcm).order(ByteOrder.nativeOrder())
        var max = 0
        while (buf.remaining() >= 2) {
            val a = abs(buf.getShort().toInt())
            if (a > max) max = a
        }
        return max
    }

    @Test
    fun desktopPipeline_reverbDisabledVsEnabled_producesTailInTrailingSilence() {
        val fxService = AudioFxService()
        DesktopMyPlayerDspPipeline.install(
            fxService,
            MasterAudioDspProcessor(),
            SpatialAudioProcessor()
        )
        DesktopMyPlayerDspPipeline.beginStream(48000, 2)
        MyPlayerAudioFxDspBridge.attach(fxService)

        val burst = makeStereoPcmBytes(frames = 9600, withTone = true)
        val silence = makeStereoPcmBytes(frames = 9600, withTone = false)

        val prevEnabled = MyPlayerAudioFxDspBridge.reverbEnabled
        try {
            // 1. Reverb OFF: trailing silence must remain silent
            MyPlayerAudioFxDspBridge.reverbEnabled = false
            MyPlayerAudioFxDspBridge.pushFx()
            DesktopMyPlayerDspPipeline.onTrackChange()
            DesktopMyPlayerDspPipeline.process(burst, burst.size)
            val dryTail = DesktopMyPlayerDspPipeline.process(silence, silence.size)
            assertEquals("Trailing silence should remain zero when reverb is off", 0, maxAbsSample(dryTail))

            // 2. Reverb ON: trailing silence must contain a non-zero reverb tail
            MyPlayerAudioFxDspBridge.reverbEnabled = true
            MyPlayerAudioFxDspBridge.pushFx()
            DesktopMyPlayerDspPipeline.onTrackChange()
            DesktopMyPlayerDspPipeline.process(burst, burst.size)
            val wetTail = DesktopMyPlayerDspPipeline.process(silence, silence.size)
            val peak = maxAbsSample(wetTail)
            assertTrue("Expected non-zero reverb tail in trailing silence, got peak=$peak", peak > 50)
        } finally {
            MyPlayerAudioFxDspBridge.reverbEnabled = prevEnabled
            MyPlayerAudioFxDspBridge.pushFx()
        }
    }
}

package com.example.myplayer.playback

import com.example.myplayer.myplayerfx.DesktopMyPlayerDspPipeline
import com.example.myplayer.playback.dsp.MyPlayerCrossmixRole
import com.example.myplayer.playback.dsp.MyPlayerCrossmixStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopCrossfadeHandoffTest {

    @Test
    fun setCrossfadeEnvelope_preservesDualDeckCrossfadeUntilFinishOrAbort() {
        try {
            DesktopAudioBackend.isCrossfading = true
            DesktopAudioBackend.isExternallyManagedCrossfade = true
            DesktopAudioBackend.isAutoCrossfadePending = true

            // AutoMix / scripted mode sets player.volume = 1.0f before track switch; must not cancel crossfade
            DesktopAudioBackend.setCrossfadeEnvelope(1.0f)
            assertTrue(DesktopAudioBackend.isCrossfading)

            // Auto track-switch consumes isAutoCrossfadePending while preserving active dual-deck crossfade
            DesktopAudioBackend.prepareForTrackSwitch()
            assertFalse(DesktopAudioBackend.isAutoCrossfadePending)
            assertTrue(DesktopAudioBackend.isCrossfading)

            // Manual skip (isAutoCrossfadePending = false) aborts active crossfade cleanly
            DesktopAudioBackend.prepareForTrackSwitch()
            assertFalse(DesktopAudioBackend.isCrossfading)
            assertFalse(DesktopAudioBackend.isExternallyManagedCrossfade)
        } finally {
            DesktopAudioBackend.abortActiveCrossfade()
        }
    }

    @Test
    fun dspPipelineOnTrackChange_skipsFlushingCrossmixDuringActiveCrossfade() {
        DesktopMyPlayerDspPipeline.install()
        val proc = DesktopMyPlayerDspPipeline.crossmixProcessor!!
        try {
            DesktopAudioBackend.isCrossfading = true
            DesktopAudioBackend.isExternallyManagedCrossfade = true
            proc.arm(
                role = MyPlayerCrossmixRole.Incoming,
                style = MyPlayerCrossmixStyle.SilkBlend,
                initialProgress = 0.25f
            )
            assertFalse(proc.idle)

            DesktopMyPlayerDspPipeline.onTrackChange()
            assertFalse("Crossmix processor must stay armed across incoming track open", proc.idle)
        } finally {
            DesktopAudioBackend.abortActiveCrossfade()
            proc.clear()
        }
    }
}

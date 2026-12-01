// StageOutput.kt

package com.example.myplayer.myplayerfx.stage

import android.content.Context
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Line
import javax.sound.sampled.SourceDataLine

enum class OutputKind { PHONE, WIRED, BLUETOOTH, USB_DAC, HDMI }

/** where the music is playing, and whether that's a speaker (3d sound made for two ears doesn't work there) */
data class StageOutput(
    /** stays the same for one device across connections, so a choice made by hand sticks to it */
    val key: String,
    val name: String,
    val kind: OutputKind,
    val guessedSpeaker: Boolean,
) {
    fun isSpeaker(settings: StageSettings): Boolean = settings.outputKinds[key] ?: guessedSpeaker

    companion object {
        val DesktopDefault = StageOutput("desktop_headphones", "Desktop Audio Output", OutputKind.WIRED, guessedSpeaker = false)

        fun detect(@Suppress("UNUSED_PARAMETER") context: Context): StageOutput {
            val mixerName = runCatching {
                val sourceLineInfo = Line.Info(SourceDataLine::class.java)
                val infos = AudioSystem.getMixerInfo()
                infos.firstOrNull { info ->
                    val name = info.name?.trim().orEmpty()
                    name.isNotEmpty() &&
                        !name.equals("Primary Sound Driver", ignoreCase = true) &&
                        !name.equals("Java Sound Audio Engine", ignoreCase = true) &&
                        !name.startsWith("Port ", ignoreCase = true) &&
                        runCatching { AudioSystem.getMixer(info).isLineSupported(sourceLineInfo) }.getOrDefault(false)
                }?.name?.trim()
            }.getOrNull()

            if (mixerName.isNullOrEmpty()) return DesktopDefault

            val lower = mixerName.lowercase()
            val kind = when {
                "bluetooth" in lower || "bt " in lower -> OutputKind.BLUETOOTH
                "usb" in lower || "dac" in lower -> OutputKind.USB_DAC
                "hdmi" in lower || "display" in lower -> OutputKind.HDMI
                else -> OutputKind.WIRED
            }
            val guessedSpeaker = "speaker" in lower
            return StageOutput(
                key = "desktop:${kind.name}:$mixerName",
                name = mixerName,
                kind = kind,
                guessedSpeaker = guessedSpeaker,
            )
        }
    }
}

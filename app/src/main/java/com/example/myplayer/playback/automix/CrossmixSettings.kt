package com.example.myplayer.playback.automix

enum class CrossmixLength(val scale: Float, val label: String) {
    SHORT(0.6f, "Short"),
    MEDIUM(1f, "Medium"),
    LONG(1.5f, "Long"),
}

enum class CrossmixTempoMatch(val maxSpeedUp: Float, val label: String) {
    OFF(0.006f, "Off"),
    GENTLE(0.04f, "Gentle"),
    FULL(0.10f, "Full Match"),
}

data class CrossmixSettings(
    val length: CrossmixLength = CrossmixLength.MEDIUM,
    val tempoMatch: CrossmixTempoMatch = CrossmixTempoMatch.FULL,
    val style: CrossmixStyle? = null,
    val stunts: Boolean = true,
    val alwaysMix: Boolean = true,
    val stretches: Boolean = true,
) {
    companion object {
        val Default = CrossmixSettings()
    }
}

enum class TransportEffect {
    OFF,
    ECHO,
    REWIND,
    TAPE_STOP,
    FAR_AWAY,
    REVERB,
    FILTER,
}

package com.example.myplayer.playback.automix

import kotlin.math.abs

enum class HarmonicCompatibilityTier {
    PERFECT_LOCK,
    ENERGY_OR_MODAL,
    DISSONANT,
}

@JvmInline
value class CamelotKey(val code: String) {
    val isValid: Boolean
        get() = code.length in 2..3 &&
            (code.last() == 'A' || code.last() == 'B') &&
            code.dropLast(1).toIntOrNull() in 1..12

    val number: Int
        get() = if (isValid) code.dropLast(1).toInt() else -1

    val letter: Char
        get() = if (isValid) code.last() else ' '

    override fun toString(): String = if (isValid) code else "UNKNOWN"

    companion object {
        val UNKNOWN = CamelotKey("")
    }
}

data class HarmonicMatchEvaluation(
    val tier: HarmonicCompatibilityTier,
    val score: Float,
    val keyPairLabel: String,
    val suggestedPitchShiftSemitones: Int = 0,
    val allowedDurationMultiplier: Float = 1.0f,
)

object AutoMixCamelotClassifier {
    const val UNKNOWN_HARMONIC_DISTANCE_FACTOR = 0.65f

    private val PITCH_CLASS_TO_CAMELOT_MAJOR = mapOf(
        11 to "1B", 6 to "2B", 1 to "3B", 8 to "4B", 3 to "5B", 10 to "6B",
        5 to "7B", 0 to "8B", 7 to "9B", 2 to "10B", 9 to "11B", 4 to "12B",
    )

    private val PITCH_CLASS_TO_CAMELOT_MINOR = mapOf(
        8 to "1A", 3 to "2A", 10 to "3A", 5 to "4A", 0 to "5A", 7 to "6A",
        2 to "7A", 9 to "8A", 4 to "9A", 11 to "10A", 6 to "11A", 1 to "12A",
    )

    fun parseToCamelotKey(rawKey: String?): CamelotKey {
        if (rawKey.isNullOrBlank()) return CamelotKey.UNKNOWN
        val clean = rawKey.trim()

        val camelotRegex = Regex("""^([1-9]|1[0-2])[a-bA-B]$""")
        if (camelotRegex.matches(clean)) {
            val num = clean.filter { it.isDigit() }
            val letter = clean.last().uppercaseChar()
            return CamelotKey("$num$letter")
        }

        val compact = clean.lowercase()
            .replace("sharp", "#")
            .replace("flat", "b")
            .replace("♯", "#")
            .replace("♭", "b")
            .filterNot(Char::isWhitespace)
        val match = Regex("""^([a-g])([#b]?)(major|maj|minor|min|m)?$""").matchEntire(compact)
            ?: return CamelotKey.UNKNOWN
        val (letter, accidental, mode) = match.destructured
        val natural = mapOf('c' to 0, 'd' to 2, 'e' to 4, 'f' to 5, 'g' to 7, 'a' to 9, 'b' to 11).getValue(letter[0])
        val pitchClass = (natural + when (accidental) {
            "#" -> 1
            "b" -> -1
            else -> 0
        }).mod(12)
        val isMinor = mode.startsWith("m") && !mode.startsWith("maj")
        return camelotFor(pitchClass, isMinor)?.let(::CamelotKey) ?: CamelotKey.UNKNOWN
    }

    fun evaluateCompatibility(
        keyOut: CamelotKey,
        keyIn: CamelotKey,
        tempoDeltaPercent: Float = 0.0f,
    ): HarmonicMatchEvaluation {
        if (!keyOut.isValid || !keyIn.isValid) {
            val label = "${if (keyOut.isValid) keyOut.toString() else "?"} → ${if (keyIn.isValid) keyIn.toString() else "?"}"
            return HarmonicMatchEvaluation(
                tier = HarmonicCompatibilityTier.DISSONANT,
                score = UNKNOWN_HARMONIC_DISTANCE_FACTOR,
                keyPairLabel = label,
                suggestedPitchShiftSemitones = 0,
                allowedDurationMultiplier = 0.75f,
            )
        }

        val pairLabel = "$keyOut → $keyIn"
        if (keyOut == keyIn) {
            return HarmonicMatchEvaluation(
                tier = HarmonicCompatibilityTier.PERFECT_LOCK,
                score = 1.0f,
                keyPairLabel = pairLabel,
                suggestedPitchShiftSemitones = 0,
                allowedDurationMultiplier = 1.25f,
            )
        }
        if (keyOut.number == keyIn.number && keyOut.letter != keyIn.letter) {
            return HarmonicMatchEvaluation(
                tier = HarmonicCompatibilityTier.PERFECT_LOCK,
                score = 0.95f,
                keyPairLabel = pairLabel,
                suggestedPitchShiftSemitones = 0,
                allowedDurationMultiplier = 1.15f,
            )
        }
        val numDiff = abs(keyOut.number - keyIn.number)
        val circularDist = minOf(numDiff, 12 - numDiff)
        if (circularDist == 1 && keyOut.letter == keyIn.letter) {
            return HarmonicMatchEvaluation(
                tier = HarmonicCompatibilityTier.PERFECT_LOCK,
                score = 0.90f,
                keyPairLabel = pairLabel,
                suggestedPitchShiftSemitones = 0,
                allowedDurationMultiplier = 1.0f,
            )
        }
        if (circularDist == 2 && keyOut.letter == keyIn.letter) {
            val shift = if (abs(tempoDeltaPercent) <= 4.0f) 1 else 0
            return HarmonicMatchEvaluation(
                tier = HarmonicCompatibilityTier.ENERGY_OR_MODAL,
                score = 0.80f,
                keyPairLabel = pairLabel,
                suggestedPitchShiftSemitones = shift,
                allowedDurationMultiplier = 0.90f,
            )
        }
        if (keyOut.letter != keyIn.letter && circularDist == 3) {
            return HarmonicMatchEvaluation(
                tier = HarmonicCompatibilityTier.ENERGY_OR_MODAL,
                score = 0.75f,
                keyPairLabel = pairLabel,
                suggestedPitchShiftSemitones = 0,
                allowedDurationMultiplier = 0.85f,
            )
        }
        return HarmonicMatchEvaluation(
            tier = HarmonicCompatibilityTier.DISSONANT,
            score = 0.40f,
            keyPairLabel = pairLabel,
            suggestedPitchShiftSemitones = 0,
            allowedDurationMultiplier = 0.60f,
        )
    }

    fun camelotFor(pitchClass: Int, minor: Boolean): String? =
        (if (minor) PITCH_CLASS_TO_CAMELOT_MINOR else PITCH_CLASS_TO_CAMELOT_MAJOR)[pitchClass]
}

package com.example.myplayer.data.lyrics

import java.text.Normalizer
import java.util.Locale
import java.util.zip.Inflater
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin helpers for track/artist cleaning, version-tag preservation, candidate matching,
 * placeholder rejection, entity decoding, and KRC/YRC/SimpMusic karaoke decoding.
 */
internal object LyricsMatching {

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val FEAT_TAIL_REGEX = Regex("""(?i)\s*(?:\(|\[)?\b(?:feat\.?|ft\.?|featuring)\s+.*$""")
    private val FEAT_BRACKET_REGEX = Regex("""(?i)[\(\[]\s*(?:feat\.?|ft\.?|featuring|with)\b[^\)\]]*[\)\]]""")
    private val PACKAGING_BRACKET_REGEX = Regex(
        """(?i)[\(\[\【]\s*(?:official\b[^\)\]\】]*|lyrics?\b[^\)\]\】]*|lyric\s+video[^\)\]\】]*|audio\b[^\)\]\】]*|music\s+video[^\)\]\】]*|visualizer[^\)\]\】]*|hd|4k|hq|mv|m/v|full\s+song|video\s+song|explicit|clean|live\s+at\b[^\)\]\】]*|live\s+from\b[^\)\]\】]*|remastered(?:\s+\d{4})?[^\)\]\】]*)[\)\]\】]"""
    )
    private val GENERIC_BRACKET_REGEX = Regex("""[\(\[].*?[\)\]]""")
    private val PIPE_SPLIT_REGEX = Regex("""\s*[|•]\s*""")
    private val TOPIC_SUFFIX_REGEX = Regex("""(?i)\s*-\s*Topic\b""")
    private val VEVO_SUFFIX_REGEX = Regex("""(?i)\s*VEVO\b""")
    private val TRAILING_OFFICIAL_REGEX = Regex("""(?i)\s+\bOfficial\b$""")
    private val LABEL_ARTIST_REGEX = Regex(
        """(?i)^(t-series|sony music.*|zee music.*|yrf|saregama.*|tips official.*|tips music.*|speed records.*|desi melodies.*|universal music.*|warner music.*|various artists|unknown artist|external|youtube music)$"""
    )
    private val NOT_AN_ARTIST = setOf("song", "video", "single", "ep", "album", "track")
    private val ARTIST_SEPARATORS = Regex(
        """\s*(?:,|&|;|/|、|\s+and\s+|\s+x\s+|\s+with\s+|\s+feat\.?\s+|\s+ft\.?\s+)\s*""",
        RegexOption.IGNORE_CASE
    )
    private val VERSION_WORDS = setOf(
        "live", "remix", "remixed", "mix", "acoustic", "unplugged", "instrumental",
        "karaoke", "acapella", "demo", "cover", "sped", "slowed", "reverb",
        "nightcore", "lofi", "orchestral", "extended", "reprise", "version"
    )
    private val PLACEHOLDER_LYRICS_REGEX = Regex(
        """(?i)^(?:null|none|n/a|instrumental|pure\s+music|no\s+lyrics(?:\s+available)?|lyrics\s+not\s+available|纯音乐[\s\S]{0,20}|此歌曲为没有填词的纯音乐[\s\S]*)$"""
    )
    private val CREDIT_LINE_REGEX = Regex(
        """^(?:作词|作曲|编曲|制作人|混音|母带|Lyricist|Composer|Arranger)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )
    private val KUGOU_KRC_KEY = byteArrayOf(
        0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2d, 0xce.toByte(), 0xd2.toByte(), 0x6e, 0x69
    )
    private val KRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)\](.*)$""")
    private val KRC_WORD_REGEX = Regex("""<(\d+),(\d+),\d+>([^<]*)""")
    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)\](.*)$""")
    private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+),\d+\)([^\(]*)""")
    private val SYNTHETIC_ALBUMS = setOf(
        "online", "youtube music", "recommended", "downloads", "unknown album",
        "music", "myplayer (mp3)", "myplayer (m4a)", "external"
    )

    fun sanitizeAlbumName(album: String?): String? {
        val trimmed = album?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return if (trimmed.lowercase() in SYNTHETIC_ALBUMS) null else trimmed
    }

    fun cleanArtistName(raw: String): String {
        if (raw.isBlank()) return ""
        var cleaned = raw
            .replace(TOPIC_SUFFIX_REGEX, "")
            .replace(VEVO_SUFFIX_REGEX, "")
            .replace(FEAT_TAIL_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        cleaned = cleaned.replace(TRAILING_OFFICIAL_REGEX, "").trim()
        if (cleaned.isBlank() || cleaned.lowercase() in NOT_AN_ARTIST) return ""
        return if (LABEL_ARTIST_REGEX.matches(cleaned)) "" else cleaned
    }

    fun primaryArtist(cleanArtist: String): String {
        if (cleanArtist.isBlank()) return ""
        val parts = artistsOf(cleanArtist)
        return parts.firstOrNull().orEmpty().ifBlank { cleanArtist }
    }

    fun artistsOf(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(ARTIST_SEPARATORS)
            .map { normalizeText(it) }
            .filter { it.isNotBlank() && it !in NOT_AN_ARTIST }
    }

    fun cleanTrackTitle(raw: String, cleanArtist: String): String {
        if (raw.isBlank()) return ""
        var title = raw
            .replace(PACKAGING_BRACKET_REGEX, " ")
            .replace(FEAT_BRACKET_REGEX, " ")
            .replace(FEAT_TAIL_REGEX, " ")

        // Strip trailing pipe/bullet noise ("Song Title | Remastered 2011")
        if (title.contains('|') || title.contains('•')) {
            val head = title.split(PIPE_SPLIT_REGEX).firstOrNull().orEmpty().trim()
            if (head.isNotBlank()) title = head
        }

        // Remove known Artist - Title prefix when left side matches artist
        for (sep in listOf(" - ", " – ", " — ")) {
            if (title.contains(sep)) {
                val parts = title.split(sep, limit = 2)
                val prefixNorm = normalizeText(parts[0])
                val artistNorm = normalizeText(cleanArtist)
                val right = parts[1].trim()
                if (right.isNotBlank() && artistNorm.isNotBlank() &&
                    (prefixNorm == artistNorm || artistNorm.contains(prefixNorm) || prefixNorm.contains(artistNorm))
                ) {
                    title = right
                    break
                }
            }
        }

        // Fallback if parentheticals remained inside title like "(Acoustic)" — strip only when non-empty remainder exists
        val unbracketed = title.replace(GENERIC_BRACKET_REGEX, " ").replace(WHITESPACE_REGEX, " ").trim()
        val finalTitle = if (unbracketed.isNotBlank()) unbracketed else {
            title.replace("(", " ").replace(")", " ").replace("[", " ").replace("]", " ")
                .replace(WHITESPACE_REGEX, " ").trim()
        }
        return finalTitle.ifBlank { raw.trim() }
    }

    /**
     * When raw artist is empty or stripped as a record label ("T-Series"), tries extracting "Artist - Title"
     * from [rawTitle]. Returns pair `(effectiveTitle, effectiveArtist)`.
     */
    fun extractUploadTitleAndArtist(rawTitle: String, rawArtist: String): Pair<String, String> {
        val cleanedArtist = cleanArtistName(rawArtist)
        if (cleanedArtist.isNotBlank()) {
            return cleanTrackTitle(rawTitle, cleanedArtist) to cleanedArtist
        }
        for (sep in listOf(" - ", " – ", " — ")) {
            if (rawTitle.contains(sep)) {
                val parts = rawTitle.split(sep, limit = 2)
                val left = cleanArtistName(parts[0])
                val right = parts[1].trim()
                if (left.isNotBlank() && right.isNotBlank()) {
                    return cleanTrackTitle(right, left) to left
                }
            }
        }
        return cleanTrackTitle(rawTitle, "") to ""
    }

    fun versionTags(rawTitle: String): Set<String> {
        if (rawTitle.isBlank()) return emptySet()
        return normalizeText(rawTitle)
            .split(' ')
            .filter { it in VERSION_WORDS }
            .toSet()
    }

    fun normalizeText(value: String): String {
        if (value.isBlank()) return ""
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]"), " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    fun coreOfTitle(title: String): String {
        val stripped = title.replace(GENERIC_BRACKET_REGEX, " ").substringBefore(" - ")
        return normalizeText(stripped).ifBlank { normalizeText(title) }
    }

    fun matchesCandidate(
        wantedTitle: String,
        wantedArtist: String,
        wantedDurationMs: Long,
        candTitle: String?,
        candArtist: String?,
        candDurationMs: Long?,
        toleranceMs: Long = 10_000L
    ): Boolean {
        val cTitle = candTitle?.trim().orEmpty()
        if (cTitle.isBlank()) return false

        // 1. Duration check when both sides report positive duration
        if (wantedDurationMs > 0L && candDurationMs != null && candDurationMs > 0L) {
            if (abs(wantedDurationMs - candDurationMs) > toleranceMs) return false
        }

        // 2. Version parity check so Remix/Live/Acoustic/Sped doesn't match Studio cut
        if (versionTags(wantedTitle) != versionTags(cTitle)) {
            return false
        }

        // 3. Title identity (allows cross-script Latin vs CJK fallback)
        if (!titlesMatch(wantedTitle, cTitle)) return false

        // 4. Artist intersection when wantedArtist is known
        val wArtists = artistsOf(wantedArtist)
        val cArtists = artistsOf(candArtist.orEmpty())
        if (wArtists.isNotEmpty() && cArtists.isNotEmpty()) {
            val sharesLatin = hasLatinLetters(wantedArtist) && hasLatinLetters(candArtist.orEmpty())
            val artistOverlap = wArtists.any { wa ->
                cArtists.any { ca ->
                    ca == wa ||
                        (wa.length >= 3 && ca.contains(wa)) ||
                        (ca.length >= 3 && wa.contains(ca))
                }
            }
            if (!artistOverlap && sharesLatin) return false
        }

        return true
    }

    private fun titlesMatch(wanted: String, candidate: String): Boolean {
        val a = coreOfTitle(wanted)
        val b = coreOfTitle(candidate)
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        if (hasLatinLetters(a) != hasLatinLetters(b)) return true
        val shorter = minOf(a.length, b.length)
        val longer = maxOf(a.length, b.length)
        if (shorter >= 4 && (a.contains(b) || b.contains(a)) && shorter.toDouble() / longer >= 0.65) {
            return true
        }
        return normalizedSimilarity(a, b) >= 0.72
    }

    private fun hasLatinLetters(s: String): Boolean = s.any { it in 'a'..'z' || it in 'A'..'Z' }

    fun normalizedSimilarity(s1: String, s2: String): Double {
        val a = s1.lowercase().trim()
        val b = s2.lowercase().trim()
        if (a == b) return 1.0
        val maxLength = maxOf(a.length, b.length)
        if (maxLength == 0) return 1.0
        return 1.0 - (levenshteinDistance(a, b).toDouble() / maxLength)
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        var dp = IntArray(s2.length + 1) { it }
        var nextDp = IntArray(s2.length + 1)
        for (i in 1..s1.length) {
            nextDp[0] = i
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                nextDp[j] = minOf(dp[j] + 1, nextDp[j - 1] + 1, dp[j - 1] + cost)
            }
            val tmp = dp
            dp = nextDp
            nextDp = tmp
        }
        return dp[s2.length]
    }

    fun JSONObject.optNonBlankString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        if (value.isBlank() || value.equals("null", ignoreCase = true)) return null
        return value
    }

    fun unescapeEntities(raw: String): String {
        if (!raw.contains('&')) return raw
        return raw
            .replace("&amp;", "&")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    fun isPlaceholderLyrics(text: String?): Boolean {
        val clean = text?.trim().orEmpty()
        if (clean.isBlank()) return true
        if (PLACEHOLDER_LYRICS_REGEX.matches(clean)) return true
        val meaningfulLines = clean.lines()
            .map { it.replace(Regex("""^\[\d{1,2}:\d{2}(?:\.\d{1,3})?\]\s*"""), "").trim() }
            .filter { it.isNotBlank() && !CREDIT_LINE_REGEX.containsMatchIn(it) }
        return meaningfulLines.isEmpty()
    }

    fun stripLeadingCreditLines(rawLrcOrPlain: String): String {
        return rawLrcOrPlain.lines()
            .filterNot { line ->
                val stripped = line.replace(Regex("""^\[\d{1,2}:\d{2}(?:\.\d{1,3})?\]\s*"""), "").trim()
                stripped.isNotBlank() && CREDIT_LINE_REGEX.containsMatchIn(stripped)
            }
            .joinToString("\n")
            .trim()
    }

    /**
     * Checks that parsed synced lines are not untimed `[00:00.00]` duplicates or wildly longer than the song.
     */
    fun isTimelinePlausible(lines: List<RichLyricLine>, durationMs: Long): Boolean {
        if (lines.isEmpty()) return false
        // Fake-timed check: 4+ lines stuck in the same 100ms bucket (usually all at 00:00)
        if (lines.size >= 4) {
            val sameBucketMax = lines.groupingBy { it.timeMs / 100L }.eachCount().values.maxOrNull() ?: 0
            if (sameBucketMax >= minOf(4, lines.size) && sameBucketMax > lines.size / 2) {
                return false
            }
        }
        if (durationMs > 0L && lines.last().timeMs > durationMs + 45_000L) {
            return false
        }
        return true
    }

    fun decryptKugouKrc(bytes: ByteArray): String? {
        if (bytes.size <= 4) return null
        if (bytes[0] != 'k'.code.toByte() || bytes[1] != 'r'.code.toByte() ||
            bytes[2] != 'c'.code.toByte() || bytes[3] != '1'.code.toByte()
        ) {
            return null
        }
        return runCatching {
            val xored = ByteArray(bytes.size - 4) { idx ->
                (bytes[idx + 4].toInt() xor KUGOU_KRC_KEY[idx % KUGOU_KRC_KEY.size].toInt()).toByte()
            }
            val inflater = Inflater()
            val out = java.io.ByteArrayOutputStream()
            try {
                inflater.setInput(xored)
                val buf = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                    }
                }
            } finally {
                inflater.end()
            }
            convertKrcTextToEnhancedLrc(out.toString(Charsets.UTF_8.name()))
        }.getOrNull()
    }

    internal fun convertKrcTextToEnhancedLrc(krc: String): String? {
        val out = mutableListOf<String>()
        for (rawLine in krc.lines()) {
            val match = KRC_LINE_REGEX.matchEntire(rawLine.trim()) ?: continue
            val lineStart = match.groupValues[1].toLongOrNull() ?: continue
            val body = match.groupValues[3]
            val words = KRC_WORD_REGEX.findAll(body).toList()
            if (words.isNotEmpty()) {
                val sb = StringBuilder(formatLrcTs(lineStart)).append(" ")
                for (w in words) {
                    val offset = w.groupValues[1].toLongOrNull() ?: 0L
                    val text = unescapeEntities(w.groupValues[3]).trim()
                    if (text.isNotEmpty()) {
                        sb.append(formatWordTs(lineStart + offset)).append(text).append(" ")
                    }
                }
                val formatted = sb.toString().trim()
                if (formatted.length > 12) out.add(formatted)
            } else {
                val clean = unescapeEntities(body.replace(Regex("<[^>]+>"), "")).trim()
                if (clean.isNotEmpty() && !CREDIT_LINE_REGEX.containsMatchIn(clean)) {
                    out.add("${formatLrcTs(lineStart)} $clean")
                }
            }
        }
        return out.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    fun convertNetEaseYrcToEnhancedLrc(yrc: String): String? {
        val out = mutableListOf<String>()
        for (rawLine in yrc.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isBlank() || trimmed.startsWith("{")) continue
            val match = YRC_LINE_REGEX.matchEntire(trimmed) ?: continue
            val lineStart = match.groupValues[1].toLongOrNull() ?: continue
            val words = YRC_WORD_REGEX.findAll(match.groupValues[3]).toList()
            if (words.isEmpty()) continue
            val sb = StringBuilder(formatLrcTs(lineStart)).append(" ")
            for (w in words) {
                val wStart = w.groupValues[1].toLongOrNull() ?: lineStart
                val text = unescapeEntities(w.groupValues[3]).trim()
                if (text.isNotEmpty()) {
                    sb.append(formatWordTs(wStart)).append(text).append(" ")
                }
            }
            val formatted = sb.toString().trim()
            if (formatted.length > 12) out.add(formatted)
        }
        return out.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    fun convertSimpRichJsonToEnhancedLrc(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("[")) return null
        return runCatching {
            val arr = JSONArray(trimmed)
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val startSec = obj.optDouble("ts", -1.0)
                if (startSec < 0.0) continue
                val lineStartMs = (startSec * 1000.0).toLong()
                val letters = obj.optJSONArray("l")
                if (letters != null && letters.length() > 0) {
                    val sb = StringBuilder(formatLrcTs(lineStartMs)).append(" ")
                    for (j in 0 until letters.length()) {
                        val tok = letters.optJSONObject(j) ?: continue
                        val c = unescapeEntities(tok.optString("c", ""))
                        val oSec = tok.optDouble("o", 0.0)
                        if (c.isNotBlank()) {
                            sb.append(formatWordTs(lineStartMs + (oSec * 1000.0).toLong())).append(c.trim()).append(" ")
                        }
                    }
                    val line = sb.toString().trim()
                    if (line.length > 12) out.add(line)
                } else {
                    val text = unescapeEntities(obj.optString("x", "")).trim()
                    if (text.isNotEmpty()) {
                        out.add("${formatLrcTs(lineStartMs)} $text")
                    }
                }
            }
            out.takeIf { it.isNotEmpty() }?.joinToString("\n")
        }.getOrNull()
    }

    private fun formatLrcTs(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return String.format(Locale.US, "[%02d:%02d.%02d]", safe / 60000, (safe / 1000) % 60, (safe % 1000) / 10)
    }

    private fun formatWordTs(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return String.format(Locale.US, "<%02d:%02d.%02d>", safe / 60000, (safe / 1000) % 60, (safe % 1000) / 10)
    }
}

package com.example.myplayer.playback

import android.content.Context
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.SequenceInputStream
import kotlin.math.pow
import kotlin.math.roundToInt

data class LocalAudioInspection(
    val mimeType: String,
    val badge: String,
    val isLossless: Boolean,
    val bitDepth: Int? = null,
    val samplingRateKHz: Double? = null,
    val bitrateKbps: Int? = null,
    val durationMs: Long? = null,
)

/**
 * Container-level audio stream properties parsed straight from file headers (pure-JVM).
 */
data class AudioHeaderInfo(
    val containerLabel: String,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val bitrateKbps: Int? = null,
    val durationMs: Long? = null,
    val isLossless: Boolean = false,
    val isDsd: Boolean = false,
    val dsdBadge: String? = null,
    val dsdOutputRateHz: Int? = null,
)

/**
 * Pure-JVM header parser covering FLAC, WAV/RF64, AIFF/AIFC, DSF, DFF (DSDIFF),
 * and MP4/M4A/ALAC atoms. All reads are bounded to small header prefixes.
 */
object AudioHeaderInspector {

    private data class FlacStreamInfo(
        val bitDepth: Int?,
        val sampleRateHz: Int?,
        val channels: Int? = null,
        val totalSamples: Long? = null,
    )

    private val MIME_BY_EXTENSION = mapOf(
        "mp3" to "audio/mpeg",
        "mp2" to "audio/mpeg",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "wave" to "audio/wav",
        "aif" to "audio/aiff",
        "aiff" to "audio/aiff",
        "aifc" to "audio/aiff",
        "dsf" to "audio/x-dsf",
        "dff" to "audio/x-dff",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/ogg",
        "m4a" to "audio/mp4",
        "m4b" to "audio/mp4",
        "mp4" to "audio/mp4",
        "alac" to "audio/mp4",
        "aac" to "audio/aac",
        "mka" to "audio/x-matroska",
        "webm" to "audio/webm",
        "amr" to "audio/amr",
        "ac3" to "audio/ac3",
        "ec3" to "audio/eac3",
        "eac3" to "audio/eac3",
        "ac4" to "audio/ac4",
    )

    fun chooseDecimationFactor(dsdRateHz: Int): Int = when {
        dsdRateHz <= 0 -> 16
        dsdRateHz <= 1_800_000 -> 8
        dsdRateHz <= 4_000_000 -> 16   // DSD64 -> 176.4k / 192k
        dsdRateHz <= 8_000_000 -> 32   // DSD128 -> 176.4k / 192k
        dsdRateHz <= 16_000_000 -> 64  // DSD256 -> 176.4k / 192k
        else -> 128                    // DSD512 -> 176.4k / 192k
    }

    fun dsdBadgeForRate(dsdRateHz: Int): String = when {
        dsdRateHz >= 20_000_000 -> "DSD512"
        dsdRateHz >= 10_000_000 -> "DSD256"
        dsdRateHz >= 5_000_000 -> "DSD128"
        else -> "DSD64"
    }

    private fun mimeForPath(name: String): String? {
        val decoded = runCatching { Uri.decode(name) }.getOrNull() ?: name
        val ext = decoded.substringBefore('?').substringBefore('#')
            .replace('\\', '/')
            .substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return MIME_BY_EXTENSION[ext]
    }

    private fun formatSampleRateKHz(kHzOrHz: Double): String {
        val kHz = if (kHzOrHz > 1000.0) kHzOrHz / 1000.0 else kHzOrHz
        val rounded = (kHz * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    }

    fun inspect(
        @Suppress("UNUSED_PARAMETER") context: Context = Context.DEFAULT,
        urlOrUri: String,
        mimeHint: String? = null,
    ): AudioHeaderInfo? {
        return runCatching {
            val file = DesktopAudioBackend.resolveLocalFile(urlOrUri)
                ?: Uri.normalizeToFilePath(urlOrUri)?.let { File(it) }
                    ?.takeIf { it.isFile && it.canRead() }
                ?: return null
            file.inputStream().use { stream ->
                inspectStream(stream, mimeHint ?: urlOrUri.lowercase())
            }
        }.getOrNull()
    }

    fun inspectLocalTrackQuality(
        context: Context = Context.DEFAULT,
        targetUrl: String,
        fallbackMime: String? = null,
        knownBitrate: Int? = null,
        knownDurationMs: Long? = null,
    ): LocalAudioInspection {
        val decodedLower = (runCatching { Uri.decode(targetUrl) }.getOrNull() ?: targetUrl).lowercase()
        val extMime = mimeForPath(targetUrl)
        val effectiveMime = fallbackMime?.takeIf(String::isNotBlank) ?: extMime ?: "audio/flac"

        var bitrateKbps: Int? = knownBitrate?.takeIf { it > 0 }
        var bitDepth: Int? = null
        var samplingRateKHz: Double? = null
        var fileDurationMs: Long? = null

        val header = inspect(context, targetUrl, effectiveMime)
        if (header != null) {
            if (header.isDsd) {
                val outRateKHz = (header.dsdOutputRateHz ?: 176_400) / 1000.0
                return LocalAudioInspection(
                    mimeType = effectiveMime,
                    badge = header.dsdBadge ?: "DSD64",
                    isLossless = true,
                    bitDepth = 1,
                    samplingRateKHz = outRateKHz,
                    bitrateKbps = bitrateKbps ?: header.bitrateKbps,
                    durationMs = header.durationMs ?: knownDurationMs?.takeIf { it > 0L },
                )
            }
            bitDepth = header.bitDepth?.takeIf { it > 0 }
            samplingRateKHz = header.sampleRateHz?.takeIf { it > 0 }?.div(1000.0)
            if (bitrateKbps == null) bitrateKbps = header.bitrateKbps?.takeIf { it > 0 }
            fileDurationMs = header.durationMs?.takeIf { it > 0L }
        }

        val m = effectiveMime.lowercase()
        val isAlac = header?.containerLabel == "ALAC" || decodedLower.endsWith(".alac")
        val isAiff = header?.containerLabel == "AIFF" || m.contains("aiff") ||
            decodedLower.endsWith(".aiff") || decodedLower.endsWith(".aif") || decodedLower.endsWith(".aifc")
        val isWav = header?.containerLabel == "WAV" || m.contains("wav") ||
            decodedLower.endsWith(".wav") || decodedLower.endsWith(".wave")
        val isFlac = header?.containerLabel == "FLAC" || m.contains("flac") || decodedLower.endsWith(".flac")
        val isLossless = (header?.isLossless == true) || isFlac || isWav || isAiff || isAlac

        val containerName = when {
            isAiff -> "AIFF"
            isWav -> "WAV"
            isAlac -> "ALAC"
            else -> "FLAC"
        }
        val resolvedBadge = when {
            m.contains("eac3") || m.contains("ec-3") || m.contains("ac3") || m.contains("ac-3") ||
                decodedLower.endsWith(".ac3") || decodedLower.endsWith(".ec3") || decodedLower.endsWith(".eac3") -> "DOLBY"
            m.contains("ac4") || decodedLower.endsWith(".ac4") -> "DOLBY AC-4"
            isLossless -> {
                val d = bitDepth?.takeIf { it > 0 }
                val r = samplingRateKHz?.takeIf { it > 0.0 }
                when {
                    d != null && r != null -> "$d/${formatSampleRateKHz(r)}kHz"
                    r != null -> "${formatSampleRateKHz(r)}kHz $containerName"
                    (d ?: 0) > 16 -> "HI-RES $containerName"
                    else -> containerName
                }
            }
            m.contains("opus") -> "OPUS"
            m.contains("ogg") || decodedLower.endsWith(".ogg") || decodedLower.endsWith(".oga") -> "OGG"
            m.contains("mp4") || m.contains("m4a") || m.contains("aac") ||
                decodedLower.endsWith(".m4a") || decodedLower.endsWith(".aac") -> "AAC"
            m.contains("mp3") || m.contains("mpeg") || decodedLower.endsWith(".mp3") || decodedLower.endsWith(".mp2") -> "MP3"
            m.contains("matroska") || decodedLower.endsWith(".mka") || decodedLower.endsWith(".webm") -> "MKA"
            else -> "AUDIO"
        }

        return LocalAudioInspection(
            mimeType = effectiveMime,
            badge = resolvedBadge,
            isLossless = isLossless,
            bitDepth = if (isLossless) bitDepth?.takeIf { it > 0 } else null,
            samplingRateKHz = samplingRateKHz?.takeIf { it > 0.0 },
            bitrateKbps = bitrateKbps,
            durationMs = fileDurationMs ?: knownDurationMs?.takeIf { it > 0L },
        )
    }

    fun inspectStream(input: InputStream, hint: String = ""): AudioHeaderInfo? {
        val probe = ByteArray(16 * 1024)
        var filled = 0
        while (filled < probe.size) {
            val n = input.read(probe, filled, probe.size - filled)
            if (n <= 0) break
            filled += n
        }
        if (filled < 12) return null

        val head = probe.copyOf(filled)
        val fourCc = String(head, 0, 4, Charsets.US_ASCII)

        if (fourCc == "DSD " && head.size >= 80) {
            return parseDsfHeader(head)
        }
        if (fourCc == "FRM8" && head.size >= 16 &&
            String(head, 12, 4, Charsets.US_ASCII) == "DSD "
        ) {
            return parseDffHeader(head)
        }
        if (fourCc == "FORM" && head.size >= 16) {
            val sub = String(head, 8, 4, Charsets.US_ASCII)
            if (sub == "AIFF" || sub == "AIFC") {
                return parseAiffHeader(head, isCompressed = sub == "AIFC")
            }
        }
        if ((fourCc == "RIFF" || fourCc == "RF64") && head.size >= 36 &&
            String(head, 8, 4, Charsets.US_ASCII) == "WAVE"
        ) {
            return parseWavHeader(head)
        }
        if (fourCc == "fLaC" || (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() && hint.contains("flac"))) {
            val combined = SequenceInputStream(ByteArrayInputStream(head), input)
            val info = readFlacStreamInfo(combined)
            if (info != null) {
                val sr = info.sampleRateHz ?: 0
                val ts = info.totalSamples ?: 0L
                val durMs = if (sr > 0 && ts > 0L) (ts * 1000L) / sr else null
                return AudioHeaderInfo(
                    containerLabel = "FLAC",
                    sampleRateHz = info.sampleRateHz,
                    bitDepth = info.bitDepth,
                    channels = info.channels,
                    durationMs = durMs,
                    isLossless = true,
                )
            }
        }
        if (head.size >= 24 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp") {
            return parseMp4AlacHeader(head)
        }
        return null
    }

    internal fun parseDsfHeader(buf: ByteArray): AudioHeaderInfo? {
        if (buf.size < 80) return null
        if (String(buf, 0, 4, Charsets.US_ASCII) != "DSD ") return null
        val fmtOffset = leU64(buf, 4).toInt().coerceIn(28, 256)
        if (buf.size < fmtOffset + 52) return null
        if (String(buf, fmtOffset, 4, Charsets.US_ASCII) != "fmt ") return null
        val formatId = leU32(buf, fmtOffset + 16).toInt()
        if (formatId != 0) return null
        val channels = leU32(buf, fmtOffset + 24).toInt().coerceIn(1, 8)
        val dsdRateHz = leU32(buf, fmtOffset + 28).toInt().takeIf { it > 0 } ?: return null
        val sampleCount = leU64(buf, fmtOffset + 36)
        val durationMs = if (sampleCount > 0L) (sampleCount * 1000L) / dsdRateHz else null
        val badge = dsdBadgeForRate(dsdRateHz)
        val factor = chooseDecimationFactor(dsdRateHz)
        val kbps = ((dsdRateHz.toLong() * channels) / 1000L).toInt().takeIf { it > 0 }
        return AudioHeaderInfo(
            containerLabel = badge,
            sampleRateHz = dsdRateHz,
            bitDepth = 1,
            channels = channels,
            bitrateKbps = kbps,
            durationMs = durationMs,
            isLossless = true,
            isDsd = true,
            dsdBadge = badge,
            dsdOutputRateHz = (dsdRateHz / factor).coerceAtLeast(44_100),
        )
    }

    internal fun parseDffHeader(buf: ByteArray): AudioHeaderInfo? {
        if (buf.size < 16 || String(buf, 0, 4, Charsets.US_ASCII) != "FRM8") return null
        if (String(buf, 12, 4, Charsets.US_ASCII) != "DSD ") return null
        var pos = 16
        var dsdRateHz: Int? = null
        var channels: Int? = null
        var isUncompressed = true
        var dsdDataBytes: Long? = null

        while (pos + 12 <= buf.size) {
            val id = String(buf, pos, 4, Charsets.US_ASCII)
            val size = beU64(buf, pos + 4)
            val bodyStart = pos + 12
            if (size < 0L) break
            if (id == "PROP" && bodyStart + 4 <= buf.size) {
                if (String(buf, bodyStart, 4, Charsets.US_ASCII) == "SND ") {
                    var sub = bodyStart + 4
                    val propEnd = minOf(buf.size.toLong(), bodyStart.toLong() + size).toInt()
                    while (sub + 12 <= propEnd) {
                        val subId = String(buf, sub, 4, Charsets.US_ASCII)
                        val subSize = beU64(buf, sub + 4)
                        val subBody = sub + 12
                        when {
                            subId == "FS  " && subBody + 4 <= buf.size ->
                                dsdRateHz = beU32(buf, subBody).toInt()
                            subId == "CHNL" && subBody + 2 <= buf.size ->
                                channels = beU16(buf, subBody)
                            subId == "CMPR" && subBody + 4 <= buf.size -> {
                                val cmpr = String(buf, subBody, 4, Charsets.US_ASCII)
                                isUncompressed = (cmpr == "DSD ")
                            }
                        }
                        if (subSize <= 0L) break
                        val step = subBody + subSize + (subSize and 1L)
                        if (step > buf.size) break
                        sub = step.toInt()
                    }
                }
            } else if (id == "DSD ") {
                dsdDataBytes = size
                break
            }
            val next = bodyStart.toLong() + size + (size and 1L)
            if (next <= pos || next > Int.MAX_VALUE || next >= buf.size) break
            pos = next.toInt()
        }

        if (!isUncompressed || dsdRateHz == null || dsdRateHz <= 0) return null
        val ch = (channels ?: 2).coerceIn(1, 8)
        val badge = dsdBadgeForRate(dsdRateHz)
        val factor = chooseDecimationFactor(dsdRateHz)
        val durationMs = dsdDataBytes?.let { bytes -> ((bytes / ch) * 8L * 1000L) / dsdRateHz }
        val kbps = ((dsdRateHz.toLong() * ch) / 1000L).toInt().takeIf { it > 0 }
        return AudioHeaderInfo(
            containerLabel = badge,
            sampleRateHz = dsdRateHz,
            bitDepth = 1,
            channels = ch,
            bitrateKbps = kbps,
            durationMs = durationMs,
            isLossless = true,
            isDsd = true,
            dsdBadge = badge,
            dsdOutputRateHz = (dsdRateHz / factor).coerceAtLeast(44_100),
        )
    }

    internal fun parseAiffHeader(buf: ByteArray, isCompressed: Boolean): AudioHeaderInfo? {
        if (buf.size < 16) return null
        var pos = 12
        while (pos + 8 <= buf.size) {
            val id = String(buf, pos, 4, Charsets.US_ASCII)
            val size = beU32(buf, pos + 4)
            val body = pos + 8
            if (id == "COMM" && body + 18 <= buf.size) {
                val channels = beU16(buf, body).coerceIn(1, 16)
                val frames = beU32(buf, body + 2)
                val bitsPerSample = beU16(buf, body + 6)
                val sampleRateHz = decodeIeeeExtended80(buf, body + 8).toInt().takeIf { it > 0 } ?: return null
                if (isCompressed && body + 22 <= buf.size) {
                    val comp = String(buf, body + 18, 4, Charsets.US_ASCII)
                    val ok = comp == "NONE" || comp == "sowt" || comp == "twos" ||
                        comp.equals("fl32", ignoreCase = true) || comp.equals("fl64", ignoreCase = true)
                    if (!ok) return null
                }
                val durMs = if (frames > 0L) (frames * 1000L) / sampleRateHz else null
                val kbps = ((sampleRateHz.toLong() * channels * bitsPerSample) / 1000L).toInt().takeIf { it > 0 }
                return AudioHeaderInfo(
                    containerLabel = "AIFF",
                    sampleRateHz = sampleRateHz,
                    bitDepth = bitsPerSample.takeIf { it > 0 },
                    channels = channels,
                    bitrateKbps = kbps,
                    durationMs = durMs,
                    isLossless = true,
                )
            }
            if (size < 0L) break
            val next = body.toLong() + size + (size and 1L)
            if (next <= pos || next > buf.size) break
            pos = next.toInt()
        }
        return null
    }

    internal fun parseWavHeader(buf: ByteArray): AudioHeaderInfo? {
        if (buf.size < 36) return null
        var pos = 12
        var channels: Int? = null
        var sampleRateHz: Int? = null
        var bitDepth: Int? = null
        var audioFormat: Int? = null
        var dataBytes: Long? = null
        var byteRate: Long? = null

        while (pos + 8 <= buf.size) {
            val id = String(buf, pos, 4, Charsets.US_ASCII)
            val size = leU32(buf, pos + 4)
            val body = pos + 8
            if (id == "fmt " && body + 16 <= buf.size) {
                audioFormat = leU16(buf, body)
                channels = leU16(buf, body + 2)
                sampleRateHz = leU32(buf, body + 4).toInt()
                byteRate = leU32(buf, body + 8)
                bitDepth = leU16(buf, body + 14)
                if (audioFormat == 0xFFFE && size >= 40 && body + 26 <= buf.size) {
                    val validBits = leU16(buf, body + 18)
                    if (validBits in 8..64) bitDepth = validBits
                    audioFormat = leU16(buf, body + 24)
                }
            } else if (id == "data") {
                dataBytes = size
                break
            }
            if (size < 0L) break
            val next = body.toLong() + size + (size and 1L)
            if (next <= pos || next > buf.size) break
            pos = next.toInt()
        }

        val sr = sampleRateHz?.takeIf { it > 0 } ?: return null
        val isPcmLossless = audioFormat == 1 || audioFormat == 3
        val ch = (channels ?: 2).coerceAtLeast(1)
        val durMs = if (dataBytes != null && byteRate != null && byteRate > 0L) {
            (dataBytes * 1000L) / byteRate
        } else null
        val kbps = byteRate?.let { ((it * 8L) / 1000L).toInt() }?.takeIf { it > 0 }
        return AudioHeaderInfo(
            containerLabel = "WAV",
            sampleRateHz = sr,
            bitDepth = bitDepth?.takeIf { it > 0 },
            channels = ch,
            bitrateKbps = kbps,
            durationMs = durMs,
            isLossless = isPcmLossless,
        )
    }

    internal fun parseMp4AlacHeader(buf: ByteArray): AudioHeaderInfo? {
        val needle = byteArrayOf('a'.code.toByte(), 'l'.code.toByte(), 'a'.code.toByte(), 'c'.code.toByte())
        var i = 8
        while (i + 32 <= buf.size) {
            if (buf[i] == needle[0] && buf[i + 1] == needle[1] && buf[i + 2] == needle[2] && buf[i + 3] == needle[3]) {
                val atomSize = beU32(buf, i - 4)
                if (atomSize in 36..64 && i + 32 <= buf.size) {
                    val cfg = i + 8
                    val version = buf[i + 4].toInt() and 0xFF
                    if (version == 0 && cfg + 24 <= buf.size) {
                        val depth = buf[cfg + 5].toInt() and 0xFF
                        val ch = buf[cfg + 9].toInt() and 0xFF
                        val avgBitRate = beU32(buf, cfg + 16).toInt()
                        val sr = beU32(buf, cfg + 20).toInt()
                        if (depth in 16..32 && ch in 1..8 && sr in 8_000..384_000) {
                            return AudioHeaderInfo(
                                containerLabel = "ALAC",
                                sampleRateHz = sr,
                                bitDepth = depth,
                                channels = ch,
                                bitrateKbps = (avgBitRate / 1000).takeIf { it > 0 },
                                isLossless = true,
                            )
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    private fun parseFlacStreamInfoBody(body: ByteArray, offset: Int = 0): FlacStreamInfo? {
        if (body.size - offset < 34) return null
        val b10 = body[offset + 10].toInt() and 0xFF
        val b11 = body[offset + 11].toInt() and 0xFF
        val b12 = body[offset + 12].toInt() and 0xFF
        val b13 = body[offset + 13].toInt() and 0xFF
        val sampleRateHz = (b10 shl 12) or (b11 shl 4) or ((b12 shr 4) and 0x0F)
        val channels = ((b12 ushr 1) and 0x07) + 1
        val bpsMinusOne = ((b12 and 0x01) shl 4) or ((b13 shr 4) and 0x0F)
        val bitDepth = bpsMinusOne + 1
        val b14 = body[offset + 14].toLong() and 0xFFL
        val b15 = body[offset + 15].toLong() and 0xFFL
        val b16 = body[offset + 16].toLong() and 0xFFL
        val b17 = body[offset + 17].toLong() and 0xFFL
        val totalSamples = ((b13.toLong() and 0x0FL) shl 32) or
            (b14 shl 24) or (b15 shl 16) or (b16 shl 8) or b17
        if (sampleRateHz < 8000 || sampleRateHz > 768000) return null
        if (bitDepth < 4 || bitDepth > 32) return null
        return FlacStreamInfo(
            bitDepth = bitDepth,
            sampleRateHz = sampleRateHz,
            channels = channels,
            totalSamples = totalSamples.takeIf { it > 0L },
        )
    }

    private fun readFlacStreamInfo(input: InputStream): FlacStreamInfo? {
        return try {
            fun readFully(buf: ByteArray, off: Int = 0, len: Int = buf.size - off): Boolean {
                var o = off
                var remaining = len
                while (remaining > 0) {
                    val n = input.read(buf, o, remaining)
                    if (n <= 0) return false
                    o += n
                    remaining -= n
                }
                return true
            }
            fun skipFully(n: Long): Boolean {
                var remaining = n
                while (remaining > 0) {
                    val skipped = input.skip(remaining)
                    if (skipped <= 0) {
                        if (input.read() == -1) return false
                        remaining -= 1
                    } else {
                        remaining -= skipped
                    }
                }
                return true
            }
            val id3 = ByteArray(10)
            if (!readFully(id3)) return null
            var first = id3
            if (first[0] == 'I'.code.toByte() && first[1] == 'D'.code.toByte() && first[2] == '3'.code.toByte()) {
                val size = ((first[6].toInt() and 0x7F) shl 21) or
                    ((first[7].toInt() and 0x7F) shl 14) or
                    ((first[8].toInt() and 0x7F) shl 7) or
                    (first[9].toInt() and 0x7F)
                if (!skipFully(size.toLong())) return null
                val magic = ByteArray(4)
                if (!readFully(magic)) return null
                first = ByteArray(10)
                magic.copyInto(first, 0, 0, 4)
                if (!(first[0] == 'f'.code.toByte() && first[1] == 'L'.code.toByte() &&
                        first[2] == 'a'.code.toByte() && first[3] == 'C'.code.toByte())
                ) return null
            } else {
                if (!(first[0] == 'f'.code.toByte() && first[1] == 'L'.code.toByte() &&
                        first[2] == 'a'.code.toByte() && first[3] == 'C'.code.toByte())
                ) return null
                val lookahead = first.copyOfRange(4, 10)
                return readFlacBlocksWithPrefix(lookahead, input)
            }
            readFlacBlocks(input)
        } catch (_: Exception) {
            null
        }
    }

    private fun readFlacBlocks(input: InputStream): FlacStreamInfo? {
        try {
            repeat(64) {
                val h = ByteArray(4)
                var o = 0
                while (o < 4) {
                    val n = input.read(h, o, 4 - o)
                    if (n <= 0) return null
                    o += n
                }
                val header = h[0].toInt() and 0xFF
                val isLast = (header and 0x80) != 0
                val type = header and 0x7F
                val len = ((h[1].toInt() and 0xFF) shl 16) or
                    ((h[2].toInt() and 0xFF) shl 8) or
                    (h[3].toInt() and 0xFF)
                if (len < 0 || len > 32 * 1024 * 1024) return null
                if (type == 0) {
                    if (len < 34) return null
                    val body = ByteArray(34)
                    var bo = 0
                    while (bo < 34) {
                        val n = input.read(body, bo, 34 - bo)
                        if (n <= 0) return null
                        bo += n
                    }
                    var rest = (len - 34).toLong()
                    while (rest > 0) {
                        val s = input.skip(rest)
                        if (s <= 0) {
                            if (input.read() == -1) break
                            rest -= 1
                        } else rest -= s
                    }
                    return parseFlacStreamInfoBody(body, 0)
                }
                var remaining = len.toLong()
                while (remaining > 0) {
                    val s = input.skip(remaining)
                    if (s <= 0) {
                        if (input.read() == -1) return null
                        remaining -= 1
                    } else remaining -= s
                }
                if (isLast) return null
            }
        } catch (_: Exception) {
            return null
        }
        return null
    }

    private fun readFlacBlocksWithPrefix(prefix: ByteArray, input: InputStream): FlacStreamInfo? {
        return try {
            val buffered = SequenceInputStream(ByteArrayInputStream(prefix), input)
            readFlacBlocks(buffered)
        } catch (_: Exception) {
            null
        }
    }

    /** Decodes 10-byte IEEE 754 standard extended float (big-endian), used in AIFF COMM chunks. */
    fun decodeIeeeExtended80(buf: ByteArray, offset: Int): Double {
        if (offset + 10 > buf.size) return 0.0
        val expHi = buf[offset].toInt() and 0xFF
        val expLo = buf[offset + 1].toInt() and 0xFF
        val sign = (expHi and 0x80) != 0
        val expon = ((expHi and 0x7F) shl 8) or expLo
        var hiMant = 0L
        for (i in 2..5) hiMant = (hiMant shl 8) or (buf[offset + i].toLong() and 0xFFL)
        var loMant = 0L
        for (i in 6..9) loMant = (loMant shl 8) or (buf[offset + i].toLong() and 0xFFL)
        if (expon == 0 && hiMant == 0L && loMant == 0L) return 0.0
        if (expon == 0x7FFF) return Double.NaN
        val e = expon - 16383
        val hi = hiMant.toDouble() * 2.0.pow(e - 31)
        val lo = loMant.toDouble() * 2.0.pow(e - 63)
        val value = hi + lo
        return if (sign) -value else value
    }

    fun leU16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    fun leU32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFFL) or
            ((b[o + 1].toLong() and 0xFFL) shl 8) or
            ((b[o + 2].toLong() and 0xFFL) shl 16) or
            ((b[o + 3].toLong() and 0xFFL) shl 24)

    fun leU64(b: ByteArray, o: Int): Long {
        var r = 0L
        for (i in 7 downTo 0) r = (r shl 8) or (b[o + i].toLong() and 0xFFL)
        return r
    }

    fun beU16(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    fun beU32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFFL) shl 24) or
            ((b[o + 1].toLong() and 0xFFL) shl 16) or
            ((b[o + 2].toLong() and 0xFFL) shl 8) or
            (b[o + 3].toLong() and 0xFFL)

    fun beU64(b: ByteArray, o: Int): Long {
        var r = 0L
        for (i in 0..7) r = (r shl 8) or (b[o + i].toLong() and 0xFFL)
        return r
    }
}

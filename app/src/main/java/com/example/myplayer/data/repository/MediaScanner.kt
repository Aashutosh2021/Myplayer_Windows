package com.example.myplayer.data.repository

import android.content.Context
import android.util.Log
import com.example.myplayer.data.local.dao.FolderDao
import com.example.myplayer.data.local.dao.SongDao
import com.example.myplayer.data.local.entity.FolderEntity
import com.example.myplayer.data.local.entity.SongEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

@Singleton
class MediaScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val folderDao: FolderDao
) {
    private val supportedExtensions = setOf(
        "mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma",
        "aiff", "aif", "aifc", "dsf", "dff"
    )

    private data class ScannedTrack(
        val song: SongEntity,
        val fileName: String
    )

    private data class AudioMetadata(
        var title: String? = null,
        var artist: String? = null,
        var album: String? = null,
        var durationMs: Long = 0L,
        var artworkBytes: ByteArray? = null,
        var artworkIsFrontCover: Boolean = false
    )

    suspend fun scanAllFolders() = withContext(Dispatchers.IO) {
        val folders = folderDao.getFoldersSync()
        val discoveredSongs = mutableListOf<ScannedTrack>()

        if (folders.isEmpty()) {
            val userMusic = File(System.getProperty("user.home"), "Music")
            if (userMusic.exists() && userMusic.isDirectory) {
                val defaultFolder = FolderEntity(userMusic.absolutePath, "Music")
                folderDao.addFolder(defaultFolder)
                scanDirectoryRecursive(userMusic, discoveredSongs, depth = 0)
            }
        } else {
            for (folder in folders) {
                resolveFolderDir(folder)?.let { dir ->
                    scanDirectoryRecursive(dir, discoveredSongs, depth = 0)
                }
            }
        }

        val deduplicated = deduplicateSongs(discoveredSongs)
        songDao.clearAllLocalSongs()
        if (deduplicated.isNotEmpty()) {
            songDao.insertSongs(deduplicated)
        }
        Log.i("MediaScanner", "Scanned ${deduplicated.size} deduplicated songs across ${folders.size} folder(s)")
    }

    suspend fun scanFolder(folder: FolderEntity) = withContext(Dispatchers.IO) {
        val dir = resolveFolderDir(folder) ?: return@withContext
        val discoveredSongs = mutableListOf<ScannedTrack>()
        scanDirectoryRecursive(dir, discoveredSongs, depth = 0)
        val deduplicated = deduplicateSongs(discoveredSongs)

        if (deduplicated.isNotEmpty()) {
            songDao.insertSongs(deduplicated)
            Log.i("MediaScanner", "Scanned ${deduplicated.size} songs from ${folder.uri}")
        }
    }

    private fun resolveFolderDir(folder: FolderEntity): File? {
        val rawUri = folder.uri.trim()
        val cleanPath = if (rawUri.startsWith("file://", ignoreCase = true)) {
            runCatching { File(java.net.URI(rawUri)).absolutePath }.getOrElse {
                android.net.Uri.parse(rawUri).path ?: rawUri.removePrefix("file://")
            }
        } else {
            rawUri
        }
        val dir = File(cleanPath)
        if (!dir.exists() || !dir.isDirectory) {
            Log.w("MediaScanner", "Folder does not exist or is not a directory: ${folder.uri}")
            return null
        }
        return dir
    }

    private fun scanDirectoryRecursive(
        dir: File,
        out: MutableList<ScannedTrack>,
        depth: Int,
        visitedDirs: MutableSet<String> = mutableSetOf()
    ) {
        if (depth > 8) return
        val canonicalDir = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath).lowercase()
        if (!visitedDirs.add(canonicalDir)) return

        val files = dir.listFiles() ?: return
        for (file in files) {
            if (file.isHidden || file.name.startsWith(".")) continue
            if (file.isDirectory) {
                scanDirectoryRecursive(file, out, depth + 1, visitedDirs)
            } else if (file.isFile && file.extension.lowercase() in supportedExtensions && file.length() > 0L) {
                out.add(
                    ScannedTrack(
                        song = createSongEntityFromFile(file),
                        fileName = file.name.trim().lowercase()
                    )
                )
            }
        }
    }

    private fun extractNormalizedFileName(pathOrUri: String): String {
        val cleaned = pathOrUri.replace('\\', '/').trimEnd('/')
        val afterSlash = cleaned.substringAfterLast('/')
        return afterSlash.substringAfterLast(':').trim().lowercase()
    }

    private fun splitTitleAndArtistFromFileName(rawName: String, defaultArtist: String): Pair<String, String> {
        val sepIdx = rawName.lastIndexOf(" - ")
        if (sepIdx > 0 && sepIdx + 3 < rawName.length) {
            val parsedTitle = rawName.substring(0, sepIdx).trim().ifBlank { rawName }
            val parsedArtist = rawName.substring(sepIdx + 3).trim().ifBlank { defaultArtist }
            return parsedTitle to parsedArtist
        }
        return rawName to defaultArtist
    }

    private fun deduplicateSongs(tracks: List<ScannedTrack>): List<SongEntity> {
        // Prioritize entries that have real artist metadata & valid duration so clean tagged
        // records win over fallback "Unknown Artist" / "Local Artist" or duration-less duplicates.
        val prioritized = tracks.sortedByDescending { track ->
            val hasRealArtist = track.song.artist.isNotBlank() &&
                !track.song.artist.equals("Local Artist", ignoreCase = true) &&
                !track.song.artist.equals("Unknown Artist", ignoreCase = true) &&
                !track.song.artist.equals("<unknown>", ignoreCase = true)
            val hasDuration = track.song.duration > 0L
            (if (hasRealArtist) 2 else 0) + (if (hasDuration) 1 else 0)
        }

        val seenIds = HashSet<String>(prioritized.size)
        val seenPaths = HashSet<String>(prioritized.size)
        val seenFiles = HashSet<String>(prioritized.size)
        val seenMeta = HashSet<Triple<String, String, Long>>(prioritized.size)
        val seenSwappedMeta = HashSet<Triple<String, String, Long>>(prioritized.size)
        val seenCombinedDur = HashSet<String>(prioritized.size)
        val result = ArrayList<SongEntity>(prioritized.size)

        for (track in prioritized) {
            val song = track.song
            if (!seenIds.add(song.id)) continue
            val normPath = runCatching { File(song.path).canonicalPath }.getOrDefault(song.path)
                .replace('\\', '/')
                .trim()
                .lowercase()
            if (!seenPaths.add(normPath)) continue

            val normFile = track.fileName.trim().lowercase().ifBlank {
                extractNormalizedFileName(song.path)
            }
            val normTitle = song.title.trim().lowercase()
            val normArtist = song.artist.trim().lowercase()
            val isGenericArtist = normArtist.isBlank() ||
                normArtist == "local artist" ||
                normArtist == "unknown artist" ||
                normArtist == "<unknown>"
            val durBucket = song.duration / 2000L

            // Include duration bucket with filename so distinct tracks sharing a generic filename
            // across different sub-folders aren't dropped, while identical copies collapse cleanly.
            val fileKey = if (song.duration > 0L) "$normFile#$durBucket" else "$normFile#${song.album.trim().lowercase()}"
            if (normFile.contains('.') && !seenFiles.add(fileKey)) continue

            val metaKey = Triple(normTitle, normArtist, durBucket)
            if (normTitle.isNotBlank() && song.duration > 0L && !seenMeta.add(metaKey)) continue

            // Collapse swapped (Title, Artist) vs (Artist, Title) copies in the same duration bucket.
            if (normTitle.isNotBlank() && !isGenericArtist && song.duration > 0L) {
                val swappedKey = Triple(minOf(normTitle, normArtist), maxOf(normTitle, normArtist), durBucket)
                if (!seenSwappedMeta.add(swappedKey)) continue
            }

            // Collapse untagged "Title - Artist" / generic-artist copy if the tagged copy was already accepted.
            if (isGenericArtist && normTitle.isNotBlank() && song.duration > 0L) {
                if ("$normTitle#$durBucket" in seenCombinedDur) continue
            }

            if (normTitle.isNotBlank() && !isGenericArtist && song.duration > 0L) {
                seenCombinedDur.add("$normTitle - $normArtist#$durBucket")
                seenCombinedDur.add("$normArtist - $normTitle#$durBucket")
            }

            result.add(song)
        }
        return result
    }

    private fun createSongEntityFromFile(file: File): SongEntity {
        val fileNameWithoutExt = file.nameWithoutExtension
        val defaultArtist = file.parentFile?.name ?: "Unknown Artist"
        val (fallbackTitle, fallbackArtist) = splitTitleAndArtistFromFileName(fileNameWithoutExt, defaultArtist)
        val fallbackAlbum = file.parentFile?.name ?: "Unknown Album"

        val meta = extractAudioMetadata(file)
        val title = meta.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val artist = meta.artist?.takeIf { it.isNotBlank() } ?: fallbackArtist
        val album = meta.album?.takeIf { it.isNotBlank() } ?: fallbackAlbum

        val songId = generateIdForPath(file.absolutePath)
        val artPath = meta.artworkBytes?.let { bytes ->
            cacheArtworkBytes(songId, bytes)
        } ?: findCompanionArtwork(file)

        val durationMs = if (meta.durationMs > 0L) {
            meta.durationMs
        } else {
            estimateDurationMs(file)
        }

        return SongEntity(
            id = songId,
            title = title,
            artist = artist,
            album = album,
            duration = durationMs.coerceAtLeast(1_000L),
            path = file.absolutePath,
            albumArt = artPath,
            dateAdded = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
            playCount = 0,
            videoId = null
        )
    }

    private fun estimateDurationMs(file: File): Long {
        val approxBytesPerSec = when (file.extension.lowercase()) {
            "wav", "aiff", "aif", "aifc" -> 176_400L
            "flac" -> 112_500L
            "dsf", "dff" -> 705_600L
            "m4a", "aac", "opus", "ogg" -> 24_000L
            else -> 32_000L
        }
        return ((file.length() / approxBytesPerSec) * 1000L).coerceAtLeast(30_000L)
    }

    private fun cacheArtworkBytes(artKey: String, bytes: ByteArray): String? {
        if (bytes.size < 128) return null
        return runCatching {
            val artDir = File(context.cacheDir, "local_art").apply { mkdirs() }
            val outFile = File(artDir, "$artKey.jpg")
            if (!outFile.exists() || outFile.length() != bytes.size.toLong()) {
                outFile.writeBytes(bytes)
            }
            outFile.absolutePath
        }.getOrNull()
    }

    private fun findCompanionArtwork(file: File): String? {
        val parent = file.parentFile ?: return null
        val candidates = listOf(
            "${file.nameWithoutExtension}.jpg",
            "${file.nameWithoutExtension}.png",
            "cover.jpg",
            "cover.png",
            "folder.jpg",
            "folder.png",
            "front.jpg",
            "front.png"
        )
        for (name in candidates) {
            val f = File(parent, name)
            if (f.isFile && f.length() > 128L) return f.absolutePath
        }
        return null
    }

    private fun extractAudioMetadata(file: File): AudioMetadata {
        val meta = AudioMetadata()
        try {
            val header = ByteArray(12)
            val headerRead = file.inputStream().use { readUpTo(it, header, 12) }
            if (headerRead < 4) return meta

            when {
                header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte() -> {
                    val tagEndOffset = file.inputStream().buffered(16384).use { bis ->
                        parseId3v2(bis, meta)
                    }
                    if (meta.durationMs <= 0L && file.extension.equals("mp3", ignoreCase = true)) {
                        parseMp3Duration(file, tagEndOffset, meta)
                    }
                }
                header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                    header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() -> {
                    file.inputStream().buffered(16384).use { bis ->
                        parseFlac(bis, meta)
                    }
                }
                header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
                    header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte() -> {
                    file.inputStream().buffered(16384).use { bis ->
                        parseOgg(bis, meta)
                    }
                }
                headerRead >= 8 && isMp4Signature(header) -> {
                    parseMp4(file, meta)
                }
                headerRead >= 12 &&
                    header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                    header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() &&
                    header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte() -> {
                    parseWav(file, meta)
                }
                file.extension.equals("mp3", ignoreCase = true) -> {
                    parseMp3Duration(file, 0L, meta)
                }
            }
        } catch (_: Exception) {
        }
        return meta
    }

    private fun isMp4Signature(header: ByteArray): Boolean {
        val box = String(header, 4, 4, Charsets.US_ASCII)
        return box == "ftyp" || box == "moov" || box == "mdat" || box == "wide" || box == "free"
    }

    // ── ID3v2 (MP3 / AIFF / Tagged Audio) ────────────────────────────────────
    private fun parseId3v2(input: InputStream, meta: AudioMetadata): Long {
        val header = ByteArray(10)
        if (!readFully(input, header, 10)) return 0L
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val totalTagBody = syncSafeInt(header, 6).coerceIn(0, 32 * 1024 * 1024)
        var remaining = totalTagBody
        val tagUnsync = (flags and 0x80) != 0

        if (major >= 3 && (flags and 0x40) != 0 && remaining >= 4) {
            val extLenBuf = ByteArray(4)
            if (!readFully(input, extLenBuf, 4)) return (10 + totalTagBody).toLong()
            remaining -= 4
            val extSkip = if (major >= 4) {
                (syncSafeInt(extLenBuf, 0) - 4).coerceAtLeast(0)
            } else {
                beInt32(extLenBuf, 0).coerceAtLeast(0)
            }
            val toSkip = extSkip.coerceAtMost(remaining)
            if (!skipFully(input, toSkip.toLong())) return (10 + totalTagBody).toLong()
            remaining -= toSkip
        }

        val frameHeaderLen = if (major == 2) 6 else 10
        val frameHeader = ByteArray(frameHeaderLen)
        while (remaining >= frameHeaderLen) {
            if (!readFully(input, frameHeader, frameHeaderLen)) break
            remaining -= frameHeaderLen
            if (frameHeader[0] == 0.toByte()) break

            val frameId = if (major == 2) {
                String(frameHeader, 0, 3, Charsets.US_ASCII)
            } else {
                String(frameHeader, 0, 4, Charsets.US_ASCII)
            }
            val frameSize = when (major) {
                2 -> ((frameHeader[3].toInt() and 0xFF) shl 16) or
                    ((frameHeader[4].toInt() and 0xFF) shl 8) or
                    (frameHeader[5].toInt() and 0xFF)
                3 -> beInt32(frameHeader, 4)
                else -> syncSafeInt(frameHeader, 4)
            }
            if (frameSize <= 0 || frameSize > remaining) break

            val frameFlags = if (major >= 3) frameHeader[9].toInt() and 0xFF else 0
            val compressedOrEncrypted = major >= 3 && (frameFlags and 0x0C) != 0
            val frameUnsync = tagUnsync || (major >= 4 && (frameFlags and 0x02) != 0)
            val isTextWanted = frameId == "TIT2" || frameId == "TT2" ||
                frameId == "TPE1" || frameId == "TP1" ||
                frameId == "TALB" || frameId == "TAL" ||
                frameId == "TLEN" || frameId == "TLE"
            val isArtWanted = frameId == "APIC" || frameId == "PIC"

            if (!compressedOrEncrypted && ((isTextWanted && frameSize <= 256 * 1024) || (isArtWanted && frameSize <= 16 * 1024 * 1024))) {
                var payload = ByteArray(frameSize)
                if (!readFully(input, payload, frameSize)) break
                remaining -= frameSize
                if (frameUnsync) {
                    payload = deUnsync(payload)
                }
                when (frameId) {
                    "TIT2", "TT2" -> parseId3TextFrame(payload)?.let { if (meta.title == null) meta.title = it }
                    "TPE1", "TP1" -> parseId3TextFrame(payload)?.let { if (meta.artist == null) meta.artist = it }
                    "TALB", "TAL" -> parseId3TextFrame(payload)?.let { if (meta.album == null) meta.album = it }
                    "TLEN", "TLE" -> parseId3TextFrame(payload)?.toLongOrNull()?.takeIf { it > 0L }?.let {
                        if (meta.durationMs <= 0L) meta.durationMs = it
                    }
                    "APIC" -> parseApicFrame(payload, isLegacyPic = false)?.let { (picType, img) ->
                        if (meta.artworkBytes == null || (picType == 3 && !meta.artworkIsFrontCover)) {
                            meta.artworkBytes = img
                            meta.artworkIsFrontCover = (picType == 3)
                        }
                    }
                    "PIC" -> parseApicFrame(payload, isLegacyPic = true)?.let { (picType, img) ->
                        if (meta.artworkBytes == null || (picType == 3 && !meta.artworkIsFrontCover)) {
                            meta.artworkBytes = img
                            meta.artworkIsFrontCover = (picType == 3)
                        }
                    }
                }
            } else {
                if (!skipFully(input, frameSize.toLong())) break
                remaining -= frameSize
            }
        }
        return (10L + totalTagBody)
    }

    private fun parseId3TextFrame(payload: ByteArray): String? {
        if (payload.size < 2) return null
        val encoding = payload[0].toInt() and 0xFF
        val textBytes = payload.copyOfRange(1, payload.size)
        return decodeId3String(textBytes, encoding)
            .trimEnd('\u0000')
            .replace("\u0000", " / ")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun parseApicFrame(payload: ByteArray, isLegacyPic: Boolean): Pair<Int, ByteArray>? {
        if (payload.size < 6) return null
        val encoding = payload[0].toInt() and 0xFF
        var pos = 1
        if (isLegacyPic) {
            pos += 3 // 3-char format e.g. "JPG"
        } else {
            while (pos < payload.size && payload[pos] != 0.toByte()) pos++
            pos++ // skip null
        }
        if (pos >= payload.size) return null
        val picType = payload[pos].toInt() and 0xFF
        pos++
        // Skip description until encoding-specific null terminator
        if (encoding == 1 || encoding == 2) {
            while (pos + 1 < payload.size) {
                if (payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte()) {
                    pos += 2
                    break
                }
                pos += 2
            }
        } else {
            while (pos < payload.size) {
                if (payload[pos] == 0.toByte()) {
                    pos += 1
                    break
                }
                pos += 1
            }
        }
        if (pos >= payload.size) return null
        val imgBytes = payload.copyOfRange(pos, payload.size)
        return if (imgBytes.size >= 128) picType to imgBytes else null
    }

    private fun decodeId3String(bytes: ByteArray, encoding: Int): String {
        if (bytes.isEmpty()) return ""
        return when (encoding) {
            0 -> String(bytes, Charsets.ISO_8859_1)
            1 -> {
                if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                } else if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                } else {
                    String(bytes, Charsets.UTF_16)
                }
            }
            2 -> String(bytes, Charsets.UTF_16BE)
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun deUnsync(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i]
            out.write(b.toInt())
            if (b == 0xFF.toByte() && i + 1 < data.size && data[i + 1] == 0x00.toByte()) {
                i += 2
            } else {
                i += 1
            }
        }
        return out.toByteArray()
    }

    private fun parseMp3Duration(file: File, offset: Long, meta: AudioMetadata) {
        try {
            val fileLen = file.length()
            if (fileLen <= offset + 4) return
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset)
                val probe = ByteArray(minOf(65536L, fileLen - offset).toInt())
                val n = raf.read(probe)
                if (n < 4) return
                for (i in 0..(n - 4)) {
                    val b0 = probe[i].toInt() and 0xFF
                    val b1 = probe[i + 1].toInt() and 0xFF
                    if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) continue
                    val versionBits = (b1 ushr 3) and 0x03
                    val layerBits = (b1 ushr 1) and 0x03
                    if (versionBits == 1 || layerBits == 0) continue

                    val b2 = probe[i + 2].toInt() and 0xFF
                    val bitrateIdx = (b2 ushr 4) and 0x0F
                    val srIdx = (b2 ushr 2) and 0x03
                    if (bitrateIdx == 0 || bitrateIdx == 15 || srIdx == 3) continue

                    val sampleRateBase = when (srIdx) {
                        0 -> 44100
                        1 -> 48000
                        else -> 32000
                    }
                    val sampleRate = when (versionBits) {
                        3 -> sampleRateBase       // MPEG1
                        2 -> sampleRateBase / 2   // MPEG2
                        else -> sampleRateBase / 4 // MPEG2.5
                    }
                    val bitrateKbps = lookupMp3Bitrate(versionBits, layerBits, bitrateIdx) ?: continue
                    val channelMode = ((probe[i + 3].toInt() and 0xFF) ushr 6) and 0x03
                    val sideInfoSize = if (versionBits == 3) {
                        if (channelMode == 3) 17 else 32
                    } else {
                        if (channelMode == 3) 9 else 17
                    }
                    val xingPos = i + 4 + sideInfoSize
                    if (xingPos + 12 <= n) {
                        val tag = String(probe, xingPos, 4, Charsets.US_ASCII)
                        if (tag == "Xing" || tag == "Info") {
                            val xingFlags = beInt32(probe, xingPos + 4)
                            if ((xingFlags and 0x01) != 0) {
                                val frames = beInt32(probe, xingPos + 8).toLong() and 0xFFFFFFFFL
                                val samplesPerFrame = if (versionBits == 3) 1152L else 576L
                                if (frames > 0L && sampleRate > 0) {
                                    meta.durationMs = (frames * samplesPerFrame * 1000L) / sampleRate
                                    return
                                }
                            }
                        }
                    }
                    val audioBytes = (fileLen - offset - i).coerceAtLeast(0L)
                    meta.durationMs = (audioBytes * 8L) / bitrateKbps
                    return
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun lookupMp3Bitrate(versionBits: Int, layerBits: Int, idx: Int): Int? {
        val mpeg1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        val mpeg2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        return if (layerBits == 1) { // Layer III
            if (versionBits == 3) mpeg1L3.getOrNull(idx) else mpeg2L3.getOrNull(idx)
        } else {
            mpeg1L3.getOrNull(idx)
        }
    }

    // ── FLAC (STREAMINFO + VORBIS_COMMENT + PICTURE) ─────────────────────────
    private fun parseFlac(input: InputStream, meta: AudioMetadata) {
        if (!skipFully(input, 4L)) return // "fLaC"
        val blockHdr = ByteArray(4)
        for (blockIdx in 0 until 64) {
            if (!readFully(input, blockHdr, 4)) break
            val isLast = (blockHdr[0].toInt() and 0x80) != 0
            val blockType = blockHdr[0].toInt() and 0x7F
            val blockLen = ((blockHdr[1].toInt() and 0xFF) shl 16) or
                ((blockHdr[2].toInt() and 0xFF) shl 8) or
                (blockHdr[3].toInt() and 0xFF)

            when {
                blockType == 0 && blockLen >= 18 && blockLen <= 1024 -> {
                    val buf = ByteArray(blockLen)
                    if (!readFully(input, buf, blockLen)) break
                    val sampleRate = ((buf[10].toInt() and 0xFF) shl 12) or
                        ((buf[11].toInt() and 0xFF) shl 4) or
                        ((buf[12].toInt() and 0xF0) ushr 4)
                    val totalSamples = ((buf[13].toLong() and 0x0F) shl 32) or
                        ((buf[14].toLong() and 0xFF) shl 24) or
                        ((buf[15].toLong() and 0xFF) shl 16) or
                        ((buf[16].toLong() and 0xFF) shl 8) or
                        (buf[17].toLong() and 0xFF)
                    if (sampleRate > 0 && totalSamples > 0L) {
                        meta.durationMs = (totalSamples * 1000L) / sampleRate
                    }
                }
                blockType == 4 && blockLen in 8..(2 * 1024 * 1024) -> {
                    val buf = ByteArray(blockLen)
                    if (!readFully(input, buf, blockLen)) break
                    parseVorbisComments(buf, 0, meta)
                }
                blockType == 6 && blockLen in 32..(16 * 1024 * 1024) -> {
                    val buf = ByteArray(blockLen)
                    if (!readFully(input, buf, blockLen)) break
                    parseFlacPicture(buf)?.let { (picType, img) ->
                        if (meta.artworkBytes == null || (picType == 3 && !meta.artworkIsFrontCover)) {
                            meta.artworkBytes = img
                            meta.artworkIsFrontCover = (picType == 3)
                        }
                    }
                }
                else -> {
                    if (!skipFully(input, blockLen.toLong())) break
                }
            }
            if (isLast) break
        }
    }

    private fun parseFlacPicture(data: ByteArray): Pair<Int, ByteArray>? {
        if (data.size < 32) return null
        var pos = 0
        val picType = beInt32(data, pos)
        pos += 4
        val mimeLen = beInt32(data, pos)
        pos += 4
        if (mimeLen < 0 || pos + mimeLen + 4 > data.size) return null
        pos += mimeLen
        val descLen = beInt32(data, pos)
        pos += 4
        if (descLen < 0 || pos + descLen + 20 > data.size) return null
        pos += descLen + 16 // skip description + width, height, depth, indexed colors
        val imgLen = beInt32(data, pos)
        pos += 4
        if (imgLen < 128 || pos + imgLen > data.size) return null
        return picType to data.copyOfRange(pos, pos + imgLen)
    }

    // ── OGG / Opus (VORBIS_COMMENT) ──────────────────────────────────────────
    private fun parseOgg(input: InputStream, meta: AudioMetadata) {
        val pageHdr = ByteArray(27)
        val segTable = ByteArray(255)
        val assembled = ByteArrayOutputStream(16384)
        var totalCollected = 0
        val maxCollect = 512 * 1024

        for (page in 0 until 16) {
            if (!readFully(input, pageHdr, 27)) break
            if (pageHdr[0] != 'O'.code.toByte() || pageHdr[1] != 'g'.code.toByte() ||
                pageHdr[2] != 'g'.code.toByte() || pageHdr[3] != 'S'.code.toByte()
            ) break
            val segCount = pageHdr[26].toInt() and 0xFF
            if (segCount > 0 && !readFully(input, segTable, segCount)) break
            var bodyLen = 0
            for (i in 0 until segCount) bodyLen += segTable[i].toInt() and 0xFF
            if (bodyLen <= 0 || totalCollected + bodyLen > maxCollect) break
            val body = ByteArray(bodyLen)
            if (!readFully(input, body, bodyLen)) break
            assembled.write(body)
            totalCollected += bodyLen

            val bytes = assembled.toByteArray()
            val vorbisMarker = byteArrayOf(3, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
            val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
            val vorbisIdx = indexOfBytes(bytes, vorbisMarker)
            if (vorbisIdx >= 0) {
                parseVorbisComments(bytes, vorbisIdx + vorbisMarker.size, meta)
                break
            }
            val opusIdx = indexOfBytes(bytes, opusMarker)
            if (opusIdx >= 0) {
                parseVorbisComments(bytes, opusIdx + opusMarker.size, meta)
                break
            }
        }
    }

    private fun parseVorbisComments(data: ByteArray, startOffset: Int, meta: AudioMetadata) {
        var pos = startOffset
        if (pos + 4 > data.size) return
        val vendorLen = leInt32(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > data.size) return
        pos += vendorLen
        val count = leInt32(data, pos).coerceIn(0, 4096)
        pos += 4

        var albumArtistFallback: String? = null
        for (i in 0 until count) {
            if (pos + 4 > data.size) break
            val len = leInt32(data, pos)
            pos += 4
            if (len < 0 || pos + len > data.size) break
            if (len <= 256 * 1024) {
                val entry = String(data, pos, len, Charsets.UTF_8)
                val eqIdx = entry.indexOf('=')
                if (eqIdx > 0) {
                    val key = entry.substring(0, eqIdx).trim()
                    val value = entry.substring(eqIdx + 1).trim()
                    if (value.isNotBlank()) {
                        when {
                            key.equals("TITLE", ignoreCase = true) && meta.title == null -> meta.title = value
                            key.equals("ARTIST", ignoreCase = true) && meta.artist == null -> meta.artist = value
                            key.equals("ALBUMARTIST", ignoreCase = true) && albumArtistFallback == null -> albumArtistFallback = value
                            key.equals("ALBUM", ignoreCase = true) && meta.album == null -> meta.album = value
                        }
                    }
                }
            }
            pos += len
        }
        if (meta.artist == null && albumArtistFallback != null) {
            meta.artist = albumArtistFallback
        }
    }

    // ── MP4 / M4A (mvhd + udta/meta/ilst ©nam, ©ART, ©alb, covr) ─────────────
    private fun parseMp4(file: File, meta: AudioMetadata) {
        RandomAccessFile(file, "r").use { raf ->
            walkMp4Atoms(raf, 0L, raf.length(), activeIlstKey = null, depth = 0, meta = meta)
        }
    }

    private fun walkMp4Atoms(
        raf: RandomAccessFile,
        startOffset: Long,
        endOffset: Long,
        activeIlstKey: String?,
        depth: Int,
        meta: AudioMetadata
    ) {
        if (depth > 8) return
        var cursor = startOffset
        val atomHdr = ByteArray(8)
        val extBuf = ByteArray(8)

        while (cursor + 8L <= endOffset) {
            raf.seek(cursor)
            if (raf.read(atomHdr) != 8) return

            val size32 = ((atomHdr[0].toLong() and 0xFF) shl 24) or
                ((atomHdr[1].toLong() and 0xFF) shl 16) or
                ((atomHdr[2].toLong() and 0xFF) shl 8) or
                (atomHdr[3].toLong() and 0xFF)

            var headerSize = 8L
            val atomSize = when (size32) {
                0L -> endOffset - cursor
                1L -> {
                    if (cursor + 16L > endOffset || raf.read(extBuf) != 8) return
                    headerSize = 16L
                    ((extBuf[0].toLong() and 0xFF) shl 56) or
                        ((extBuf[1].toLong() and 0xFF) shl 48) or
                        ((extBuf[2].toLong() and 0xFF) shl 40) or
                        ((extBuf[3].toLong() and 0xFF) shl 32) or
                        ((extBuf[4].toLong() and 0xFF) shl 24) or
                        ((extBuf[5].toLong() and 0xFF) shl 16) or
                        ((extBuf[6].toLong() and 0xFF) shl 8) or
                        (extBuf[7].toLong() and 0xFF)
                }
                else -> size32
            }

            if (atomSize < headerSize || cursor + atomSize > endOffset) return
            val payloadStart = cursor + headerSize
            val payloadEnd = cursor + atomSize
            val payloadSize = payloadEnd - payloadStart

            val b4 = atomHdr[4]
            val b5 = atomHdr[5]
            val b6 = atomHdr[6]
            val b7 = atomHdr[7]
            val typeAscii = String(atomHdr, 4, 4, Charsets.US_ASCII)
            val ilstTag = when {
                b4 == 0xA9.toByte() && b5 == 'n'.code.toByte() && b6 == 'a'.code.toByte() && b7 == 'm'.code.toByte() -> "nam"
                b4 == 0xA9.toByte() && b5 == 'A'.code.toByte() && b6 == 'R'.code.toByte() && b7 == 'T'.code.toByte() -> "ART"
                b4 == 0xA9.toByte() && b5 == 'a'.code.toByte() && b6 == 'l'.code.toByte() && b7 == 'b'.code.toByte() -> "alb"
                typeAscii == "aART" || typeAscii == "covr" -> typeAscii
                else -> null
            }

            when {
                typeAscii == "moov" || typeAscii == "udta" || typeAscii == "ilst" -> {
                    walkMp4Atoms(raf, payloadStart, payloadEnd, activeIlstKey, depth + 1, meta)
                }
                typeAscii == "meta" && payloadSize >= 4L -> {
                    walkMp4Atoms(raf, payloadStart + 4L, payloadEnd, activeIlstKey, depth + 1, meta)
                }
                ilstTag != null -> {
                    walkMp4Atoms(raf, payloadStart, payloadEnd, ilstTag, depth + 1, meta)
                }
                typeAscii == "mvhd" && payloadSize >= 20L -> {
                    val mvhdBuf = ByteArray(minOf(payloadSize, 32L).toInt())
                    raf.seek(payloadStart)
                    if (raf.read(mvhdBuf) == mvhdBuf.size) {
                        val version = mvhdBuf[0].toInt() and 0xFF
                        if (version == 0 && mvhdBuf.size >= 20) {
                            val timescale = beInt32(mvhdBuf, 12).toLong() and 0xFFFFFFFFL
                            val duration = beInt32(mvhdBuf, 16).toLong() and 0xFFFFFFFFL
                            if (timescale > 0L && duration > 0L) {
                                meta.durationMs = (duration * 1000L) / timescale
                            }
                        } else if (version == 1 && mvhdBuf.size >= 32) {
                            val timescale = beInt32(mvhdBuf, 20).toLong() and 0xFFFFFFFFL
                            val duration = beInt64(mvhdBuf, 24)
                            if (timescale > 0L && duration > 0L) {
                                meta.durationMs = (duration * 1000L) / timescale
                            }
                        }
                    }
                }
                activeIlstKey != null && typeAscii == "data" && payloadSize in 9L..(16L * 1024L * 1024L) -> {
                    val buf = ByteArray(payloadSize.toInt())
                    raf.seek(payloadStart)
                    if (raf.read(buf) == buf.size) {
                        val dataType = beInt32(buf, 0)
                        if (activeIlstKey == "covr") {
                            val imgBytes = buf.copyOfRange(8, buf.size)
                            if (imgBytes.size >= 128 && meta.artworkBytes == null) {
                                meta.artworkBytes = imgBytes
                            }
                        } else {
                            val charset: Charset = if (dataType == 2) Charsets.UTF_16BE else Charsets.UTF_8
                            val text = String(buf, 8, buf.size - 8, charset).trimEnd('\u0000').trim()
                            if (text.isNotBlank()) {
                                when (activeIlstKey) {
                                    "nam" -> if (meta.title == null) meta.title = text
                                    "ART" -> meta.artist = text
                                    "aART" -> if (meta.artist == null) meta.artist = text
                                    "alb" -> if (meta.album == null) meta.album = text
                                }
                            }
                        }
                    }
                }
            }
            cursor = payloadEnd
        }
    }

    // ── WAV (RIFF/WAVE fmt + data + optional embedded id3) ───────────────────
    private fun parseWav(file: File, meta: AudioMetadata) {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            if (len < 20L) return
            var cursor = 12L
            val chunkHdr = ByteArray(8)
            var byteRate = 0L
            var dataSize = 0L

            while (cursor + 8L <= len) {
                raf.seek(cursor)
                if (raf.read(chunkHdr) != 8) break
                val chunkId = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                val chunkSize = leInt32(chunkHdr, 4).toLong() and 0xFFFFFFFFL
                val payloadStart = cursor + 8L
                if (payloadStart + chunkSize > len) break

                when (chunkId) {
                    "fmt " -> if (chunkSize >= 16L) {
                        val fmt = ByteArray(16)
                        if (raf.read(fmt) == 16) {
                            byteRate = leInt32(fmt, 8).toLong() and 0xFFFFFFFFL
                        }
                    }
                    "data" -> dataSize = chunkSize
                    "id3 ", "ID3 " -> if (chunkSize in 10L..(8L * 1024L * 1024L)) {
                        val id3Bytes = ByteArray(chunkSize.toInt())
                        if (raf.read(id3Bytes) == id3Bytes.size) {
                            parseId3v2(id3Bytes.inputStream(), meta)
                        }
                    }
                }
                val paddedSize = if ((chunkSize and 1L) == 1L) chunkSize + 1L else chunkSize
                cursor = payloadStart + paddedSize
            }
            if (byteRate > 0L && dataSize > 0L) {
                meta.durationMs = (dataSize * 1000L) / byteRate
            }
        }
    }

    // ── Byte & Stream Helpers ────────────────────────────────────────────────
    private fun syncSafeInt(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0x7F) shl 21) or
            ((buf[offset + 1].toInt() and 0x7F) shl 14) or
            ((buf[offset + 2].toInt() and 0x7F) shl 7) or
            (buf[offset + 3].toInt() and 0x7F)

    private fun beInt32(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
            ((buf[offset + 1].toInt() and 0xFF) shl 16) or
            ((buf[offset + 2].toInt() and 0xFF) shl 8) or
            (buf[offset + 3].toInt() and 0xFF)

    private fun beInt64(buf: ByteArray, offset: Int): Long =
        ((buf[offset].toLong() and 0xFF) shl 56) or
            ((buf[offset + 1].toLong() and 0xFF) shl 48) or
            ((buf[offset + 2].toLong() and 0xFF) shl 40) or
            ((buf[offset + 3].toLong() and 0xFF) shl 32) or
            ((buf[offset + 4].toLong() and 0xFF) shl 24) or
            ((buf[offset + 5].toLong() and 0xFF) shl 16) or
            ((buf[offset + 6].toLong() and 0xFF) shl 8) or
            (buf[offset + 7].toLong() and 0xFF)

    private fun leInt32(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    private fun readUpTo(input: InputStream, buf: ByteArray, count: Int): Int {
        var total = 0
        while (total < count) {
            val n = input.read(buf, total, count - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun readFully(input: InputStream, buf: ByteArray, count: Int): Boolean =
        readUpTo(input, buf, count) == count

    private fun skipFully(input: InputStream, count: Long): Boolean {
        var remaining = count
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val toRead = remaining.coerceAtMost(scratch.size.toLong()).toInt()
                val n = input.read(scratch, 0, toRead)
                if (n <= 0) return false
                remaining -= n
            }
        }
        return true
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun generateIdForPath(path: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(path.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun pickFolderDialog(): File? {
        var selectedFile: File? = null
        if (SwingUtilities.isEventDispatchThread()) {
            val chooser = JFileChooser().apply {
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                dialogTitle = "Select Music Folder"
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                selectedFile = chooser.selectedFile
            }
        } else {
            SwingUtilities.invokeAndWait {
                val chooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    dialogTitle = "Select Music Folder"
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    selectedFile = chooser.selectedFile
                }
            }
        }
        return selectedFile
    }
}

package com.example.myplayer.stems.data

import android.content.Context
import com.example.myplayer.stems.model.SeparatedStemTrack
import com.example.myplayer.stems.model.StemType
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Disk LRU cache for separated 4-stem tracks under `cacheDir/stems/<hash>/`.
 * Automatically evicts least-recently-used stem folders when total size exceeds [MAX_CACHE_BYTES].
 */
@Singleton
class StemCacheManager @Inject constructor(
    private val context: Context
) {
    companion object {
        private const val STEMS_DIR = "stems"
        private const val META_FILE = "meta.json"
        private const val PIPELINE_VERSION = 2
        // 1.5 GB LRU cap on Windows Desktop for lossless 32-bit IEEE Float WAV stems
        private const val MAX_CACHE_BYTES = 1500L * 1024L * 1024L
    }

    private val rootDir: File
        get() = File(context.cacheDir, STEMS_DIR).apply { mkdirs() }

    fun trackDir(trackId: String): File {
        val hash = md5Hex(trackId).take(20)
        return File(rootDir, hash).apply { mkdirs() }
    }

    fun getCachedTrack(trackId: String): SeparatedStemTrack? {
        val dir = File(rootDir, md5Hex(trackId).take(20))
        val metaFile = File(dir, META_FILE)
        if (!dir.exists() || !metaFile.exists()) return null

        return runCatching {
            val json = JSONObject(metaFile.readText(Charsets.UTF_8))
            if (json.optInt("pipelineVersion", 1) < PIPELINE_VERSION) {
                dir.deleteRecursively()
                return null
            }
            val files = StemType.ORDERED.associateWith { File(dir, it.fileName) }
            val track = SeparatedStemTrack(
                trackId = json.optString("trackId", trackId),
                title = json.optString("title", "Track"),
                artist = json.optString("artist", ""),
                durationMs = json.optLong("durationMs", 0L),
                sampleRateHz = json.optInt("sampleRateHz", 44100),
                stemFiles = files
            )
            if (track.allFilesExist()) {
                metaFile.setLastModified(System.currentTimeMillis())
                track
            } else {
                null
            }
        }.getOrNull()
    }

    fun saveMetadata(track: SeparatedStemTrack) {
        val dir = trackDir(track.trackId)
        val meta = JSONObject().apply {
            put("pipelineVersion", PIPELINE_VERSION)
            put("trackId", track.trackId)
            put("title", track.title)
            put("artist", track.artist)
            put("durationMs", track.durationMs)
            put("sampleRateHz", track.sampleRateHz)
            put("updatedAt", System.currentTimeMillis())
        }
        File(dir, META_FILE).writeText(meta.toString(), Charsets.UTF_8)
        enforceLruLimit(preserveTrackId = track.trackId)
    }

    fun deleteTrackCache(trackId: String) {
        val dir = File(rootDir, md5Hex(trackId).take(20))
        if (dir.exists()) dir.deleteRecursively()
    }

    fun clearAll() {
        rootDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    fun totalCacheBytes(): Long {
        return rootDir.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    private fun enforceLruLimit(preserveTrackId: String? = null) {
        val preserveHash = preserveTrackId?.let { md5Hex(it).take(20) }
        val dirs = rootDir.listFiles()?.filter { it.isDirectory } ?: return
        var total = dirs.sumOf { dirSize(it) }
        if (total <= MAX_CACHE_BYTES) return

        val sortedOldestFirst = dirs.sortedBy { d ->
            val meta = File(d, META_FILE)
            if (meta.exists()) meta.lastModified() else d.lastModified()
        }
        for (dir in sortedOldestFirst) {
            if (total <= MAX_CACHE_BYTES) break
            if (dir.name == preserveHash) continue
            val size = dirSize(dir)
            if (dir.deleteRecursively()) {
                total -= size
            }
        }
    }

    private fun dirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    private fun md5Hex(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

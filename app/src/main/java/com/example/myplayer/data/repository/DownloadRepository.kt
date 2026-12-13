package com.example.myplayer.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.myplayer.data.local.dao.CachedLyricsDao
import com.example.myplayer.data.local.dao.DownloadedSongDao
import com.example.myplayer.data.local.dao.SongDao
import com.example.myplayer.data.local.entity.DownloadedSongEntity
import com.example.myplayer.data.lyrics.LyricsRepository
import com.example.myplayer.data.online.model.OnlineSong
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.playback.DesktopChunkStreamProxy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloadedSongDao: DownloadedSongDao,
    private val songDao: SongDao,
    private val cachedLyricsDao: CachedLyricsDao,
    private val okHttpClient: OkHttpClient = OkHttpClient()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val batchJobs = ConcurrentHashMap<Long, Job>()
    private val lyricsRepository: LyricsRepository by lazy {
        val innertubeApi = runCatching {
            com.example.myplayer.di.AppContainer.get(com.example.myplayer.data.online.InnertubeApi::class.java)
        }.getOrNull()
        val fourArgCtor = LyricsRepository::class.java.constructors.firstOrNull { ctor ->
            ctor.parameterCount == 4 &&
                ctor.parameterTypes[3].isAssignableFrom(com.example.myplayer.data.online.InnertubeApi::class.java)
        }
        if (fourArgCtor != null) {
            fourArgCtor.newInstance(context, okHttpClient, cachedLyricsDao, innertubeApi) as LyricsRepository
        } else {
            LyricsRepository(context, okHttpClient, cachedLyricsDao)
        }
    }

    private suspend fun resolveConfiguredDownloadDir(): File? {
        val rawConfigured = runCatching {
            com.example.myplayer.data.local.prefs.PreferencesManager(context).downloadFolderUri.firstOrNull()
        }.getOrNull()?.trim()
        if (rawConfigured.isNullOrBlank()) return null

        val cleanPath = if (rawConfigured.startsWith("file://", ignoreCase = true)) {
            runCatching { File(java.net.URI(rawConfigured)).absolutePath }.getOrElse {
                Uri.parse(rawConfigured).path ?: rawConfigured.removePrefix("file://")
            }
        } else {
            rawConfigured
        }
        val baseDir = File(cleanPath).takeIf { it.exists() && it.isDirectory } ?: return null
        val targetDir = if (baseDir.name.equals("MyPlayer", ignoreCase = true)) baseDir else File(baseDir, "MyPlayer")
        targetDir.mkdirs()
        return targetDir.takeIf { it.exists() && it.isDirectory }
    }

    private suspend fun downloadDir(): File {
        resolveConfiguredDownloadDir()?.let { return it }
        val fallbackDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
            ?: File(context.filesDir, "Music")
        fallbackDir.mkdirs()
        return fallbackDir
    }

    private suspend fun resolveOutputFile(fileName: String): File = File(downloadDir(), fileName)

    private val _downloadProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Int>> = _downloadProgress.asStateFlow()

    private val _playlistBatchStatus = MutableStateFlow<Map<Long, Pair<Int, Int>>>(emptyMap())
    val playlistBatchStatus: StateFlow<Map<Long, Pair<Int, Int>>> = _playlistBatchStatus.asStateFlow()

    fun setDownloadProgress(videoId: String, progress: Int) {
        _downloadProgress.update { it + (videoId to progress) }
    }

    fun removeDownload(videoId: String) {
        _downloadProgress.update { it - videoId }
    }

    fun isDownloading(videoId: String): Boolean = _downloadProgress.value.containsKey(videoId)

    fun cancelPlaylistBatchDownload(playlistId: Long) {
        batchJobs.remove(playlistId)?.cancel()
        _playlistBatchStatus.update { it - playlistId }
    }

    fun startSequentialDownloads(
        playlistId: Long,
        songs: List<PlayableSong.Online>,
        resolveSong: suspend (PlayableSong.Online) -> OnlineSong?
    ) {
        if (songs.isEmpty()) return
        if (batchJobs[playlistId]?.isActive == true) return
        val job = scope.launch {
            try {
                songs.forEachIndexed { index, song ->
                    _playlistBatchStatus.update { it + (playlistId to (index + 1 to songs.size)) }
                    val resolved = runCatching { resolveSong(song) }.getOrNull() ?: return@forEachIndexed
                    if (isDownloaded(resolved.videoId)) return@forEachIndexed
                    if (!startDownload(resolved)) return@forEachIndexed
                    withTimeoutOrNull(1500L) {
                        downloadProgress.first { it.containsKey(resolved.videoId) }
                    }
                    downloadProgress.first { !it.containsKey(resolved.videoId) }
                }
            } finally {
                batchJobs.remove(playlistId)
                _playlistBatchStatus.update { it - playlistId }
            }
        }
        batchJobs[playlistId] = job
    }

    fun getAllDownloads(): Flow<List<DownloadedSongEntity>> = downloadedSongDao.getAllDownloads()

    suspend fun isDownloaded(videoId: String): Boolean = withContext(Dispatchers.IO) {
        downloadedSongDao.existsById(videoId)
    }

    fun getDownloadedById(id: String): Flow<List<DownloadedSongEntity>> =
        downloadedSongDao.searchDownloads("")

    fun startDownload(song: OnlineSong): Boolean {
        val rawStreamUrl = DesktopChunkStreamProxy.unwrapUpstreamUrlIfProxy(song.streamUrl)
        if (rawStreamUrl.isNullOrBlank() || !rawStreamUrl.startsWith("http")) {
            Log.e("DownloadRepository", "[DOWNLOAD] No valid stream URL for ${song.videoId}")
            com.example.myplayer.telemetry.MyPlayerTelemetry.recordMessage(
                tag = "DownloadRepository",
                message = "No valid stream URL for download",
                extra = mapOf("videoId" to song.videoId, "op" to "startDownload")
            )
            return false
        }

        if (activeJobs.containsKey(song.videoId)) {
            Log.i("DownloadRepository", "[DOWNLOAD] Already downloading ${song.videoId}")
            return true
        }

        Log.i("DownloadRepository", "[DOWNLOAD] Starting desktop download for: ${song.title} (${song.videoId})")
        setDownloadProgress(song.videoId, 0)

        val job = scope.launch {
            var tempFileToClean: File? = null
            try {
                val musicDir = downloadDir()

                val safeTitle = song.title
                    .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
                    .replace(Regex(" {2,}"), " ")
                    .trim()
                    .take(60)
                    .ifBlank { song.videoId }

                val finalFileName = "$safeTitle [${song.videoId}].m4a"
                val tmpFileName = "$safeTitle [${song.videoId}].tmp"
                val destFile = resolveOutputFile(finalFileName)
                val tempFile = File(musicDir, tmpFileName)
                tempFileToClean = tempFile

                // Match the User-Agent to the Innertube client that generated the googlevideo stream URL
                val userAgent = when {
                    rawStreamUrl.contains("c=IOS", ignoreCase = true) ->
                        "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)"
                    rawStreamUrl.contains("c=ANDROID", ignoreCase = true) ->
                        "com.google.android.youtube/19.09.37 (Linux; U; Android 14) gzip"
                    else ->
                        "com.google.android.youtube/19.09.37 (Linux; U; Android 14) gzip"
                }
                val chunkSize = 512L * 1024L // 512 KB chunks for fast, reliable progress & zero CDN throttling

                var totalSize = -1L
                try {
                    val headReq = Request.Builder()
                        .url(rawStreamUrl)
                        .addHeader("User-Agent", userAgent)
                        .addHeader("Range", "bytes=0-0")
                        .build()
                    okHttpClient.newCall(headReq).execute().use { response ->
                        val cr = response.header("Content-Range")
                        if (cr != null) {
                            totalSize = cr.substringAfterLast("/").toLongOrNull() ?: -1L
                        } else if (response.isSuccessful) {
                            totalSize = response.body?.contentLength() ?: -1L
                        }
                    }
                } catch (e: Exception) {
                    Log.w("DownloadRepository", "Could not probe size for ${song.videoId}: ${e.message}")
                }

                tempFile.outputStream().use { out ->
                    var downloaded = 0L
                    if (totalSize > 0) {
                        while (downloaded < totalSize) {
                            if (!isActive) throw CancellationException("Download cancelled")
                            val endOffset = minOf(downloaded + chunkSize - 1, totalSize - 1)
                            var chunkSuccess = false
                            var attempt = 0
                            while (attempt < 4 && !chunkSuccess) {
                                try {
                                    val req = Request.Builder()
                                        .url(rawStreamUrl)
                                        .addHeader("User-Agent", userAgent)
                                        .addHeader("Range", "bytes=$downloaded-$endOffset")
                                        .build()

                                    val bytesReadThisChunk = okHttpClient.newCall(req).execute().use { response ->
                                        if (response.code == 416) return@use -1L
                                        if (!response.isSuccessful && response.code != 206) {
                                            throw IOException("HTTP ${response.code}")
                                        }
                                        val body = response.body ?: throw IOException("Empty body")
                                        val stream = body.byteStream()
                                        val buf = ByteArray(16384)
                                        var chunkBytes = 0L
                                        while (true) {
                                            if (!isActive) throw CancellationException("Download cancelled")
                                            val r = stream.read(buf)
                                            if (r == -1) break
                                            out.write(buf, 0, r)
                                            downloaded += r
                                            chunkBytes += r
                                        }
                                        out.flush()
                                        chunkBytes
                                    }

                                    if (bytesReadThisChunk < 0L) {
                                        chunkSuccess = true
                                        downloaded = totalSize
                                    } else {
                                        chunkSuccess = true
                                    }
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    attempt++
                                    if (attempt >= 4) throw e
                                    delay(500L * attempt)
                                }
                            }
                            val prog = ((downloaded.toFloat() / totalSize) * 100).toInt().coerceIn(0, 99)
                            setDownloadProgress(song.videoId, prog)
                        }
                    } else {
                        val req = Request.Builder()
                            .url(rawStreamUrl)
                            .addHeader("User-Agent", userAgent)
                            .build()
                        okHttpClient.newCall(req).execute().use { response ->
                            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                            val body = response.body ?: throw IOException("Empty body")
                            val stream = body.byteStream()
                            val len = body.contentLength()
                            val buf = ByteArray(16384)
                            while (true) {
                                if (!isActive) throw CancellationException("Download cancelled")
                                val r = stream.read(buf)
                                if (r == -1) break
                                out.write(buf, 0, r)
                                downloaded += r
                                if (len > 0) {
                                    val prog = ((downloaded.toFloat() / len) * 100).toInt().coerceIn(0, 99)
                                    setDownloadProgress(song.videoId, prog)
                                } else {
                                    setDownloadProgress(song.videoId, 50)
                                }
                            }
                            out.flush()
                        }
                    }
                }

                val fileSize = tempFile.length()
                if (fileSize <= 0L) {
                    throw IOException("Downloaded file is empty")
                }

                if (destFile.exists()) destFile.delete()
                if (!tempFile.renameTo(destFile)) {
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()
                }

                // 1. Download and persist HD Poster locally so it works 100% offline on Windows!
                val localPosterUri = downloadAndSaveLocalArtwork(
                    videoId = song.videoId,
                    thumbnailUrl = song.thumbnailUrl,
                    audioDestFile = destFile
                )
                val effectiveThumbnail = localPosterUri ?: song.thumbnailUrl

                val entity = DownloadedSongEntity(
                    id = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    thumbnailUrl = effectiveThumbnail,
                    durationMs = song.durationMs,
                    localPath = destFile.absolutePath,
                    fileSizeBytes = fileSize,
                    downloadedAt = System.currentTimeMillis()
                )
                downloadedSongDao.insert(entity)

                try {
                    val existing = songDao.getSongById(song.videoId) ?: songDao.getSongByVideoId(song.videoId)
                    if (existing != null) {
                        songDao.updateSongVideoId(existing.id, song.videoId)
                        if (localPosterUri != null) {
                            songDao.updateSongArtwork(existing.id, localPosterUri)
                        }
                    } else {
                        songDao.insertSong(
                            com.example.myplayer.data.local.entity.SongEntity(
                                id = song.videoId,
                                title = song.title,
                                artist = song.artist,
                                album = "Downloads",
                                duration = song.durationMs,
                                path = "online://${song.videoId}",
                                albumArt = effectiveThumbnail,
                                dateAdded = System.currentTimeMillis(),
                                playCount = 0,
                                videoId = song.videoId
                            )
                        )
                    }
                } catch (_: Exception) {}

                // 2. Automatically download and cache lyrics + write companion .lrc file next to .m4a!
                try {
                    val lyricsResult = lyricsRepository.fetchLyrics(
                        songId = song.videoId,
                        trackName = song.title,
                        artistName = song.artist,
                        durationSeconds = (song.durationMs / 1000L).toInt(),
                        localPath = destFile.absolutePath
                    )
                    if (lyricsResult != null) {
                        val lrcText = lyricsResult.syncedLyrics?.takeIf { it.isNotBlank() }
                            ?: lyricsResult.plainLyrics?.takeIf { it.isNotBlank() }
                        if (!lrcText.isNullOrBlank()) {
                            lyricsRepository.saveOfflineLrcFile(song.videoId, lrcText)
                            val lrcFile = File(destFile.parentFile, "${destFile.nameWithoutExtension}.lrc")
                            lrcFile.writeText(lrcText, Charsets.UTF_8)
                            Log.i("DownloadRepository", "[DOWNLOAD] Saved offline companion .lrc: ${lrcFile.absolutePath}")
                        }
                    }
                } catch (e: Exception) {
                    Log.w("DownloadRepository", "Could not auto-cache lyrics for ${song.videoId}: ${e.message}")
                }

                Log.i("DownloadRepository", "[DOWNLOAD] Completed successfully: ${song.title} -> ${destFile.absolutePath}")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e("DownloadRepository", "[DOWNLOAD] Failed for ${song.videoId}: ${e.message}")
                com.example.myplayer.telemetry.MyPlayerTelemetry.recordException(
                    throwable = e,
                    tag = "DownloadRepository",
                    extra = mapOf("videoId" to song.videoId, "op" to "startDownload")
                )
            } finally {
                activeJobs.remove(song.videoId)
                removeDownload(song.videoId)
                try {
                    tempFileToClean?.let {
                        if (it.exists()) it.delete()
                    }
                } catch (_: Exception) {}
            }
        }
        activeJobs[song.videoId] = job
        return true
    }

    /**
     * Downloads the song's poster image and saves it to both `~/.myplayer/files/artwork/<videoId>.jpg`
     * and `<audioFileWithoutExtension>.jpg` so posters render immediately when internet is off.
     */
    private fun downloadAndSaveLocalArtwork(
        videoId: String,
        thumbnailUrl: String,
        audioDestFile: File
    ): String? {
        val candidateUrls = buildList {
            if (videoId.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) {
                add("https://i.ytimg.com/vi/$videoId/hq720.jpg")
                add("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
            }
            if (thumbnailUrl.startsWith("http")) {
                add(thumbnailUrl)
            }
        }.distinct()

        for (url in candidateUrls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", "Mozilla/5.0")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.size > 512) {
                            val artworkDir = File(context.filesDir, "artwork").apply { mkdirs() }
                            val artFile = File(artworkDir, "$videoId.jpg")
                            artFile.writeBytes(bytes)
                            audioDestFile.parentFile?.let { parent ->
                                val companionJpg = File(parent, "${audioDestFile.nameWithoutExtension}.jpg")
                                runCatching { companionJpg.writeBytes(bytes) }
                            }
                            return artFile.absolutePath
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    suspend fun deleteDownload(entity: DownloadedSongEntity) {
        activeJobs.remove(entity.id)?.cancel()
        removeDownload(entity.id)
        try {
            if (entity.localPath.startsWith("content://")) {
                val uri = Uri.parse(entity.localPath)
                val doc = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)
                doc?.delete()
            } else {
                val file = DesktopAudioBackend.resolveLocalFile(entity.localPath) ?: File(entity.localPath)
                file.parentFile?.let { parent ->
                    File(parent, "${file.nameWithoutExtension}.lrc").delete()
                    File(parent, "${file.nameWithoutExtension}.jpg").delete()
                }
                file.delete()
            }
            File(File(context.filesDir, "artwork"), "${entity.id}.jpg").delete()
        } catch (e: Exception) {
            Log.e("DownloadRepository", "Could not delete file", e)
        }

        try {
            cachedLyricsDao.deleteLyricsForSong(entity.id)
        } catch (e: Exception) {
            Log.e("DownloadRepository", "Could not delete cached lyrics for ${entity.id}", e)
        }

        downloadedSongDao.deleteById(entity.id)
        Log.i("DownloadRepository", "Deleted download record for ${entity.id}")
    }

    suspend fun deleteDownloadById(videoId: String) = withContext(Dispatchers.IO) {
        activeJobs.remove(videoId)?.cancel()
        removeDownload(videoId)

        val entity = downloadedSongDao.getById(videoId)
        if (entity != null) {
            deleteDownload(entity)
        } else {
            downloadedSongDao.deleteById(videoId)
            try {
                cachedLyricsDao.deleteLyricsForSong(videoId)
            } catch (e: Exception) {
                Log.e("DownloadRepository", "Could not delete cached lyrics for $videoId", e)
            }
        }
    }

    suspend fun insertDownload(song: DownloadedSongEntity) {
        downloadedSongDao.insert(song)
    }

    suspend fun performIntegrityCheck() {
        val downloads = withContext(Dispatchers.IO) {
            downloadedSongDao.getAllDownloadsSync()
        }

        withContext(Dispatchers.IO) {
            val toDelete = mutableListOf<String>()
            val seenFilePaths = mutableSetOf<String>()

            for (download in downloads) {
                val path = download.localPath
                if (path in seenFilePaths) {
                    toDelete.add(download.id)
                    continue
                }
                seenFilePaths.add(path)

                if (activeJobs.containsKey(download.id) || isDownloading(download.id)) {
                    continue
                }

                val resolvedFile = DesktopAudioBackend.resolveLocalFile(path)
                if (resolvedFile != null && resolvedFile.exists() && resolvedFile.length() > 0L) {
                    if (resolvedFile.absolutePath != path) {
                        downloadedSongDao.insert(download.copy(localPath = resolvedFile.absolutePath))
                    }
                } else {
                    toDelete.add(download.id)
                }
            }

            if (toDelete.isNotEmpty()) {
                for (id in toDelete) {
                    downloadedSongDao.deleteById(id)
                }
                Log.i("DownloadRepository", "Cleaned up ${toDelete.size} invalid download records.")
            }
        }
    }

    /**
     * Downloads and saves the song directly as a user-accessible `.mp3` or `.m4a` file
     * in the user's configured custom folder (or `Downloads/MyPlayer` & `Music/MyPlayer` on PC),
     * and indexes it into `songDao` so it also appears under `Library > Local Files`.
     */
    suspend fun exportSongToDeviceStorage(
        song: OnlineSong,
        formatExt: String = "mp3"
    ): Result<String> = withContext(Dispatchers.IO) {
        val ext = if (formatExt.lowercase().trim() == "m4a") "m4a" else "mp3"
        val invalidCharsRegex = Regex("""[\\/:*?"<>|\r\n\t]""")
        fun sanitizeSegment(raw: String, maxLen: Int, fallback: String): String =
            raw.replace(invalidCharsRegex, " ").replace(Regex(" {2,}"), " ").trim().take(maxLen).ifBlank { fallback }
        val safeTitle = sanitizeSegment(song.title, 55, "Track_${song.videoId}")
        val safeArtist = sanitizeSegment(song.artist, 40, "MyPlayer")

        val displayFileName = "$safeTitle - $safeArtist.$ext"
        var tempStagingFile: File? = null

        runCatching {
            setDownloadProgress(song.videoId, 1)

            val existing = downloadedSongDao.getById(song.videoId)
            val stagingDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val stagingFile = File(stagingDir, "export_${song.videoId}_${System.currentTimeMillis()}.$ext")
            tempStagingFile = stagingFile

            var copiedLocal = false
            if (existing != null) {
                val resolved = DesktopAudioBackend.resolveLocalFile(existing.localPath) ?: File(existing.localPath)
                if (resolved.exists() && resolved.length() > 0L) {
                    resolved.copyTo(stagingFile, overwrite = true)
                    copiedLocal = true
                }
            }
            val songStreamUrl = song.streamUrl
            if (!copiedLocal && !songStreamUrl.isNullOrBlank() && !songStreamUrl.startsWith("http")) {
                val cleanLocal = if (songStreamUrl.startsWith("file://")) {
                    Uri.parse(songStreamUrl).path ?: songStreamUrl.removePrefix("file://")
                } else songStreamUrl
                val f = File(cleanLocal)
                if (f.exists() && f.length() > 0L) {
                    f.copyTo(stagingFile, overwrite = true)
                    copiedLocal = true
                }
            }

            if (!copiedLocal) {
                val rawStreamUrl = DesktopChunkStreamProxy.unwrapUpstreamUrlIfProxy(song.streamUrl)
                    ?.takeIf { it.startsWith("http") }
                    ?: throw IllegalStateException("No valid audio stream URL to download")
                val userAgent = "com.google.android.youtube/19.09.37 (Linux; U; Android 14) gzip"
                val req = Request.Builder().url(rawStreamUrl).addHeader("User-Agent", userAgent).build()
                okHttpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("Empty body")
                    val len = body.contentLength()
                    val stream = body.byteStream()
                    stagingFile.outputStream().use { out ->
                        val buf = ByteArray(16384)
                        var downloaded = 0L
                        while (true) {
                            val r = stream.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                            downloaded += r
                            if (len > 0) {
                                setDownloadProgress(song.videoId, ((downloaded * 100) / len).toInt().coerceIn(1, 99))
                            }
                        }
                        out.flush()
                    }
                }
            }

            if (!stagingFile.exists() || stagingFile.length() <= 0L) {
                throw IOException("Downloaded audio file is empty")
            }

            val configuredDir = resolveConfiguredDownloadDir()
            val targetDirs = mutableListOf<File>()
            if (configuredDir != null) {
                targetDirs.add(configuredDir)
            } else {
                val userHome = System.getProperty("user.home") ?: "."
                targetDirs.add(File(File(userHome, "Downloads"), "MyPlayer"))
                targetDirs.add(File(File(userHome, "Music"), "MyPlayer"))
                targetDirs.add(downloadDir())
            }

            var primarySavedFile: File? = null
            for (dir in targetDirs.distinctBy { it.absolutePath }) {
                runCatching {
                    dir.mkdirs()
                    val dest = File(dir, displayFileName)
                    stagingFile.copyTo(dest, overwrite = true)
                    if (primarySavedFile == null) primarySavedFile = dest
                }
            }
            if (primarySavedFile == null && configuredDir != null) {
                runCatching {
                    val fallbackDir = downloadDir()
                    val dest = File(fallbackDir, displayFileName)
                    stagingFile.copyTo(dest, overwrite = true)
                    primarySavedFile = dest
                }
            }

            val finalFile = primarySavedFile ?: throw IOException("Could not write file to Downloads/MyPlayer")
            val songId = "local_${java.security.MessageDigest.getInstance("MD5").digest(finalFile.absolutePath.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)}"

            val localArtUri = runCatching {
                val cachedArtFile = File(File(context.filesDir, "artwork"), "${song.videoId}.jpg")
                if (cachedArtFile.exists() && cachedArtFile.length() > 512L) {
                    val companionJpg = File(finalFile.parentFile, "${finalFile.nameWithoutExtension}.jpg")
                    runCatching { cachedArtFile.copyTo(companionJpg, overwrite = true) }
                    cachedArtFile.absolutePath
                } else {
                    downloadAndSaveLocalArtwork(
                        videoId = song.videoId,
                        thumbnailUrl = song.thumbnailUrl,
                        audioDestFile = finalFile
                    )
                }
            }.getOrNull()

            runCatching {
                val lyricsResult = lyricsRepository.fetchLyrics(
                    songId = song.videoId,
                    trackName = song.title,
                    artistName = song.artist,
                    durationSeconds = (song.durationMs / 1000L).toInt(),
                    localPath = finalFile.absolutePath
                )
                val lrcText = lyricsResult?.syncedLyrics?.takeIf { it.isNotBlank() }
                    ?: lyricsResult?.plainLyrics?.takeIf { it.isNotBlank() }
                if (!lrcText.isNullOrBlank()) {
                    lyricsRepository.saveOfflineLrcFile(song.videoId, lrcText)
                    val companionLrc = File(finalFile.parentFile, "${finalFile.nameWithoutExtension}.lrc")
                    companionLrc.writeText(lrcText, Charsets.UTF_8)
                }
            }

            songDao.insertSongs(
                listOf(
                    com.example.myplayer.data.local.entity.SongEntity(
                        id = songId,
                        title = song.title,
                        artist = song.artist,
                        album = "MyPlayer (${ext.uppercase()})",
                        duration = song.durationMs,
                        path = finalFile.absolutePath,
                        albumArt = localArtUri ?: song.thumbnailUrl.ifBlank { null },
                        dateAdded = System.currentTimeMillis(),
                        playCount = 0,
                        videoId = song.videoId.takeIf { it.length == 11 }
                    )
                )
            )

            setDownloadProgress(song.videoId, 100)
            finalFile.absolutePath
        }.onFailure { err ->
            if (err !is kotlinx.coroutines.CancellationException) {
                com.example.myplayer.telemetry.MyPlayerTelemetry.recordException(
                    throwable = err,
                    tag = "DownloadRepository",
                    extra = mapOf("videoId" to song.videoId, "op" to "exportFile", "format" to ext)
                )
            }
        }.also {
            removeDownload(song.videoId)
            runCatching { tempStagingFile?.delete() }
        }
    }

    fun searchDownloads(query: String): Flow<List<DownloadedSongEntity>> =
        downloadedSongDao.searchDownloads(query)
}

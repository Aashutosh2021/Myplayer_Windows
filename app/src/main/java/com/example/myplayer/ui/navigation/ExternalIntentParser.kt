package com.example.myplayer.ui.navigation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder

sealed interface ParsedExternalIntent {
    data class MyPlayerDeepLink(val url: String) : ParsedExternalIntent
    data class YouTubeVideo(val videoId: String) : ParsedExternalIntent
    data class YouTubePlaylist(val playlistId: String) : ParsedExternalIntent
    data class SearchQuery(val query: String) : ParsedExternalIntent
    data class LocalAudioFile(val pathOrUri: String) : ParsedExternalIntent
}

/**
 * Pure Kotlin parser for Windows CLI arguments, local audio files ("Open With"), YouTube URLs,
 * and `myplayer://` deep links.
 */
object ExternalIntentParser {
    private val AUDIO_EXT_REGEX = Regex("\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|alac|aiff|aif|dsf|dff)$", RegexOption.IGNORE_CASE)
    private val URL_IN_TEXT_REGEX = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)
    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be"
    )

    fun parseArgs(args: Array<String>): List<ParsedExternalIntent> {
        return args.mapNotNull { parseArgument(it) }
    }

    fun parseArgument(rawArg: String?): ParsedExternalIntent? {
        val trimmed = rawArg?.trim()?.trim('"')?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.startsWith("myplayer://", ignoreCase = true)) {
            return ParsedExternalIntent.MyPlayerDeepLink(trimmed)
        }
        parseYouTubeUrlOrShareText(trimmed)?.let { return it }

        if (isAudioFilePathOrUri(trimmed)) {
            val normalizedPath = if (trimmed.startsWith("file://", ignoreCase = true)) {
                runCatching { File(URI(trimmed)).absolutePath }.getOrDefault(trimmed)
            } else {
                trimmed
            }
            return ParsedExternalIntent.LocalAudioFile(normalizedPath)
        }
        return null
    }

    fun isAudioFilePathOrUri(raw: String?): Boolean {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val pathOnly = text.substringBefore('?').substringBefore('#')
        return AUDIO_EXT_REGEX.containsMatchIn(pathOnly)
    }

    fun parseYouTubeUrlOrShareText(rawText: String?): ParsedExternalIntent? {
        val text = rawText?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (text.startsWith("myplayer://", ignoreCase = true)) {
            return ParsedExternalIntent.MyPlayerDeepLink(text)
        }

        val urlCandidate = URL_IN_TEXT_REGEX.find(text)?.value ?: text
        val uri = runCatching { URI(urlCandidate) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in YOUTUBE_HOSTS) return null

        val params = parseQueryParams(uri.rawQuery)
        val pathSegments = (uri.rawPath ?: "").split('/').filter { it.isNotBlank() }

        if (host == "youtu.be" || host == "www.youtu.be") {
            val shortId = pathSegments.firstOrNull().orEmpty().trim()
            if (VIDEO_ID_REGEX.matches(shortId)) {
                return ParsedExternalIntent.YouTubeVideo(shortId)
            }
        }

        params["v"]?.trim()?.takeIf { VIDEO_ID_REGEX.matches(it) }?.let {
            return ParsedExternalIntent.YouTubeVideo(it)
        }

        val seg0 = pathSegments.getOrNull(0)?.lowercase().orEmpty()
        val seg1 = pathSegments.getOrNull(1).orEmpty().trim()

        if (seg0 in setOf("shorts", "live", "embed", "v") && VIDEO_ID_REGEX.matches(seg1)) {
            return ParsedExternalIntent.YouTubeVideo(seg1)
        }

        val listParam = params["list"]?.trim()?.takeIf { it.isNotEmpty() }
        if ((seg0 == "playlist" || listParam != null) && !listParam.isNullOrBlank()) {
            return ParsedExternalIntent.YouTubePlaylist(listParam)
        }

        if (seg0 == "browse" && seg1.startsWith("VL", ignoreCase = true) && seg1.length > 2) {
            return ParsedExternalIntent.YouTubePlaylist(seg1.substring(2))
        }

        val searchQuery = (params["q"] ?: params["search_query"])?.trim()?.takeIf { it.isNotEmpty() }
        if (searchQuery != null) {
            return ParsedExternalIntent.SearchQuery(searchQuery)
        }

        return null
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = decodeUtf8(if (idx >= 0) pair.substring(0, idx) else pair)
            val value = if (idx >= 0) decodeUtf8(pair.substring(idx + 1)) else ""
            if (key.isNotBlank()) map[key] = value
        }
        return map
    }

    private fun decodeUtf8(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}

/**
 * Lightweight localhost single-instance bridge so opening an audio file or `myplayer://` link
 * while MyPlayer Desktop is already running forwards the request to the live window instead of
 * spawning a conflicting database instance.
 */
object DesktopSingleInstanceBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null

    private fun portFile(): File {
        val dir = File(System.getProperty("user.home"), ".myplayer")
        dir.mkdirs()
        return File(dir, "ipc.port")
    }

    fun tryForwardToRunningInstance(args: Array<String>): Boolean {
        val file = portFile()
        if (!file.exists()) return false
        val port = file.readText().trim().toIntOrNull() ?: return false
        return runCatching {
            Socket(InetAddress.getLoopbackAddress(), port).use { sock ->
                sock.soTimeout = 1500
                sock.getOutputStream().bufferedWriter(Charsets.UTF_8).use { writer ->
                    val payload = if (args.isEmpty()) "__ACTIVATE__" else args.joinToString("\n")
                    writer.write(payload)
                    writer.flush()
                }
            }
            true
        }.getOrDefault(false)
    }

    fun startServer(onIncomingPayload: (List<String>) -> Unit) {
        if (serverSocket != null) return
        scope.launch {
            runCatching {
                val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
                serverSocket = server
                portFile().writeText(server.localPort.toString())
                while (isActive && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    runCatching {
                        client.use { s ->
                            val lines = s.getInputStream().bufferedReader(Charsets.UTF_8)
                                .readText()
                                .lines()
                                .filter { it.isNotBlank() && it != "__ACTIVATE__" }
                            onIncomingPayload(lines)
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { portFile().delete() }
    }
}

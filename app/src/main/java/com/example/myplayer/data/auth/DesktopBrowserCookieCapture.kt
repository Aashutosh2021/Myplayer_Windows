package com.example.myplayer.data.auth

import com.example.myplayer.data.spotify.SpotifyIntegrationManager
import com.example.myplayer.data.youtube.YouTubeIntegrationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class CapturedCookie(
    val name: String,
    val value: String,
    val domain: String
)

data class SpotifyBrowserCapture(
    val spDc: String,
    val spKey: String
)

data class YouTubeBrowserCapture(
    val cookieHeader: String,
    val sapisid: String
)

/**
 * Automatic Windows browser login helper using an isolated Chromium-based browser
 * window (Microsoft Edge / Google Chrome / Brave) with DevTools Protocol (CDP)
 * cookie capture over OkHttp WebSocket.
 *
 * Manual cookie paste remains available in the dialogs if the user prefers it or if
 * no supported Chromium browser is installed.
 */
object DesktopBrowserCookieCapture {

    private const val LOGIN_TIMEOUT_MS = 5 * 60 * 1000L
    private const val CDP_STARTUP_TIMEOUT_MS = 15_000L
    private const val POLL_INTERVAL_MS = 1_200L

    private val fallbackOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun defaultWindowsBrowserPaths(
        env: Map<String, String> = System.getenv()
    ): List<String> {
        val pf86 = env["ProgramFiles(x86)"] ?: """C:\Program Files (x86)"""
        val pf = env["ProgramFiles"] ?: """C:\Program Files"""
        val localAppData = env["LOCALAPPDATA"].orEmpty()
        return buildList {
            add("""$pf86\Microsoft\Edge\Application\msedge.exe""")
            add("""$pf\Microsoft\Edge\Application\msedge.exe""")
            if (localAppData.isNotBlank()) {
                add("""$localAppData\Microsoft\Edge\Application\msedge.exe""")
            }
            add("""$pf\Google\Chrome\Application\chrome.exe""")
            add("""$pf86\Google\Chrome\Application\chrome.exe""")
            if (localAppData.isNotBlank()) {
                add("""$localAppData\Google\Chrome\Application\chrome.exe""")
            }
            add("""$pf\BraveSoftware\Brave-Browser\Application\brave.exe""")
            if (localAppData.isNotBlank()) {
                add("""$localAppData\BraveSoftware\Brave-Browser\Application\brave.exe""")
            }
        }
    }

    fun findInstalledChromiumBrowser(
        candidatePaths: List<String> = defaultWindowsBrowserPaths()
    ): File? = candidatePaths
        .asSequence()
        .map { File(it) }
        .firstOrNull { it.exists() && it.isFile }

    internal fun parseCdpCookiesResponse(jsonText: String): List<CapturedCookie> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val resultObj = root.optJSONObject("result") ?: return emptyList()
        val cookiesArray = resultObj.optJSONArray("cookies") ?: return emptyList()
        val out = ArrayList<CapturedCookie>(cookiesArray.length())
        for (i in 0 until cookiesArray.length()) {
            val item = cookiesArray.optJSONObject(i) ?: continue
            val name = item.optString("name", "").trim()
            val value = item.optString("value", "")
            val domain = item.optString("domain", "").trim().lowercase()
            if (name.isNotEmpty() && value.isNotEmpty() && domain.isNotEmpty()) {
                out.add(CapturedCookie(name = name, value = value, domain = domain))
            }
        }
        return out
    }

    internal fun extractSpotifyCookies(cookies: List<CapturedCookie>): SpotifyBrowserCapture? {
        val spotifyCookies = cookies.filter { cookie ->
            val d = cookie.domain.trimStart('.').lowercase()
            d == "spotify.com" || d.endsWith(".spotify.com")
        }
        if (spotifyCookies.isEmpty()) return null

        val prioritized = spotifyCookies.sortedByDescending { cookie ->
            val d = cookie.domain.lowercase()
            when {
                d == "open.spotify.com" || d == ".open.spotify.com" -> 2
                else -> 1
            }
        }
        val spDc = prioritized.firstOrNull {
            it.name == "sp_dc" && it.value.trim().length >= 16
        }?.value?.trim() ?: return null

        val spKey = prioritized.firstOrNull {
            it.name == "sp_key" && it.value.isNotBlank()
        }?.value?.trim().orEmpty()

        return SpotifyBrowserCapture(spDc = spDc, spKey = spKey)
    }

    internal fun extractYouTubeCookies(
        cookies: List<CapturedCookie>,
        hasMusicYoutubePage: Boolean = false
    ): YouTubeBrowserCapture? {
        val relevant = cookies.filter { cookie ->
            val d = cookie.domain.trimStart('.').lowercase()
            d == "youtube.com" || d.endsWith(".youtube.com") ||
                d == "google.com" || d.endsWith(".google.com")
        }
        if (relevant.isEmpty()) return null

        fun domainPriority(domain: String): Int {
            val d = domain.lowercase()
            return when {
                d == "music.youtube.com" || d == ".music.youtube.com" -> 3
                d == "youtube.com" || d == ".youtube.com" -> 2
                else -> 1
            }
        }

        val ytCookies = relevant.filter { domainPriority(it.domain) >= 2 }
        val sapisid = ytCookies.sortedByDescending { domainPriority(it.domain) }
            .firstOrNull {
                (it.name == "SAPISID" || it.name == "__Secure-3PAPISID") &&
                    it.value.trim().length >= 12
            }?.value?.trim() ?: return null

        val hasSessionCookie = ytCookies.any {
            it.name == "SID" ||
                it.name == "HSID" ||
                it.name == "SSID" ||
                it.name == "LOGIN_INFO" ||
                it.name == "__Secure-3PSID"
        }
        if (!hasSessionCookie && !hasMusicYoutubePage) {
            return null
        }

        val merged = LinkedHashMap<String, String>()
        // Apply lowest priority first so music.youtube.com > .youtube.com > .google.com wins cleanly.
        relevant.sortedBy { domainPriority(it.domain) }.forEach { c ->
            merged[c.name] = c.value
        }

        val header = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        return YouTubeBrowserCapture(cookieHeader = header, sapisid = sapisid)
    }

    suspend fun captureSpotifySession(
        okHttpClient: OkHttpClient? = null,
        onStatus: (String) -> Unit = {}
    ): Result<SpotifyBrowserCapture> {
        var firstSpDcPollSeenAtMs = 0L
        return runCdpBrowserCapture(
            loginUrl = SpotifyIntegrationManager.LOGIN_URL,
            serviceDisplayName = "Spotify",
            okHttpClient = okHttpClient ?: fallbackOkHttpClient,
            onStatus = onStatus
        ) { cookies, _ ->
            val captured = extractSpotifyCookies(cookies) ?: return@runCdpBrowserCapture null
            if (captured.spKey.isNotEmpty()) {
                return@runCdpBrowserCapture captured
            }
            val now = System.currentTimeMillis()
            if (firstSpDcPollSeenAtMs == 0L) {
                firstSpDcPollSeenAtMs = now
                null // Give one brief poll for sp_key to arrive if set right after sp_dc
            } else {
                captured
            }
        }
    }

    suspend fun captureYouTubeSession(
        okHttpClient: OkHttpClient? = null,
        onStatus: (String) -> Unit = {}
    ): Result<YouTubeBrowserCapture> {
        return runCdpBrowserCapture(
            loginUrl = YouTubeIntegrationManager.LOGIN_URL,
            serviceDisplayName = "YouTube Music",
            okHttpClient = okHttpClient ?: fallbackOkHttpClient,
            onStatus = onStatus
        ) { cookies, pageUrls ->
            val onMusicYt = pageUrls.any {
                it.startsWith("https://music.youtube.com", ignoreCase = true)
            }
            extractYouTubeCookies(cookies, hasMusicYoutubePage = onMusicYt)
        }
    }

    private suspend fun <T> runCdpBrowserCapture(
        loginUrl: String,
        serviceDisplayName: String,
        okHttpClient: OkHttpClient,
        onStatus: (String) -> Unit,
        extractor: (cookies: List<CapturedCookie>, pageUrls: List<String>) -> T?
    ): Result<T> = withContext(Dispatchers.IO) {
        val browserExe = findInstalledChromiumBrowser()
            ?: return@withContext Result.failure(
                IllegalStateException(
                    "No Microsoft Edge, Google Chrome, or Brave browser found for automatic sign-in. Please use the Paste Cookie tab."
                )
            )

        var profileDir: File? = null
        var process: Process? = null
        var cdpSocket: CdpClientSocket? = null

        try {
            val port = ServerSocket(0).use { it.localPort }
            profileDir = Files.createTempDirectory("myplayer_auth_").toFile()

            withContext(Dispatchers.Main) {
                onStatus("Opening ${browserExe.nameWithoutExtension} sign-in window for $serviceDisplayName...")
            }

            val cmd = listOf(
                browserExe.absolutePath,
                "--remote-debugging-port=$port",
                "--remote-allow-origins=*",
                "--user-data-dir=${profileDir.absolutePath}",
                "--app=$loginUrl",
                "--window-size=560,760",
                "--no-first-run",
                "--no-default-browser-check",
                "--disable-sync"
            )
            process = ProcessBuilder(cmd)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()

            val wsUrl = waitForCdpWebSocketUrl(okHttpClient, port, process)
                ?: throw IllegalStateException(
                    "The browser sign-in window closed or could not connect automatically. Please try again or use Paste Cookie."
                )

            cdpSocket = CdpClientSocket.connect(okHttpClient, wsUrl)

            withContext(Dispatchers.Main) {
                onStatus("Waiting for $serviceDisplayName sign-in in browser window...")
            }

            val deadlineMs = System.currentTimeMillis() + LOGIN_TIMEOUT_MS
            var sawAnyPageTarget = false
            while (System.currentTimeMillis() < deadlineMs) {
                if (!process.isAlive || cdpSocket.isClosed) {
                    throw IllegalStateException("Sign-in browser window was closed before completing login.")
                }

                val pageUrls = fetchOpenPageUrls(okHttpClient, port)
                if (pageUrls.isNotEmpty()) {
                    sawAnyPageTarget = true
                } else if (sawAnyPageTarget) {
                    throw IllegalStateException("Sign-in browser window was closed before completing login.")
                }

                val cookiesJson = cdpSocket.call("Storage.getCookies")
                val cookies = parseCdpCookiesResponse(cookiesJson)
                val extracted = extractor(cookies, pageUrls)
                if (extracted != null) {
                    return@withContext Result.success(extracted)
                }

                delay(POLL_INTERVAL_MS)
            }

            throw IllegalStateException("Sign-in timed out after 5 minutes. Please try again.")
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            withContext(NonCancellable) {
                runCatching { cdpSocket?.call("Browser.close") }
                runCatching { cdpSocket?.close() }
                runCatching {
                    process?.let { proc ->
                        if (proc.isAlive) {
                            proc.destroy()
                            proc.waitFor(500, TimeUnit.MILLISECONDS)
                        }
                        if (proc.isAlive) {
                            proc.destroyForcibly()
                        }
                    }
                }
                runCatching { profileDir?.deleteRecursively() }
            }
        }
    }

    private suspend fun waitForCdpWebSocketUrl(
        client: OkHttpClient,
        port: Int,
        process: Process
    ): String? {
        val deadline = System.currentTimeMillis() + CDP_STARTUP_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive) return null
            val wsUrl = runCatching {
                val req = Request.Builder()
                    .url("http://127.0.0.1:$port/json/version")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    JSONObject(body).optString("webSocketDebuggerUrl").takeIf { it.isNotBlank() }
                }
            }.getOrNull()
            if (wsUrl != null) return wsUrl
            delay(250L)
        }
        return null
    }

    private fun fetchOpenPageUrls(client: OkHttpClient, port: Int): List<String> {
        return runCatching {
            val req = Request.Builder()
                .url("http://127.0.0.1:$port/json/list")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        if (obj.optString("type") == "page") {
                            val url = obj.optString("url")
                            if (url.isNotBlank()) add(url)
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private class CdpClientSocket private constructor() {
        private val nextId = AtomicInteger(1)
        private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()
        private val closedFlag = AtomicBoolean(false)
        @Volatile
        private var webSocket: WebSocket? = null

        val isClosed: Boolean get() = closedFlag.get()

        suspend fun call(method: String): String {
            val ws = webSocket ?: throw IllegalStateException("CDP WebSocket is not connected")
            val id = nextId.getAndIncrement()
            val deferred = CompletableDeferred<String>()
            pending[id] = deferred
            val payload = JSONObject().put("id", id).put("method", method).toString()
            if (!ws.send(payload)) {
                pending.remove(id)
                closedFlag.set(true)
                throw IllegalStateException("Failed to send CDP command: $method")
            }
            return try {
                withTimeout(5_000L) { deferred.await() }
            } finally {
                pending.remove(id)
            }
        }

        fun close() {
            closedFlag.set(true)
            runCatching { webSocket?.close(1000, "Done") }
            pending.values.forEach { it.cancel() }
            pending.clear()
        }

        companion object {
            suspend fun connect(client: OkHttpClient, wsUrl: String): CdpClientSocket {
                val wrapper = CdpClientSocket()
                val openDeferred = CompletableDeferred<Unit>()
                val request = Request.Builder().url(wsUrl).build()
                val ws = client.newWebSocket(
                    request,
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            wrapper.webSocket = webSocket
                            openDeferred.complete(Unit)
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
                            if (obj.has("id")) {
                                val id = obj.optInt("id", -1)
                                wrapper.pending.remove(id)?.complete(text)
                            }
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            wrapper.closedFlag.set(true)
                            wrapper.pending.values.forEach {
                                it.completeExceptionally(IllegalStateException("Browser closed ($reason)"))
                            }
                            wrapper.pending.clear()
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            wrapper.closedFlag.set(true)
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            wrapper.closedFlag.set(true)
                            if (!openDeferred.isCompleted) {
                                openDeferred.completeExceptionally(t)
                            }
                            wrapper.pending.values.forEach { it.completeExceptionally(t) }
                            wrapper.pending.clear()
                        }
                    }
                )
                wrapper.webSocket = ws
                withTimeout(8_000L) { openDeferred.await() }
                return wrapper
            }
        }
    }
}

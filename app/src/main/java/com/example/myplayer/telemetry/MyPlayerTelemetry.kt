package com.example.myplayer.telemetry

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.myplayer.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Self-hosted Crash & Non-Fatal Telemetry + User Registry client for MyPlayer Windows Desktop.
 *
 * Uses the exact same Vercel + Neon PostgreSQL backend contract as MyPlayer Android:
 * - `POST {TELEMETRY_BASE_URL}/api/logs`  (batched fatal crashes + non-fatal exceptions)
 * - `POST {TELEMETRY_BASE_URL}/api/users` (unique Windows installs + user name/email)
 *
 * Windows Desktop adaptations:
 * - Derives a deterministic SHA-256 `install_id` (`win_<32 hex>`) from the Windows
 *   `HKLM\SOFTWARE\Microsoft\Cryptography\MachineGuid` + current username so the same PC
 *   is never counted twice across reinstalls.
 * - Reports Windows OS version, architecture, and PC hostname cleanly in the existing
 *   schema (`android_version` = `"Windows ..."`, `device_manufacturer` = `"Microsoft Windows"`,
 *   `device_model` = `"<Host> (<Arch>)"`, plus `extra.platform = "windows"`).
 * - Captures fatal uncaught JVM crashes synchronously to disk and flushes on next launch.
 */
object MyPlayerTelemetry {

    private const val TAG = "MyPlayerTelemetry"
    private const val PREFS_NAME = "myplayer_telemetry_prefs"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_USER_NAME = "user_name"
    private const val PENDING_FILE_NAME = "pending_telemetry_logs.jsonl"
    private const val MAX_PENDING_LOGS = 50
    private const val DEDUPE_WINDOW_MS = 15_000L

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.%-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val initialized = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentFingerprints = ConcurrentHashMap<String, Long>()
    private val fileLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var activeScreen: String = "Launch"

    @Volatile
    private var cachedInstallId: String = ""

    @Volatile
    private var cachedUserEmail: String? = null

    private val _userEmail = MutableStateFlow<String?>(null)
    val userEmail: StateFlow<String?> = _userEmail.asStateFlow()

    @Volatile
    private var cachedUserName: String? = null

    private val osDisplayVersion: String by lazy {
        val osName = System.getProperty("os.name")?.trim().orEmpty().ifBlank { "Windows" }
        val osVer = System.getProperty("os.version")?.trim().orEmpty()
        if (osVer.isNotBlank() && !osName.contains(osVer)) "$osName ($osVer)" else osName
    }

    private val deviceModelDisplay: String by lazy {
        val host = runCatching {
            System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
                ?: InetAddress.getLocalHost().hostName?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "Windows-PC"
        val arch = System.getProperty("os.arch")?.trim().orEmpty().ifBlank { "x64" }
        "$host ($arch)"
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private fun baseUrl(): String =
        BuildConfig.TELEMETRY_BASE_URL.trim().trimEnd('/')

    private fun apiKey(): String =
        BuildConfig.TELEMETRY_API_KEY.trim()

    internal fun resolveWindowsApiLevel(osName: String = System.getProperty("os.name").orEmpty()): Int = when {
        osName.contains("11") -> 11
        osName.contains("10") -> 10
        osName.contains("8") -> 8
        else -> 10
    }

    internal fun isRunningUnderUnitTest(): Boolean =
        System.getProperty("org.gradle.test.worker") != null

    internal fun isValidEndpointUrl(url: String): Boolean {
        val cleaned = url.trim().trimEnd('/')
        return cleaned.startsWith("https://") && !cleaned.contains("your-myplayer-telemetry")
    }

    private fun isConfigured(): Boolean = isValidEndpointUrl(baseUrl())

    private fun readWindowsMachineGuid(): String? {
        return runCatching {
            val proc = ProcessBuilder(
                "reg", "query",
                "HKLM\\SOFTWARE\\Microsoft\\Cryptography",
                "/v", "MachineGuid"
            )
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            proc.waitFor(3, TimeUnit.SECONDS)
            out.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("MachineGuid", ignoreCase = true) }
                ?.split(Regex("\\s+"))
                ?.lastOrNull()
                ?.takeIf { it.length >= 8 }
        }.getOrNull()
    }

    /**
     * Derives a stable, privacy-safe device ID from Windows `MachineGuid` + username (SHA-256 hashed).
     * Persists across uninstall/reinstall so the same Windows machine is never counted twice in Neon `app_users`.
     */
    private fun resolveStableDeviceId(sp: SharedPreferences): String {
        val machineGuid = readWindowsMachineGuid()
        if (!machineGuid.isNullOrBlank()) {
            val userSeed = System.getProperty("user.name")?.trim().orEmpty()
            val hashed = runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest("myplayer_win_v1:$machineGuid:$userSeed".toByteArray(Charsets.UTF_8))
                "win_" + digest.joinToString("") { "%02x".format(it) }.take(32)
            }.getOrNull()
            if (!hashed.isNullOrBlank()) {
                if (sp.getString(KEY_INSTALL_ID, null) != hashed) {
                    sp.edit().putString(KEY_INSTALL_ID, hashed).apply()
                }
                return hashed
            }
        }

        val existingId = sp.getString(KEY_INSTALL_ID, null)
        return if (!existingId.isNullOrBlank()) {
            existingId
        } else {
            ("win_" + UUID.randomUUID().toString().replace("-", "").take(32)).also {
                sp.edit().putString(KEY_INSTALL_ID, it).apply()
            }
        }
    }

    /**
     * Call once during desktop startup from [com.example.myplayer.di.AppContainer.initialize].
     */
    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val ctx = context.applicationContext
        appContext = ctx
        val sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp

        cachedInstallId = resolveStableDeviceId(sp)
        cachedUserEmail = sp.getString(KEY_USER_EMAIL, null)
            ?.trim()
            ?.lowercase()
            ?.takeIf { isValidEmail(it) }
        _userEmail.value = cachedUserEmail
        cachedUserName = sp.getString(KEY_USER_NAME, null)
            ?: ctx.getSharedPreferences("myplayer_ui_prefs", Context.MODE_PRIVATE)
                .getString("username", null)

        if (apiKey().isEmpty()) {
            Log.w(TAG, "TELEMETRY_API_KEY is blank; /api/logs and /api/users require X-API-Key header.")
        }

        installUncaughtCrashHandler()

        scope.launch {
            flushPendingLogs()
            syncUserToBackend(cachedUserName, cachedUserEmail)
        }
    }

    fun setActiveScreen(screenName: String?) {
        val cleaned = screenName?.trim().orEmpty()
        if (cleaned.isNotEmpty()) {
            activeScreen = cleaned
        }
    }

    fun getSavedUserEmail(): String? = cachedUserEmail

    internal fun resetForTesting() {
        initialized.set(false)
        appContext = null
        prefs = null
        cachedInstallId = ""
        cachedUserEmail = null
        _userEmail.value = null
        cachedUserName = null
        recentFingerprints.clear()
    }

    fun hasSavedUserEmail(): Boolean = isValidEmail(cachedUserEmail)

    fun isValidEmail(email: String?): Boolean {
        val trimmed = email?.trim().orEmpty()
        return trimmed.isNotEmpty() && EMAIL_REGEX.matches(trimmed)
    }

    /**
     * Persists the user's name & valid email locally and syncs to Neon `app_users`.
     */
    fun registerUser(name: String?, email: String?) {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val cleanEmail = email?.trim()?.lowercase()?.takeIf { isValidEmail(it) }

        if (cleanName != null) cachedUserName = cleanName
        if (cleanEmail != null) {
            cachedUserEmail = cleanEmail
            _userEmail.value = cleanEmail
        }

        prefs?.edit()?.apply {
            if (cleanName != null) putString(KEY_USER_NAME, cleanName)
            if (cleanEmail != null) putString(KEY_USER_EMAIL, cleanEmail)
            apply()
        }

        if (initialized.get() && appContext != null) {
            scope.launch {
                syncUserToBackend(cachedUserName, cachedUserEmail)
            }
        }
    }

    /**
     * Returns true if the device currently reports a validated internet-capable network.
     * Defaults to true if ConnectivityManager cannot be queried (e.g. unit tests).
     */
    fun isDeviceOnline(): Boolean {
        val ctx = appContext ?: return true
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    internal fun isTransientNetworkError(throwable: Throwable): Boolean {
        var curr: Throwable? = throwable
        var depth = 0
        while (curr != null && depth < 6) {
            if (curr is UnknownHostException ||
                curr is ConnectException ||
                curr is SocketTimeoutException ||
                curr is SocketException ||
                curr is NoRouteToHostException ||
                curr is InterruptedIOException
            ) {
                return true
            }
            curr = curr.cause
            depth++
        }
        return false
    }

    /**
     * Records a non-fatal exception with exact file/line, Windows OS/PC info,
     * and active screen — identical schema to MyPlayer Android telemetry.
     */
    fun recordException(
        throwable: Throwable,
        tag: String = "App",
        extra: Map<String, String> = emptyMap()
    ) {
        if (throwable is kotlinx.coroutines.CancellationException) return
        if (!initialized.get() || appContext == null) return
        // Do not flood telemetry with expected user-offline / transient network drops.
        if (isTransientNetworkError(throwable)) return
        runCatching {
            val payload = buildLogPayload(
                throwable = throwable,
                isFatal = false,
                tag = tag,
                extra = extra
            )
            val fp = "${payload.optString("error_type")}:${payload.optString("source_file")}:${payload.optInt("line_number")}"
            val now = System.currentTimeMillis()
            val prev = recentFingerprints[fp]
            if (prev != null && now - prev < DEDUPE_WINDOW_MS) {
                return
            }
            recentFingerprints[fp] = now
            if (recentFingerprints.size > 100) {
                recentFingerprints.clear()
            }

            scope.launch {
                val sent = postLogsBatch(listOf(payload))
                if (!sent) {
                    appendPendingLog(payload)
                }
            }
        }
    }

    /**
     * Records a custom non-fatal diagnostic error event without needing a caught Throwable.
     */
    fun recordMessage(
        tag: String,
        message: String,
        extra: Map<String, String> = emptyMap()
    ) {
        recordException(
            throwable = RuntimeException(message),
            tag = tag,
            extra = extra
        )
    }

    private fun installUncaughtCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val payload = buildLogPayload(
                    throwable = throwable,
                    isFatal = true,
                    tag = "UncaughtCrash:${thread.name}",
                    extra = mapOf("thread" to thread.name)
                )
                // Write synchronously to disk so the crash survives process death
                // and uploads on the very next Windows app launch.
                appendPendingLog(payload)
            } catch (_: Throwable) {
                // Never interfere with default crash handling
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun extractSourceLocation(throwable: Throwable): Pair<String?, Int?> {
        val frames = throwable.stackTrace ?: return null to null
        val appFrame = frames.firstOrNull { frame ->
            frame.className.startsWith("com.example.myplayer") &&
                !frame.className.startsWith("com.example.myplayer.telemetry")
        } ?: frames.firstOrNull()
        return appFrame?.fileName to appFrame?.lineNumber?.takeIf { it > 0 }
    }

    private fun buildLogPayload(
        throwable: Throwable,
        isFatal: Boolean,
        tag: String,
        extra: Map<String, String>
    ): JSONObject {
        val (sourceFile, lineNumber) = extractSourceLocation(throwable)
        val extraObj = JSONObject().apply {
            put("platform", "windows")
            put("os_name", System.getProperty("os.name") ?: "Windows")
            put("os_version", System.getProperty("os.version") ?: "unknown")
            put("os_arch", System.getProperty("os.arch") ?: "unknown")
            put("java_version", System.getProperty("java.version") ?: "unknown")
            extra.forEach { (k, v) -> put(k, v) }
        }

        return JSONObject().apply {
            put("is_fatal", isFatal)
            put("error_type", throwable.javaClass.name)
            put("message", throwable.message ?: throwable.localizedMessage ?: "")
            put("stack_trace", throwable.stackTraceToString().take(15_000))
            if (sourceFile != null) put("source_file", sourceFile)
            if (lineNumber != null) put("line_number", lineNumber)
            put("active_screen", activeScreen)
            put("tag", tag)
            if (isValidEmail(cachedUserEmail)) put("user_email", cachedUserEmail)
            put("install_id", cachedInstallId)
            put("app_version", BuildConfig.VERSION_NAME)
            put("version_code", BuildConfig.VERSION_CODE)
            put("android_version", osDisplayVersion)
            put("api_level", resolveWindowsApiLevel())
            put("device_manufacturer", "Microsoft Windows")
            put("device_model", deviceModelDisplay)
            put("extra", extraObj)
        }
    }

    private fun pendingFile(): File? = appContext?.let { File(it.filesDir, PENDING_FILE_NAME) }

    private fun appendPendingLog(payload: JSONObject) {
        val file = pendingFile() ?: return
        appendPendingLineInternal(file, payload.toString())
    }

    internal fun appendPendingLineInternal(file: File, line: String) {
        if (line.isBlank()) return
        synchronized(fileLock) {
            runCatching {
                file.parentFile?.mkdirs()
                val existingLines = if (file.exists()) {
                    file.readLines().filter { it.isNotBlank() }
                } else {
                    emptyList()
                }
                val trimmed = (existingLines + line).takeLast(MAX_PENDING_LOGS)
                file.writeText(trimmed.joinToString("\n") + "\n")
            }
        }
    }

    /**
     * Atomically snapshots pending lines into an `.inflight` file before network upload so
     * any new crash or non-fatal log appended during upload is preserved in [file] and never dropped.
     * If upload fails (or the process dies mid-upload), unsent lines are merged back ahead of newer entries.
     */
    internal fun flushPendingLinesInternal(
        file: File,
        uploader: (List<String>) -> Boolean
    ): Boolean {
        val inFlightFile = File(file.parentFile, "${file.name}.inflight")
        val snapshotLines = synchronized(fileLock) {
            val recovered = if (inFlightFile.exists()) {
                runCatching { inFlightFile.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val current = if (file.exists()) {
                runCatching { file.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val combined = (recovered + current).takeLast(MAX_PENDING_LOGS)
            if (combined.isEmpty()) {
                runCatching { inFlightFile.delete() }
                runCatching { file.delete() }
                return false
            }
            runCatching {
                inFlightFile.parentFile?.mkdirs()
                inFlightFile.writeText(combined.joinToString("\n") + "\n")
                file.delete()
            }
            combined
        }

        val uploaded = runCatching { uploader(snapshotLines) }.getOrDefault(false)

        synchronized(fileLock) {
            if (uploaded) {
                runCatching { inFlightFile.delete() }
            } else {
                runCatching {
                    val newlyAppended = if (file.exists()) {
                        file.readLines().filter { it.isNotBlank() }
                    } else {
                        emptyList()
                    }
                    val merged = (snapshotLines + newlyAppended).takeLast(MAX_PENDING_LOGS)
                    file.parentFile?.mkdirs()
                    file.writeText(merged.joinToString("\n") + "\n")
                    inFlightFile.delete()
                }
            }
        }
        return uploaded
    }

    private fun flushPendingLogs() {
        if (!isConfigured()) return
        val file = pendingFile() ?: return
        repeat(2) {
            val uploaded = flushPendingLinesInternal(file) { lines ->
                val payloads = lines.mapNotNull { line -> runCatching { JSONObject(line) }.getOrNull() }
                if (payloads.isEmpty()) true else postLogsBatch(payloads)
            }
            val hasMore = synchronized(fileLock) { file.exists() && file.length() > 0L }
            if (!uploaded || !hasMore) return
        }
    }

    private fun postLogsBatch(payloads: List<JSONObject>): Boolean {
        if (!isConfigured() || payloads.isEmpty() || isRunningUnderUnitTest()) return false
        return runCatching {
            val wrapper = JSONObject().apply {
                val arr = JSONArray()
                payloads.forEach { arr.put(it) }
                put("logs", arr)
            }
            val request = Request.Builder()
                .url("${baseUrl()}/api/logs")
                .addHeader("Content-Type", "application/json")
                .apply {
                    val key = apiKey()
                    if (key.isNotEmpty()) addHeader("X-API-Key", key)
                }
                .post(wrapper.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val hint = if (resp.code == 401 || resp.code == 403) {
                        " Unauthorized (check TELEMETRY_API_KEY in local.properties)"
                    } else {
                        " ${resp.message}"
                    }
                    Log.w(TAG, "Telemetry /api/logs rejected: HTTP ${resp.code}$hint")
                } else if (runCatching { JSONObject(respBody).optInt("skipped", 0) > 0 }.getOrDefault(false)) {
                    Log.w(TAG, "Telemetry /api/logs reported skipped entries: $respBody")
                }
                resp.isSuccessful
            }
        }.getOrElse { e ->
            Log.w(TAG, "Telemetry upload deferred: ${e.message}")
            false
        }
    }

    internal fun buildUserSyncPayload(name: String?, email: String?): JSONObject {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val cleanEmail = email?.trim()?.lowercase()?.takeIf { isValidEmail(it) }
        return JSONObject().apply {
            put("install_id", cachedInstallId)
            if (cleanEmail != null) put("email", cleanEmail)
            if (cleanName != null) put("user_name", cleanName)
            put("app_version", BuildConfig.VERSION_NAME)
            put("version_code", BuildConfig.VERSION_CODE)
            put("android_version", osDisplayVersion)
            put("api_level", resolveWindowsApiLevel())
            put("device_manufacturer", "Microsoft Windows")
            put("device_model", deviceModelDisplay)
        }
    }

    private suspend fun syncUserToBackend(name: String?, email: String?) {
        if (!initialized.get() || appContext == null || !isConfigured() || cachedInstallId.isBlank() || isRunningUnderUnitTest()) return
        val bodyJson = buildUserSyncPayload(name, email).toString()

        repeat(2) { attempt ->
            var shouldRetry = false
            runCatching {
                val request = Request.Builder()
                    .url("${baseUrl()}/api/users")
                    .addHeader("Content-Type", "application/json")
                    .apply {
                        val key = apiKey()
                        if (key.isNotEmpty()) addHeader("X-API-Key", key)
                    }
                    .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    val respBody = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        if (runCatching { JSONObject(respBody).optBoolean("skipped", false) }.getOrDefault(false)) {
                            Log.w(TAG, "Telemetry /api/users returned skipped=true: $respBody")
                        }
                        return
                    }
                    val hint = if (resp.code == 401 || resp.code == 403) {
                        " Unauthorized (check TELEMETRY_API_KEY in local.properties)"
                    } else {
                        " ${resp.message}"
                    }
                    Log.w(TAG, "Telemetry /api/users failed (attempt ${attempt + 1}): HTTP ${resp.code}$hint")
                    shouldRetry = resp.code >= 500
                }
            }.onFailure { e ->
                Log.w(TAG, "Telemetry user sync failed (attempt ${attempt + 1}): ${e.message}")
                shouldRetry = true
            }
            if (!shouldRetry || attempt == 1) return
            delay(2_000L)
        }
    }
}

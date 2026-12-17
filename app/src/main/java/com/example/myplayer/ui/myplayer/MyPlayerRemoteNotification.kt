package com.example.myplayer.ui.myplayer

import com.example.myplayer.ui.theme.*

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myplayer.ui.theme.NeonLimePrimary
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.min
import kotlin.random.Random

data class MyPlayerRemoteNotification(
    val id: String,
    val title: String,
    val message: String,
    val category: String,
    val buttonText: String,
    val actionUrl: String,
    val showSystemNotification: Boolean,
    val showInAppPopup: Boolean,
    val createdAtMs: Long
)

typealias MochyRemoteNotification = MyPlayerRemoteNotification

object MyPlayerRemoteNotificationManager {
    const val VERCEL_ORIGIN_URL = "https://myplayertelemetry.vercel.app"
    internal const val VERCEL_NOTIFS_API_URL = "$VERCEL_ORIGIN_URL/api/notifications?scope=app"

    private const val PREFS_NAME = "mochy_remote_notifs_prefs"
    private const val KEY_POSTED_SYS_IDS = "posted_sys_notif_ids"
    private const val KEY_SHOWN_POPUP_IDS = "shown_popup_notif_ids"
    private const val KEY_READ_IDS = "read_notif_ids"
    private const val KEY_CACHED_NOTIFS_JSON = "cached_notifs_json"
    private const val KEY_CACHED_ETAG = "cached_static_etag"
    private const val KEY_LAST_SYNC_MS = "last_successful_sync_ms"
    private const val KEY_RATE_LIMIT_UNTIL_MS = "rate_limit_until_ms"
    private const val KEY_RATE_LIMIT_STRIKES = "rate_limit_strikes"
    private const val KEY_LAST_MANUAL_CHECK_MS = "last_manual_check_ms"

    // Poll every 30 minutes (+ 0..3 min random jitter), skip relaunch syncs within 15 minutes,
    // and apply persistent exponential backoff on HTTP 429.
    private const val AUTO_POLL_INTERVAL_MS = 30L * 60L * 1000L
    private const val AUTO_POLL_JITTER_MAX_MS = 3L * 60L * 1000L
    private const val MIN_AUTO_SYNC_GAP_MS = 15L * 60L * 1000L
    private const val MANUAL_CHECK_COOLDOWN_MS = 30L * 1000L
    private const val BASE_429_BACKOFF_MS = 15L * 60L * 1000L
    private const val MAX_429_BACKOFF_MS = 2L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefsLock = Any()
    private val fetchMutex = Mutex()
    @Volatile private var appContext: Context? = null
    @Volatile private var pollingStarted = false
    @Volatile private var trayIcon: TrayIcon? = null

    var enabled by mutableStateOf(true)
    var highlightDonateSection by mutableStateOf(false)
    var pendingNavigateToSettings by mutableStateOf(false)
    var activeRemotePopup by mutableStateOf<MyPlayerRemoteNotification?>(null)
    var notificationHistory by mutableStateOf<List<MyPlayerRemoteNotification>>(emptyList())
    var unreadCount by mutableIntStateOf(0)
    var lastCheckStatus by mutableStateOf("Ready to sync")
    var isRateLimited by mutableStateOf(false)
    var isConnected by mutableStateOf(false)

    private data class FetchResult(
        val httpCode: Int,
        val notifications: List<MyPlayerRemoteNotification> = emptyList(),
        val retryAfterSec: Long? = null,
        val notModified: Boolean = false
    )

    private fun readIdSet(prefs: SharedPreferences, key: String): HashSet<String> =
        HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())

    private fun addIdsToPrefsSet(prefs: SharedPreferences, key: String, ids: Collection<String>): HashSet<String> {
        if (ids.isEmpty()) return readIdSet(prefs, key)
        synchronized(prefsLock) {
            val updated = readIdSet(prefs, key)
            updated.addAll(ids)
            prefs.edit().putStringSet(key, updated).apply()
            return updated
        }
    }

    private fun loadCachedHistory(appCtx: Context) {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_NOTIFS_JSON, null) ?: return
        val cached = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        MyPlayerRemoteNotification(
                            id = obj.optString("id"),
                            title = obj.optString("title"),
                            message = obj.optString("message"),
                            category = obj.optString("category", "UPDATE 🚀"),
                            buttonText = obj.optString("buttonText", "Check It Out 🔥"),
                            actionUrl = obj.optString("actionUrl", ""),
                            showSystemNotification = obj.optBoolean("showSystemNotification", true),
                            showInAppPopup = obj.optBoolean("showInAppPopup", true),
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())

        if (cached.isNotEmpty()) {
            val readIds = readIdSet(prefs, KEY_READ_IDS)
            scope.launch(Dispatchers.Main) {
                if (notificationHistory.isEmpty()) {
                    notificationHistory = cached
                    unreadCount = cached.count { it.id !in readIds }
                }
            }
        }
    }

    private fun saveCachedHistory(prefs: SharedPreferences, list: List<MyPlayerRemoteNotification>) {
        val arr = JSONArray()
        list.take(20).forEach { n ->
            arr.put(
                JSONObject().apply {
                    put("id", n.id)
                    put("title", n.title)
                    put("message", n.message)
                    put("category", n.category)
                    put("buttonText", n.buttonText)
                    put("actionUrl", n.actionUrl)
                    put("showSystemNotification", n.showSystemNotification)
                    put("showInAppPopup", n.showInAppPopup)
                    put("createdAtMs", n.createdAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_CACHED_NOTIFS_JSON, arr.toString()).apply()
    }

    fun startAutoPolling(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        loadCachedHistory(appCtx)
        if (pollingStarted) return
        pollingStarted = true

        scope.launch {
            // Small randomized startup jitter (2–15s) to avoid thundering herd on app launch
            delay(Random.nextLong(2_000L, 15_000L))
            while (true) {
                if (enabled) {
                    fetchNotificationsNow(appCtx, isManualCheck = false)
                }
                val jitter = Random.nextLong(0L, AUTO_POLL_JITTER_MAX_MS)
                delay(AUTO_POLL_INTERVAL_MS + jitter)
            }
        }
    }

    fun checkNowFromUi(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        loadCachedHistory(appCtx)
        scope.launch {
            fetchNotificationsNow(appCtx, isManualCheck = true)
        }
    }

    /**
     * Displays a native Windows Desktop System Tray Toast balloon notification when
     * `showSystemNotification` is enabled on a remote push from `admin.html`.
     */
    private fun showWindowsSystemTrayNotification(notif: MyPlayerRemoteNotification): Boolean {
        return try {
            if (!SystemTray.isSupported()) return false
            val tray = SystemTray.getSystemTray()
            var icon = trayIcon
            if (icon == null) {
                val img = runCatching {
                    val resUrl = MyPlayerRemoteNotificationManager::class.java.getResource("/drawable/app_icon_spark.png")
                    if (resUrl != null) Toolkit.getDefaultToolkit().getImage(resUrl) else null
                }.getOrNull() ?: BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
                icon = TrayIcon(img, "MyPlayer").apply {
                    isImageAutoSize = true
                }
                tray.add(icon)
                trayIcon = icon
            }
            icon.displayMessage(
                "${notif.category} • ${notif.title}",
                notif.message,
                TrayIcon.MessageType.INFO
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun parseIsoOrEpochMs(obj: JSONObject): Long {
        val rawMs = obj.optLong("createdAtMs", 0L)
        if (rawMs > 0L) return rawMs
        val iso = obj.optString("created_at", obj.optString("createdAt", "")).trim()
        if (iso.isNotBlank()) {
            runCatching { return java.time.Instant.parse(iso).toEpochMilli() }
        }
        return System.currentTimeMillis()
    }

    internal fun parseNotificationsPayload(bodyText: String): List<MyPlayerRemoteNotification> {
        val trimmed = bodyText.trim()
        val arr = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("notifications") ?: JSONArray()
            else -> JSONArray()
        }

        val parsedList = mutableListOf<MyPlayerRemoteNotification>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val title = obj.optString("title", "").trim()
            val message = obj.optString("message", "").trim()
            if (title.isBlank() && message.isBlank()) continue
            val rawId = obj.opt("id")?.toString()?.trim().orEmpty()
            val showInApp = if (obj.has("show_in_app")) obj.optBoolean("show_in_app", true)
                else obj.optBoolean("showInAppPopup", true)
            val showSys = if (obj.has("showSystemNotification")) obj.optBoolean("showSystemNotification", true)
                else showInApp
            parsedList.add(
                MyPlayerRemoteNotification(
                    id = rawId.ifBlank { "vercel_$i" },
                    title = title,
                    message = message,
                    category = obj.optString("category", "UPDATE").ifBlank { "UPDATE" },
                    buttonText = obj.optString("button_text", obj.optString("buttonText", "Open")).ifBlank { "Open" },
                    actionUrl = obj.optString("action_url", obj.optString("actionUrl", "")).trim(),
                    showSystemNotification = showSys,
                    showInAppPopup = showInApp,
                    createdAtMs = parseIsoOrEpochMs(obj)
                )
            )
        }
        return parsedList
    }

    /**
     * Fetches active app notifications directly from the unified Vercel + Neon PostgreSQL backend
     * (`https://myplayertelemetry.vercel.app/api/notifications?scope=app`).
     */
    private fun fetchViaVercelApi(prefs: SharedPreferences): FetchResult {
        val conn = (URL(VERCEL_NOTIFS_API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            prefs.getString(KEY_CACHED_ETAG, null)?.takeIf { it.isNotBlank() }?.let { etag ->
                setRequestProperty("If-None-Match", etag)
            }
        }
        return try {
            val code = conn.responseCode
            val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
            if (code == 304) {
                return FetchResult(httpCode = 304, notModified = true)
            }
            if (code !in 200..299) {
                return FetchResult(httpCode = code, retryAfterSec = retryAfter)
            }
            conn.getHeaderField("ETag")?.takeIf { it.isNotBlank() }?.let { etag ->
                prefs.edit().putString(KEY_CACHED_ETAG, etag).apply()
            }

            val bodyText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            FetchResult(httpCode = code, notifications = parseNotificationsPayload(bodyText))
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchNotificationsNow(context: Context, isManualCheck: Boolean = false) {
        if (!fetchMutex.tryLock()) return
        try {
            val appCtx = context.applicationContext
            appContext = appCtx
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()

            // 1. Respect persisted HTTP 429 rate-limit backoff
            val rateLimitUntil = prefs.getLong(KEY_RATE_LIMIT_UNTIL_MS, 0L)
            if (now < rateLimitUntil) {
                val minsLeft = ((rateLimitUntil - now + 59_999L) / 60_000L).coerceAtLeast(1L)
                withContext(Dispatchers.Main) {
                    isRateLimited = true
                    isConnected = false
                    lastCheckStatus = "Server busy (HTTP 429) • Retrying in ~${minsLeft}m"
                    if (isManualCheck && notificationHistory.isNotEmpty()) {
                        activeRemotePopup = notificationHistory.first()
                    }
                }
                return
            }

            // 2. Throttle auto-polls across frequent app restarts (15-min window) & debounce manual taps (30s)
            val lastSyncMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
            if (!isManualCheck && lastSyncMs > 0L && (now - lastSyncMs) < MIN_AUTO_SYNC_GAP_MS) {
                withContext(Dispatchers.Main) {
                    isRateLimited = false
                    isConnected = true
                    val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(lastSyncMs))
                    lastCheckStatus = "Synced $timeStr • ${notificationHistory.size} notification(s)"
                }
                return
            }
            if (isManualCheck) {
                val lastManualMs = prefs.getLong(KEY_LAST_MANUAL_CHECK_MS, 0L)
                if ((now - lastManualMs) < MANUAL_CHECK_COOLDOWN_MS && notificationHistory.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        activeRemotePopup = notificationHistory.first()
                    }
                    return
                }
                prefs.edit().putLong(KEY_LAST_MANUAL_CHECK_MS, now).apply()
            }

            // 3. Fetch directly from Vercel + Neon PostgreSQL API
            val result = fetchViaVercelApi(prefs)
            if (result.notModified) {
                prefs.edit()
                    .putLong(KEY_LAST_SYNC_MS, now)
                    .putLong(KEY_RATE_LIMIT_UNTIL_MS, 0L)
                    .putInt(KEY_RATE_LIMIT_STRIKES, 0)
                    .apply()
                withContext(Dispatchers.Main) {
                    isRateLimited = false
                    isConnected = true
                    val timeStr = SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(now))
                    lastCheckStatus = "Up to date $timeStr • ${notificationHistory.size} notification(s)"
                    if (isManualCheck && notificationHistory.isNotEmpty()) {
                        activeRemotePopup = notificationHistory.first()
                    }
                }
                return
            }

            if (result.httpCode == 429) {
                val strikes = (prefs.getInt(KEY_RATE_LIMIT_STRIKES, 0) + 1).coerceAtMost(5)
                val expBackoffMs = min(BASE_429_BACKOFF_MS * (1L shl (strikes - 1)), MAX_429_BACKOFF_MS)
                val retryHeaderMs = (result.retryAfterSec ?: 0L) * 1000L
                val backoffMs = maxOf(expBackoffMs, retryHeaderMs) + Random.nextLong(10_000L, 60_000L)
                val untilMs = now + backoffMs
                prefs.edit()
                    .putLong(KEY_RATE_LIMIT_UNTIL_MS, untilMs)
                    .putInt(KEY_RATE_LIMIT_STRIKES, strikes)
                    .apply()
                val minsLeft = ((backoffMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                withContext(Dispatchers.Main) {
                    isRateLimited = true
                    isConnected = false
                    lastCheckStatus = "Server quota limit (HTTP 429) • Auto-paused for ${minsLeft}m"
                }
                return
            }

            if (result.httpCode !in 200..299) {
                withContext(Dispatchers.Main) {
                    isRateLimited = false
                    isConnected = false
                    lastCheckStatus = "Sync status: HTTP ${result.httpCode}"
                }
                return
            }

            // Success: reset backoff & persist cache
            val sorted = result.notifications.sortedByDescending { it.createdAtMs }
            prefs.edit()
                .putLong(KEY_LAST_SYNC_MS, now)
                .putLong(KEY_RATE_LIMIT_UNTIL_MS, 0L)
                .putInt(KEY_RATE_LIMIT_STRIKES, 0)
                .apply()
            saveCachedHistory(prefs, sorted)

            val (postedSysIds, shownPopupIds, readIds) = synchronized(prefsLock) {
                Triple(
                    readIdSet(prefs, KEY_POSTED_SYS_IDS),
                    readIdSet(prefs, KEY_SHOWN_POPUP_IDS),
                    readIdSet(prefs, KEY_READ_IDS)
                )
            }

            val computedUnreadCount = sorted.count { it.id !in readIds }
            val newestUnshownPopup = sorted.firstOrNull { it.showInAppPopup && it.id !in shownPopupIds }
            val newestUnpostedSys = sorted.firstOrNull { it.showSystemNotification && it.id !in postedSysIds }

            if (newestUnpostedSys != null) {
                scope.launch {
                    if (showWindowsSystemTrayNotification(newestUnpostedSys)) {
                        addIdsToPrefsSet(prefs, KEY_POSTED_SYS_IDS, listOf(newestUnpostedSys.id))
                    }
                }
            }

            withContext(Dispatchers.Main) {
                isRateLimited = false
                isConnected = true
                notificationHistory = sorted
                unreadCount = computedUnreadCount
                val timeStr = SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(now))
                lastCheckStatus = "Synced $timeStr • ${sorted.size} notification(s)"

                if (newestUnshownPopup != null && activeRemotePopup == null) {
                    activeRemotePopup = newestUnshownPopup
                } else if (isManualCheck && sorted.isNotEmpty()) {
                    activeRemotePopup = sorted.first()
                }
            }
        } catch (_: Exception) {
            withContext(Dispatchers.Main) {
                isConnected = false
                lastCheckStatus = "Offline / waiting for connection"
            }
        } finally {
            fetchMutex.unlock()
        }
    }

    fun dismissActivePopup(context: Context? = appContext) {
        val current = activeRemotePopup
        activeRemotePopup = null
        val targetCtx = context?.applicationContext ?: appContext ?: return
        if (current != null) {
            val prefs = targetCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val readIds = synchronized(prefsLock) {
                addIdsToPrefsSet(prefs, KEY_SHOWN_POPUP_IDS, listOf(current.id))
                addIdsToPrefsSet(prefs, KEY_READ_IDS, listOf(current.id))
            }
            unreadCount = notificationHistory.count { it.id !in readIds }
        }
    }

    fun markAllAsRead(context: Context) {
        val targetCtx = context.applicationContext
        appContext = targetCtx
        val ids = notificationHistory.map { it.id }
        if (ids.isNotEmpty()) {
            val prefs = targetCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            addIdsToPrefsSet(prefs, KEY_READ_IDS, ids)
        }
        unreadCount = 0
    }
}

typealias MochyRemoteNotificationManager = MyPlayerRemoteNotificationManager

@Composable
fun MyPlayerRemoteNotificationPopupDialog(
    notification: MyPlayerRemoteNotification,
    onDismiss: () -> Unit,
    onNavigateToSettings: () -> Unit = {}
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = { /* Forced read: cannot dismiss outside without tapping action button */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight()
                .shadow(24.dp, themeShape(28.dp)),
            shape = themeShape(28.dp),
            color = MyPlayerBlack,
            border = BorderStroke(
                width = 1.6.dp,
                brush = Brush.linearGradient(listOf(MyPlayerAccentGreen, NeonLimePrimary))
            )
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                NeonLimePrimary.copy(alpha = 0.16f),
                                MyPlayerBlack,
                                MyPlayerBlack
                            )
                        )
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = themeShape(99.dp),
                    color = MyPlayerAccentGreen.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, MyPlayerAccentGreen.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = notification.category,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MyPlayerAccentGreen,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = notification.title,
                    fontSize = 21.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MyPlayerTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = notification.message,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MyPlayerTextPrimary.copy(alpha = 0.86f),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(22.dp))

                Button(
                    onClick = {
                        val url = notification.actionUrl.trim()
                        val isDonate = url.contains("donate", ignoreCase = true) ||
                                url.contains("coffee", ignoreCase = true) ||
                                url.contains("setting", ignoreCase = true) ||
                                notification.category.contains("COFFEE", ignoreCase = true) ||
                                notification.category.contains("SUPPORT", ignoreCase = true) ||
                                notification.title.contains("coffee", ignoreCase = true)

                        onDismiss()

                        if (isDonate) {
                            MyPlayerRemoteNotificationManager.highlightDonateSection = true
                            onNavigateToSettings()
                        } else if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            }
                        }
                    },
                    shape = themeShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MyPlayerAccentGreen,
                        contentColor = contrastInkFor(MyPlayerAccentGreen)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = notification.buttonText.ifBlank { "OK, Got It! 👍" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
fun MochyRemoteNotificationPopupDialog(
    notification: MochyRemoteNotification,
    onDismiss: () -> Unit,
    onNavigateToSettings: () -> Unit = {}
) = MyPlayerRemoteNotificationPopupDialog(notification, onDismiss, onNavigateToSettings)

@Composable
fun MyPlayerRemoteNotificationsCenterScreen(
    myplayerState: MyPlayerUiStateHolder? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val history = MyPlayerRemoteNotificationManager.notificationHistory
    val isConnected = MyPlayerRemoteNotificationManager.isConnected
    val isRateLimited = MyPlayerRemoteNotificationManager.isRateLimited
    val statusText = MyPlayerRemoteNotificationManager.lastCheckStatus

    LaunchedEffect(history) {
        if (history.isNotEmpty()) {
            MyPlayerRemoteNotificationManager.markAllAsRead(context)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
            .padding(top = 16.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(42.dp).clip(themeCircleOrSquare()).background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Remote\nNotifications",
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            val statusColor = when {
                isRateLimited -> Color(0xFFFFB74D)
                isConnected -> MyPlayerAccentGreen
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val headerPrefix = when {
                isConnected -> "Connected to myplayertelemetry.vercel.app • "
                isRateLimited -> "Paused (Rate Limited) • "
                else -> "myplayertelemetry.vercel.app • "
            }
            Text(
                text = "$headerPrefix$statusText",
                fontSize = 12.sp,
                color = statusColor
            )
        }

        item {
            Surface(
                shape = themeShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, if (ThemeState.isCrimsonTheme) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Receive Remote Push Notifications",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Fetch live updates, music drops & announcements from myplayertelemetry.vercel.app",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = myplayerState?.remoteNotificationsEnabled ?: MyPlayerRemoteNotificationManager.enabled,
                            onCheckedChange = {
                                myplayerState?.remoteNotificationsEnabled = it
                                MyPlayerRemoteNotificationManager.enabled = it
                            }
                        )
                    }

                    Button(
                        onClick = {
                            MyPlayerRemoteNotificationManager.checkNowFromUi(context)
                        },
                        shape = themeShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MyPlayerAccentGreen,
                            contentColor = contrastInkFor(MyPlayerAccentGreen)
                        ),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sync & Preview Latest Notification Now", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            }
        }

        item {
            Text(
                text = "RECEIVED NOTIFICATIONS (${history.size})",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (history.isEmpty()) {
            item {
                Surface(
                    shape = themeShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, if (ThemeState.isCrimsonTheme) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("🔔", fontSize = 32.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "No remote notifications yet",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Push a notification from https://myplayertelemetry.vercel.app/admin and it will appear here and in your Windows system tray automatically!",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(history, key = { it.id }) { item ->
                val dateText = remember(item.createdAtMs) {
                    SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()).format(Date(item.createdAtMs))
                }
                Surface(
                    shape = themeShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(if (ThemeState.isCrimsonTheme) 2.dp else 1.dp, if (ThemeState.isCrimsonTheme) CrimsonDayInk else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            MyPlayerRemoteNotificationManager.activeRemotePopup = item
                        }
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = themeShape(99.dp),
                                color = MyPlayerAccentGreen.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = item.category,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MyPlayerAccentGreen,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(dateText, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(item.message, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        if (item.actionUrl.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "${item.buttonText} →",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MyPlayerAccentGreen,
                                modifier = Modifier.clickable {
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.actionUrl)).apply {
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        context.startActivity(intent)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(90.dp)) }
    }
}

@Composable
fun MochyRemoteNotificationsCenterScreen(
    mochyState: MyPlayerUiStateHolder,
    onBack: () -> Unit
) = MyPlayerRemoteNotificationsCenterScreen(mochyState, onBack)

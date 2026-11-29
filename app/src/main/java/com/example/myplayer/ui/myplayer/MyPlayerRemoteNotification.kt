package com.example.myplayer.ui.myplayer

import android.content.Context
import android.content.Intent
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
    private const val FIRESTORE_PROJECT_ID = "myplayer-660ee"
    private const val FIRESTORE_RUN_QUERY_URL =
        "https://firestore.googleapis.com/v1/projects/$FIRESTORE_PROJECT_ID/databases/(default)/documents:runQuery"
    private const val FIRESTORE_RUN_QUERY_BODY =
        """{"structuredQuery":{"from":[{"collectionId":"notifications"}],"orderBy":[{"field":{"fieldPath":"createdAtMs"},"direction":"DESCENDING"}],"limit":30}}"""
    private const val FIRESTORE_NOTIFS_FALLBACK_URL =
        "https://firestore.googleapis.com/v1/projects/$FIRESTORE_PROJECT_ID/databases/(default)/documents/notifications?pageSize=100"
    private const val PREFS_NAME = "mochy_remote_notifs_prefs"
    private const val KEY_POSTED_SYS_IDS = "posted_sys_notif_ids"
    private const val KEY_SHOWN_POPUP_IDS = "shown_popup_notif_ids"
    private const val KEY_READ_IDS = "read_notif_ids"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefsLock = Any()
    @Volatile private var appContext: Context? = null
    @Volatile private var pollingStarted = false
    @Volatile private var trayIcon: TrayIcon? = null

    var enabled by mutableStateOf(true)
    var highlightDonateSection by mutableStateOf(false)
    var pendingNavigateToSettings by mutableStateOf(false)
    var activeRemotePopup by mutableStateOf<MyPlayerRemoteNotification?>(null)
    var notificationHistory by mutableStateOf<List<MyPlayerRemoteNotification>>(emptyList())
    var unreadCount by mutableIntStateOf(0)
    var lastCheckStatus by mutableStateOf("Connected to myplayer-660ee")

    fun startAutoPolling(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (pollingStarted) return
        pollingStarted = true

        scope.launch {
            while (true) {
                if (enabled) {
                    fetchNotificationsNow(appCtx, isManualCheck = false)
                }
                delay(25_000L) // Poll every 25 seconds for live updates from admin.html
            }
        }
    }

    fun checkNowFromUi(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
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

    private fun parseNotificationDoc(docObj: JSONObject, fallbackIndex: Int): MyPlayerRemoteNotification? {
        val fullName = docObj.optString("name", "")
        val docId = fullName.substringAfterLast("/").ifBlank { "notif_$fallbackIndex" }
        val fields = docObj.optJSONObject("fields") ?: return null

        val title = fields.optJSONObject("title")?.optString("stringValue", "").orEmpty()
        val message = fields.optJSONObject("message")?.optString("stringValue", "").orEmpty()
        if (title.isBlank() && message.isBlank()) return null

        val category = fields.optJSONObject("category")?.optString("stringValue", "UPDATE 🚀") ?: "UPDATE 🚀"
        val buttonText = fields.optJSONObject("buttonText")?.optString("stringValue", "Check It Out 🔥") ?: "Check It Out 🔥"
        val actionUrl = fields.optJSONObject("actionUrl")?.optString("stringValue", "").orEmpty()
        val showSys = fields.optJSONObject("showSystemNotification")?.optBoolean("booleanValue", true) ?: true
        val showPopup = fields.optJSONObject("showInAppPopup")?.optBoolean("booleanValue", true) ?: true
        val createdMs = fields.optJSONObject("createdAtMs")?.optString("integerValue")?.toLongOrNull()
            ?: fields.optJSONObject("createdAtMs")?.optDouble("doubleValue")?.toLong()
            ?: System.currentTimeMillis()

        return MyPlayerRemoteNotification(
            id = docId,
            title = title,
            message = message,
            category = category,
            buttonText = buttonText,
            actionUrl = actionUrl,
            showSystemNotification = showSys,
            showInAppPopup = showPopup,
            createdAtMs = createdMs
        )
    }

    private fun readIdSet(context: Context, key: String): MutableSet<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
    }

    private fun addIdsToPrefsSet(context: Context, key: String, ids: Collection<String>): Set<String> {
        if (ids.isEmpty()) return readIdSet(context, key)
        synchronized(prefsLock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val updated = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
            updated.addAll(ids)
            prefs.edit().putStringSet(key, updated).apply()
            return updated
        }
    }

    private fun fetchViaRunQuery(): List<MyPlayerRemoteNotification> {
        val conn = (URL(FIRESTORE_RUN_QUERY_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            conn.outputStream.use { it.write(FIRESTORE_RUN_QUERY_BODY.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("runQuery HTTP $code")
            }
            val bodyText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val entries = JSONArray(bodyText)
            val parsedList = mutableListOf<MyPlayerRemoteNotification>()
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val docObj = entry.optJSONObject("document") ?: continue
                parseNotificationDoc(docObj, i)?.let(parsedList::add)
            }
            return parsedList
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchNotificationsNow(context: Context, isManualCheck: Boolean = false) {
        val appCtx = context.applicationContext
        appContext = appCtx
        try {
            val parsedList: List<MyPlayerRemoteNotification> = try {
                fetchViaRunQuery()
            } catch (_: Throwable) {
                val conn = (URL(FIRESTORE_NOTIFS_FALLBACK_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        withContext(Dispatchers.Main) {
                            lastCheckStatus = "Sync status: HTTP $code"
                        }
                        return
                    }
                    val bodyText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val root = JSONObject(bodyText)
                    val docs = root.optJSONArray("documents")
                    val fallbackList = mutableListOf<MyPlayerRemoteNotification>()
                    if (docs != null) {
                        for (i in 0 until docs.length()) {
                            val docObj = docs.optJSONObject(i) ?: continue
                            parseNotificationDoc(docObj, i)?.let(fallbackList::add)
                        }
                    }
                    fallbackList
                } finally {
                    conn.disconnect()
                }
            }

            val sorted = parsedList.sortedByDescending { it.createdAtMs }
            val (postedSysIds, shownPopupIds, readIds) = synchronized(prefsLock) {
                Triple(
                    readIdSet(appCtx, KEY_POSTED_SYS_IDS),
                    readIdSet(appCtx, KEY_SHOWN_POPUP_IDS),
                    readIdSet(appCtx, KEY_READ_IDS)
                )
            }

            val computedUnreadCount = sorted.count { it.id !in readIds }
            val newestUnshownPopup = sorted.firstOrNull { it.showInAppPopup && it.id !in shownPopupIds }
            val newestUnpostedSys = sorted.firstOrNull { it.showSystemNotification && it.id !in postedSysIds }

            if (newestUnpostedSys != null) {
                scope.launch {
                    if (showWindowsSystemTrayNotification(newestUnpostedSys)) {
                        addIdsToPrefsSet(appCtx, KEY_POSTED_SYS_IDS, listOf(newestUnpostedSys.id))
                    }
                }
            }

            withContext(Dispatchers.Main) {
                notificationHistory = sorted
                unreadCount = computedUnreadCount
                val timeStr = SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date())
                lastCheckStatus = "Synced $timeStr • ${sorted.size} notification(s)"

                if (newestUnshownPopup != null && activeRemotePopup == null) {
                    activeRemotePopup = newestUnshownPopup
                } else if (isManualCheck && sorted.isNotEmpty()) {
                    activeRemotePopup = sorted.first()
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                lastCheckStatus = "Offline / waiting for connection"
            }
        }
    }

    fun dismissActivePopup(context: Context? = appContext) {
        val current = activeRemotePopup
        activeRemotePopup = null
        val targetCtx = context?.applicationContext ?: appContext ?: return
        if (current != null) {
            val readIds = synchronized(prefsLock) {
                addIdsToPrefsSet(targetCtx, KEY_SHOWN_POPUP_IDS, listOf(current.id))
                addIdsToPrefsSet(targetCtx, KEY_READ_IDS, listOf(current.id))
            }
            unreadCount = notificationHistory.count { it.id !in readIds }
        }
    }

    fun markAllAsRead(context: Context) {
        val targetCtx = context.applicationContext
        appContext = targetCtx
        val ids = notificationHistory.map { it.id }
        if (ids.isNotEmpty()) {
            addIdsToPrefsSet(targetCtx, KEY_READ_IDS, ids)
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
                .shadow(24.dp, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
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
                    shape = RoundedCornerShape(99.dp),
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
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MyPlayerAccentGreen,
                        contentColor = Color.Black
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

    LaunchedEffect(history) {
        if (history.isNotEmpty()) {
            MyPlayerRemoteNotificationManager.markAllAsRead(context)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 16.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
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
            Text(
                text = "Connected to https://myplayer-660ee.web.app • ${MyPlayerRemoteNotificationManager.lastCheckStatus}",
                fontSize = 12.sp,
                color = MyPlayerAccentGreen
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                "Fetch live updates, music drops & announcements from myplayer-660ee.web.app",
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
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MyPlayerAccentGreen,
                            contentColor = Color.Black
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
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                            text = "Push a notification from https://myplayer-660ee.web.app/admin.html and it will appear here and in your Windows system tray automatically!",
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
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                shape = RoundedCornerShape(99.dp),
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
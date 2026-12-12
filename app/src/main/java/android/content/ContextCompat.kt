package android.content

import android.net.Uri
import java.io.File
import java.util.prefs.Preferences

interface SharedPreferences {
    fun getString(key: String, defValue: String?): String?
    fun getStringSet(key: String, defValues: Set<String>?): Set<String>?
    fun getInt(key: String, defValue: Int): Int
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun getLong(key: String, defValue: Long): Long
    fun getFloat(key: String, defValue: Float): Float
    fun contains(key: String): Boolean
    fun edit(): Editor

    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putStringSet(key: String, values: Set<String>?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun putLong(key: String, value: Long): Editor
        fun putFloat(key: String, value: Float): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun apply()
        fun commit(): Boolean
    }
}

class DesktopSharedPreferences(private val name: String) : SharedPreferences {
    private val dir = DesktopDataPaths.prefsDir
    private val file = File(dir, "$name.properties")
    private val backupFile = File(dir, "$name.properties.bak")
    private val data = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val writeLock = Any()

    companion object {
        // Critical user-state keys mirrored to HKCU Java Preferences so an installer
        // update or crash can NEVER reset onboarding, user identity, or tour state.
        private val CRITICAL_MIRROR_KEYS = setOf(
            "onboarding_done",
            "feature_tour_done",
            "taste_onboarding_done",
            "username",
            "profile_id",
            "joined_date",
            "dual_ui_tour_done"
        )
    }

    init {
        val loadedPrimary = loadFromFile(file)
        if (!loadedPrimary) {
            val loadedBackup = loadFromFile(backupFile)
            if (loadedBackup) {
                persist()
            } else {
                // Fallback to legacy ~/.myplayer/prefs if present
                val legacyFile = DesktopDataPaths.legacyDotRoot?.let { File(it, "prefs/$name.properties") }
                if (legacyFile != null && loadFromFile(legacyFile)) {
                    persist()
                }
            }
        }
        // Merge any missing critical keys from HKCU registry mirror (never overwrites existing file values)
        try {
            val regNode = Preferences.userRoot().node("myplayer/$name")
            val keys = regNode.keys()
            if (keys != null && keys.isNotEmpty()) {
                var recoveredAny = false
                for (k in keys) {
                    if (!data.containsKey(k)) {
                        val v = regNode.get(k, null)
                        if (v != null) {
                            data[k] = v
                            recoveredAny = true
                        }
                    }
                }
                if (recoveredAny) persist()
            }
        } catch (_: Exception) {}
    }

    private fun loadFromFile(target: File): Boolean {
        if (!target.exists() || target.length() <= 0L) return false
        return try {
            val props = java.util.Properties()
            target.bufferedReader(Charsets.UTF_8).use { reader ->
                props.load(reader)
            }
            if (props.isEmpty) return false
            props.forEach { (k, v) -> data[k.toString()] = v.toString() }
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun getString(key: String, defValue: String?): String? = data[key] ?: defValue
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? {
        val raw = data[key] ?: return defValues
        return try {
            val arr = org.json.JSONArray(raw)
            val set = mutableSetOf<String>()
            for (i in 0 until arr.length()) set.add(arr.getString(i))
            set
        } catch (_: Exception) {
            raw.split(";;;").filter { it.isNotBlank() }.toSet().ifEmpty { defValues }
        }
    }
    override fun getInt(key: String, defValue: Int): Int = data[key]?.toIntOrNull() ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = data[key]?.toBooleanStrictOrNull() ?: defValue
    override fun getLong(key: String, defValue: Long): Long = data[key]?.toLongOrNull() ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = data[key]?.toFloatOrNull() ?: defValue
    override fun contains(key: String): Boolean = data.containsKey(key)

    override fun edit(): SharedPreferences.Editor = EditorImpl(this)

    private fun persist() {
        synchronized(writeLock) {
            try {
                dir.mkdirs()
                val props = java.util.Properties()
                data.forEach { (k, v) -> props[k] = v }
                val tmp = File(dir, "$name.properties.tmp")
                java.io.FileOutputStream(tmp).use { fos ->
                    val writer = java.io.OutputStreamWriter(fos, Charsets.UTF_8).buffered()
                    props.store(writer, null)
                    writer.flush()
                    runCatching { fos.fd.sync() }
                }
                // Keep a rolling .bak of the last known-good file before atomic replacement
                if (file.exists() && file.length() > 0L) {
                    runCatching {
                        java.nio.file.Files.copy(
                            file.toPath(),
                            backupFile.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING
                        )
                    }
                }
                // Atomic replace on Windows (File.renameTo fails on Windows when target exists!)
                try {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: Exception) {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                    )
                }
                // Mirror critical onboarding/profile flags to HKCU Java Preferences
                runCatching {
                    val regNode = Preferences.userRoot().node("myplayer/$name")
                    var touched = false
                    for (k in CRITICAL_MIRROR_KEYS) {
                        val v = data[k]
                        if (v != null) {
                            regNode.put(k, v)
                            touched = true
                        }
                    }
                    if (touched) regNode.flush()
                }
            } catch (_: Exception) {}
        }
    }

    private class EditorImpl(private val parent: DesktopSharedPreferences) : SharedPreferences.Editor {
        private val actions = mutableListOf<() -> Unit>()

        override fun putString(key: String, value: String?): SharedPreferences.Editor {
            actions.add { if (value != null) parent.data[key] = value else parent.data.remove(key) }
            return this
        }
        override fun putStringSet(key: String, values: Set<String>?): SharedPreferences.Editor {
            actions.add {
                if (values != null) {
                    val arr = org.json.JSONArray()
                    values.forEach { arr.put(it) }
                    parent.data[key] = arr.toString()
                } else {
                    parent.data.remove(key)
                }
            }
            return this
        }
        override fun putInt(key: String, value: Int): SharedPreferences.Editor {
            actions.add { parent.data[key] = value.toString() }
            return this
        }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor {
            actions.add { parent.data[key] = value.toString() }
            return this
        }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor {
            actions.add { parent.data[key] = value.toString() }
            return this
        }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor {
            actions.add { parent.data[key] = value.toString() }
            return this
        }
        override fun remove(key: String): SharedPreferences.Editor {
            actions.add { parent.data.remove(key) }
            return this
        }
        override fun clear(): SharedPreferences.Editor {
            actions.add { parent.data.clear() }
            return this
        }
        override fun apply() {
            actions.forEach { it() }
            actions.clear()
            parent.persist()
        }
        override fun commit(): Boolean {
            apply()
            return true
        }
    }
}

class ContentResolver {
    fun openInputStream(uri: Uri): java.io.InputStream? {
        val path = uri.path ?: uri.toString()
        val file = File(path)
        return if (file.exists()) file.inputStream() else null
    }

    fun openOutputStream(uri: Uri): java.io.OutputStream? {
        val path = uri.path ?: uri.toString()
        val file = File(path)
        file.parentFile?.mkdirs()
        return file.outputStream()
    }

    fun openFileDescriptor(uri: Uri, mode: String): android.os.ParcelFileDescriptor? {
        val path = uri.path ?: uri.toString()
        val file = File(path)
        return if (file.exists()) android.os.ParcelFileDescriptor(file) else null
    }

    fun openAssetFileDescriptor(uri: Uri, mode: String): android.content.res.AssetFileDescriptor? {
        val path = uri.path ?: uri.toString()
        val file = File(path)
        return if (file.exists()) android.content.res.AssetFileDescriptor(file) else null
    }

    fun loadThumbnail(uri: Uri, size: Any?, signal: Any?): Any? = null
}

class ClipboardManager {
    fun setPrimaryClip(clip: ClipData) {
        val stringSelection = java.awt.datatransfer.StringSelection(clip.text.toString())
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(stringSelection, null)
    }
}

class ClipData(val text: CharSequence) {
    companion object {
        fun newPlainText(label: CharSequence, text: CharSequence): ClipData = ClipData(text)
    }
}

open class Context {
    open val applicationContext: Context get() = this
    open val packageName: String = "com.example.myplayer"
    open val packageManager: android.content.pm.PackageManager = android.content.pm.PackageManager()
    open val applicationInfo: android.content.pm.ApplicationInfo = android.content.pm.ApplicationInfo()
    open val contentResolver: ContentResolver = ContentResolver()
    open val resources: Any get() = this

    open val filesDir: File by lazy { DesktopDataPaths.filesDir }

    open val cacheDir: File by lazy { DesktopDataPaths.cacheDir }

    open fun getExternalFilesDir(type: String?): File {
        return DesktopDataPaths.externalFilesDir(type)
    }

    open fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        return sharedPrefsCache.computeIfAbsent(name) { DesktopSharedPreferences(it) }
    }

    open fun getSystemService(name: String): Any? {
        return when (name) {
            TELEPHONY_SERVICE -> android.telephony.TelephonyManager()
            SENSOR_SERVICE -> android.hardware.SensorManager()
            CONNECTIVITY_SERVICE -> android.net.ConnectivityManager()
            NOTIFICATION_SERVICE -> android.app.NotificationManager()
            CLIPBOARD_SERVICE -> ClipboardManager()
            POWER_SERVICE -> android.os.PowerManager()
            WIFI_SERVICE -> android.net.wifi.WifiManager()
            NSD_SERVICE -> android.net.nsd.NsdManager()
            AUDIO_SERVICE -> android.media.AudioManager()
            else -> null
        }
    }

    open fun checkPermission(permission: String, pid: Int, uid: Int): Int = 0
    open fun startService(intent: Intent?): Any? = null
    open fun stopService(intent: Intent?): Boolean = true

    /**
     * FIXED FOR WINDOWS DESKTOP:
     * Supports `http://`, `https://`, AND `mailto:` URIs via `java.awt.Desktop`
     * (and rethrows on `mailto:` failure so callers like `SettingsScreen.sendEmail`
     * fall back to copying the developer email to the Windows clipboard).
     */
    open fun startActivity(intent: Intent?) {
        val uri = intent?.data ?: return
        val str = uri.toString().trim()
        when {
            str.startsWith("http://", ignoreCase = true) || str.startsWith("https://", ignoreCase = true) -> {
                try {
                    java.awt.Desktop.getDesktop().browse(java.net.URI(str))
                } catch (e: Exception) {
                    println("Cannot open URL on desktop: ${e.message}")
                }
            }
            str.startsWith("mailto:", ignoreCase = true) -> {
                java.awt.Desktop.getDesktop().mail(java.net.URI(str.replace(" ", "%20")))
            }
        }
    }

    companion object {
        const val MODE_PRIVATE = 0
        const val POWER_SERVICE = "power"
        const val WIFI_SERVICE = "wifi"
        const val NSD_SERVICE = "servicediscovery"
        const val AUDIO_SERVICE = "audio"
        const val CLIPBOARD_SERVICE = "clipboard"
        const val TELEPHONY_SERVICE = "phone"
        const val SENSOR_SERVICE = "sensor"
        const val CONNECTIVITY_SERVICE = "connectivity"
        const val NOTIFICATION_SERVICE = "notification"

        private val sharedPrefsCache = java.util.concurrent.ConcurrentHashMap<String, DesktopSharedPreferences>()
        val DEFAULT = Context()
    }
}

class ComponentName(val pkg: String, val cls: String) {
    constructor(context: Context, cls: Class<*>) : this(context.packageName, cls.name)
}

class Intent(var action: String? = null, var data: Uri? = null) {
    constructor(context: Context, cls: Class<*>) : this(cls.name, null)

    private val extras = mutableMapOf<String, Any?>()

    fun putExtra(name: String, value: String?): Intent { extras[name] = value; return this }
    fun putExtra(name: String, value: Int): Intent { extras[name] = value; return this }
    fun putExtra(name: String, value: Boolean): Intent { extras[name] = value; return this }
    fun putExtra(name: String, value: Long): Intent { extras[name] = value; return this }
    fun putExtra(name: String, value: Array<String>?): Intent { extras[name] = value; return this }
    fun putExtra(name: String, value: java.io.Serializable?): Intent { extras[name] = value; return this }

    fun getStringExtra(name: String): String? = extras[name] as? String
    fun getIntExtra(name: String, default: Int): Int = (extras[name] as? Int) ?: default
    fun getBooleanExtra(name: String, default: Boolean): Boolean = (extras[name] as? Boolean) ?: default
    fun getLongExtra(name: String, default: Long): Long = (extras[name] as? Long) ?: default

    fun addFlags(flags: Int): Intent { this.flags = flags; return this }

    var flags: Int = 0

    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_MAIN = "android.intent.action.MAIN"
        const val ACTION_SENDTO = "android.intent.action.SENDTO"
        const val EXTRA_EMAIL = "android.intent.extra.EMAIL"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_ACTIVITY_CLEAR_TOP = 0x04000000

        @JvmStatic
        fun createChooser(target: Intent, title: CharSequence?): Intent = target
    }
}

object Environment {
    const val DIRECTORY_MUSIC = "Music"
    const val DIRECTORY_DOWNLOADS = "Download"
}

open class ContextWrapper(base: Context? = null) : Context()
package android.content

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single authoritative persistent data root for MyPlayer on Windows Desktop.
 *
 * Mirrors Android's `/data/data/<package>` persistence guarantee:
 * - ALL user data (SQLite DB, SharedPreferences, DataStore, downloaded music,
 *   artwork, lyrics, AI stems, cache) lives inside `%APPDATA%\MyPlayer`, completely
 *   isolated from the app installation directory (`INSTALLDIR`), so reinstalling,
 *   rebuilding, or upgrading MyPlayer ONLY replaces app binaries and NEVER wipes
 *   user data.
 * - Tiny config files (`prefs/`, `datastore/`) are migrated fast (< 5 ms) on first run;
 *   large media/model directories (`files/`) are migrated asynchronously in a background
 *   daemon thread so app startup is ALWAYS instant and never blocks the UI window.
 */
object DesktopDataPaths {

    private val fastMigrationDone = AtomicBoolean(false)
    private val bgFilesMigrationStarted = AtomicBoolean(false)

    /**
     * Canonical per-user Windows data directory: `%APPDATA%\MyPlayer`
     * (with safe fallbacks to `%USERPROFILE%\AppData\Roaming\MyPlayer` or `user.home\.myplayer`).
     */
    val dataRoot: File by lazy {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val userProfile = System.getenv("USERPROFILE")?.takeIf { it.isNotBlank() }
        val userHome = System.getProperty("user.home")?.takeIf { it.isNotBlank() }

        val root = when {
            appData != null -> File(appData, "MyPlayer")
            userProfile != null -> File(userProfile, "AppData${File.separator}Roaming${File.separator}MyPlayer")
            userHome != null -> File(userHome, ".myplayer")
            else -> File(".myplayer")
        }
        runCatching { root.mkdirs() }
        runCatching { migrateFastConfigIfNeeded(root) }
        runCatching { startAsyncFilesMigrationIfNeeded(root) }
        root
    }

    /** Legacy directory used by earlier Windows builds (`%USERPROFILE%\.myplayer`). */
    val legacyDotRoot: File? by lazy {
        val home = System.getenv("USERPROFILE")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("user.home")?.takeIf { it.isNotBlank() }
            ?: return@lazy null
        val dir = File(home, ".myplayer")
        if (dir.exists() && dir.isDirectory) dir else null
    }

    val prefsDir: File by lazy { File(dataRoot, "prefs").apply { mkdirs() } }
    val datastoreDir: File by lazy { File(dataRoot, "datastore").apply { mkdirs() } }
    val filesDir: File by lazy { File(dataRoot, "files").apply { mkdirs() } }
    val cacheDir: File by lazy { File(dataRoot, "cache").apply { mkdirs() } }
    val databaseFile: File by lazy { File(dataRoot, "myplayer.db") }

    fun externalFilesDir(type: String?): File {
        val dir = if (type.isNullOrBlank()) filesDir else File(filesDir, type)
        dir.mkdirs()
        return dir
    }

    private fun isSameDir(a: File, b: File): Boolean {
        return try {
            a.canonicalFile == b.canonicalFile
        } catch (_: Exception) {
            a.absolutePath.equals(b.absolutePath, ignoreCase = true)
        }
    }

    /**
     * Fast, non-blocking (< 5 ms) migration of tiny config files (`prefs`, `datastore`,
     * and `myplayer.db` if not yet present in [targetRoot]). Never touches large media files.
     */
    private fun migrateFastConfigIfNeeded(targetRoot: File) {
        if (!fastMigrationDone.compareAndSet(false, true)) return
        val legacy = legacyDotRoot ?: return
        if (isSameDir(legacy, targetRoot)) return

        for (sub in listOf("prefs", "datastore")) {
            val srcSub = File(legacy, sub)
            if (srcSub.exists() && srcSub.isDirectory) {
                copyMissingRecursive(srcSub, File(targetRoot, sub))
            }
        }

        val legacyDb = File(legacy, "myplayer.db")
        val targetDb = File(targetRoot, "myplayer.db")
        if (legacyDb.exists() && legacyDb.length() > 0L && (!targetDb.exists() || targetDb.length() == 0L)) {
            runCatching {
                Files.copy(legacyDb.toPath(), targetDb.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            listOf("myplayer.db-wal", "myplayer.db-shm").forEach { companion ->
                val srcComp = File(legacy, companion)
                val dstComp = File(targetRoot, companion)
                if (srcComp.exists() && !dstComp.exists()) {
                    runCatching {
                        Files.copy(srcComp.toPath(), dstComp.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
    }

    /**
     * Migrates larger media/artwork/lyrics/stem files from legacy `~/.myplayer/files`
     * in a background daemon thread so the app window opens instantaneously.
     */
    private fun startAsyncFilesMigrationIfNeeded(targetRoot: File) {
        if (!bgFilesMigrationStarted.compareAndSet(false, true)) return
        val marker = File(targetRoot, ".legacy_files_migrated_v1")
        if (marker.exists()) return
        val legacy = legacyDotRoot ?: return
        if (isSameDir(legacy, targetRoot)) return
        val srcFiles = File(legacy, "files")
        if (!srcFiles.exists() || !srcFiles.isDirectory) {
            runCatching { marker.createNewFile() }
            return
        }
        Thread({
            runCatching {
                copyMissingRecursive(srcFiles, File(targetRoot, "files"))
                marker.createNewFile()
            }
        }, "MyPlayer-LegacyFilesMigration").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    private fun copyMissingRecursive(srcDir: File, dstDir: File) {
        if (!dstDir.exists()) dstDir.mkdirs()
        val children = srcDir.listFiles() ?: return
        for (child in children) {
            val dst = File(dstDir, child.name)
            if (child.isDirectory) {
                copyMissingRecursive(child, dst)
            } else if (child.isFile && child.length() > 0L) {
                if (!dst.exists() || dst.length() == 0L) {
                    runCatching {
                        Files.copy(child.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
    }
}

package com.example.myplayer.data.update

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed interface InAppDownloadState {
    object Idle : InAppDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val versionName: String
    ) : InAppDownloadState
    data class ReadyToInstall(
        val installerFile: File,
        val versionName: String
    ) : InAppDownloadState
    data class Installing(
        val versionName: String,
        val message: String = "Installing update silently… MyPlayer will reopen automatically."
    ) : InAppDownloadState
    data class ScheduledOnExit(
        val installerFile: File,
        val versionName: String
    ) : InAppDownloadState
    data class Error(val message: String) : InAppDownloadState
}

/**
 * Windows Desktop Automatic Updater & Native Silent MSI/EXE Installer Manager
 * (modeled after FilmCraft's `craft_update` + Windows MSI install policy).
 *
 * - Automatically detects, downloads, and verifies the latest `.msi` / `.exe` / `.zip` release.
 * - Logs the download event to the MyPlayer website's Firestore (`myplayer-660ee`) via [InAppDownloadTracker].
 * - Supports three seamless install modes:
 *   1. **Automatic Silent Install & Auto-Reopen** (`installSilentlyAndRelaunch`): exits cleanly, runs
 *      silent in-place MSI/EXE upgrade preserving install folder & scope, and automatically reopens MyPlayer.
 *   2. **Install on Exit** (`schedulePendingUpdateOnExit` + `runPendingUpdateIfScheduled`): like FilmCraft's
 *      `on_exit` pending update — installs automatically when the user closes MyPlayer.
 *   3. **Interactive Installer Fallback** (`launchInteractiveInstaller`): opens the native Setup wizard.
 */
@Singleton
class InAppUpdateManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    companion object {
        private const val PREFS_NAME = "myplayer_auto_update_prefs"
        private const val KEY_AUTO_UPDATE_ENABLED = "auto_update_enabled"
        private const val KEY_AUTO_INSTALL_ON_DOWNLOAD = "auto_install_on_download"

        fun formatBytes(bytes: Long): String = when {
            bytes <= 0L -> "Official Installer"
            bytes >= 1_000_000L -> String.format("%.1f MB", bytes / (1024f * 1024f))
            else -> String.format("%.0f KB", bytes / 1024f)
        }
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * When true (default), detecting a new release automatically downloads and prepares
     * the Windows silent installer + auto-relaunch flow.
     */
    var autoUpdateEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_UPDATE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_UPDATE_ENABLED, value).apply()
        }

    /**
     * When true (default), finishing a download automatically runs the silent installer
     * and reopens MyPlayer without requiring manual wizard clicks.
     */
    var autoInstallOnDownload: Boolean
        get() = prefs.getBoolean(KEY_AUTO_INSTALL_ON_DOWNLOAD, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_INSTALL_ON_DOWNLOAD, value).apply()
        }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeDownloadJob: Job? = null

    private val _downloadState = MutableStateFlow<InAppDownloadState>(InAppDownloadState.Idle)
    val downloadState: StateFlow<InAppDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var pendingExitInstaller: Pair<File, String>? = null

    @Volatile
    private var pendingExitTriggered: Boolean = false

    /**
     * Optional app-exit hook wired from `Main.kt` so silent auto-updates can cleanly
     * close the window, run `AppContainer.cleanup()`, and let the detached updater upgrade & reopen.
     */
    @Volatile
    var onRequestAppExit: (() -> Unit)? = null

    init {
        autoCleanOldInstallers()
    }

    fun getUpdatesDir(): File {
        val userHome = System.getProperty("user.home").orEmpty()
        val downloadsDir = File(userHome, "Downloads")
        val base = if (downloadsDir.exists() && downloadsDir.canWrite()) {
            File(downloadsDir, "MyPlayer_Updates")
        } else {
            File(context.filesDir, "myplayer_updates")
        }
        return base.apply { if (!exists()) mkdirs() }
    }

    fun installerFileFor(update: UpdateInfo): File {
        val safeVer = update.tagName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val rawName = update.apkName?.takeIf {
            it.endsWith(".msi", true) || it.endsWith(".exe", true)
        } ?: "MyPlayer-$safeVer.msi"
        val vc = update.versionCode
        val finalName = if (vc != null && !rawName.contains(vc.toString())) {
            val dotIdx = rawName.lastIndexOf('.')
            if (dotIdx > 0) {
                "${rawName.substring(0, dotIdx)}-b$vc${rawName.substring(dotIdx)}"
            } else {
                "$rawName-b$vc"
            }
        } else {
            rawName
        }
        return File(getUpdatesDir(), finalName)
    }

    fun isDownloaded(update: UpdateInfo): Boolean {
        val target = installerFileFor(update)
        if (!target.exists() || target.length() <= 500_000L) return false
        if (update.apkSizeBytes > 0L && target.length() != update.apkSizeBytes) return false
        return WindowsInstallHelper.verifyInstallerIntegrity(target).isSuccess
    }

    fun syncExistingDownloadState(update: UpdateInfo) {
        if (activeDownloadJob?.isActive == true) return
        if (_downloadState.value is InAppDownloadState.Installing ||
            _downloadState.value is InAppDownloadState.ScheduledOnExit
        ) return
        if (isDownloaded(update)) {
            _downloadState.value = InAppDownloadState.ReadyToInstall(
                installerFile = installerFileFor(update),
                versionName = update.versionName
            )
        } else {
            _downloadState.value = InAppDownloadState.Idle
        }
    }

    /**
     * FilmCraft-style Silent Auto-Install & Auto-Reopen:
     * Validates the downloaded MSI/EXE, spawns the detached silent Windows installer helper,
     * and cleanly exits MyPlayer so the upgrade finishes in ~3s and automatically reopens MyPlayer.
     */
    fun installSilentlyAndRelaunch(
        installerFile: File,
        versionName: String = "",
        relaunchAfterInstall: Boolean = true
    ): Boolean {
        if (!installerFile.exists()) {
            _downloadState.value = InAppDownloadState.Error("Installer file not found. Click to download again.")
            return false
        }

        _downloadState.value = InAppDownloadState.Installing(
            versionName = versionName,
            message = "Installing $versionName silently… MyPlayer will reopen automatically."
        )

        val result = WindowsInstallHelper.scheduleSilentInstallAndRelaunch(
            installerFile = installerFile,
            versionName = versionName,
            relaunchAfterInstall = relaunchAfterInstall
        )

        return result.fold(
            onSuccess = {
                pendingExitInstaller = null
                pendingExitTriggered = true
                // Give the UI one brief moment to render the "Installing…" state, then exit cleanly
                scope.launch {
                    delay(450L)
                    withContext(Dispatchers.Main) {
                        val exitHook = onRequestAppExit
                        if (exitHook != null) {
                            exitHook.invoke()
                        } else {
                            kotlin.system.exitProcess(0)
                        }
                    }
                }
                true
            },
            onFailure = { err ->
                _downloadState.value = InAppDownloadState.Error(
                    "Automatic silent install could not start (${err.message ?: "error"}). Try 'Manual Setup' below."
                )
                false
            }
        )
    }

    /**
     * FilmCraft-style `start_pending_update` on exit:
     * Schedules the verified installer to run silently as soon as the user closes MyPlayer.
     */
    fun schedulePendingUpdateOnExit(installerFile: File, versionName: String) {
        if (!installerFile.exists()) {
            _downloadState.value = InAppDownloadState.Error("Installer file not found.")
            return
        }
        pendingExitInstaller = installerFile to versionName
        pendingExitTriggered = false
        _downloadState.value = InAppDownloadState.ScheduledOnExit(installerFile, versionName)
    }

    /**
     * Called from `Main.kt` inside `Window(onCloseRequest = ...)` (exact mirror of FilmCraft's
     * `updates_ui::exiting()`). Runs at most once per scheduled update.
     */
    fun runPendingUpdateIfScheduled() {
        if (pendingExitTriggered) return
        val pending = pendingExitInstaller ?: return
        pendingExitTriggered = true
        pendingExitInstaller = null
        WindowsInstallHelper.scheduleSilentInstallAndRelaunch(
            installerFile = pending.first,
            versionName = pending.second,
            relaunchAfterInstall = false
        )
    }

    /**
     * Backward-compatible entry point: uses automatic silent install + auto-reopen by default.
     */
    fun launchInstaller(installerFile: File, versionName: String = ""): Boolean {
        return installSilentlyAndRelaunch(
            installerFile = installerFile,
            versionName = versionName,
            relaunchAfterInstall = true
        )
    }

    /**
     * Launches the interactive native Windows `.msi` or `.exe` Setup wizard as a manual fallback.
     */
    fun launchInteractiveInstaller(installerFile: File, versionName: String = ""): Boolean {
        if (!installerFile.exists()) {
            _downloadState.value = InAppDownloadState.Error("Installer file not found. Click to download again.")
            return false
        }
        return try {
            val lower = installerFile.name.lowercase()
            when {
                lower.endsWith(".msi") -> {
                    ProcessBuilder("msiexec", "/i", installerFile.absolutePath, "LAUNCH_APP_AFTER_INSTALL=1").start()
                }
                lower.endsWith(".exe") -> {
                    ProcessBuilder(installerFile.absolutePath).start()
                }
                Desktop.isDesktopSupported() -> {
                    Desktop.getDesktop().open(installerFile)
                }
                else -> {
                    ProcessBuilder("cmd", "/c", "start", "", installerFile.absolutePath).start()
                }
            }
            _downloadState.value = InAppDownloadState.ReadyToInstall(installerFile, versionName)
            true
        } catch (e: Exception) {
            runCatching {
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(installerFile.parentFile)
            }
            _downloadState.value = InAppDownloadState.Error(
                "Could not auto-launch installer (${e.message ?: "error"}). Saved in ${installerFile.parentFile?.absolutePath}"
            )
            false
        }
    }

    fun startDownloadAndInstall(
        update: UpdateInfo,
        autoInstallOnFinish: Boolean = autoInstallOnDownload
    ) {
        if (activeDownloadJob?.isActive == true) return

        val downloadUrl = update.apkUrl?.takeIf { it.isNotBlank() }
        val targetFile = installerFileFor(update)

        if (isDownloaded(update)) {
            _downloadState.value = InAppDownloadState.ReadyToInstall(targetFile, update.versionName)
            if (autoInstallOnFinish) {
                installSilentlyAndRelaunch(targetFile, update.versionName, relaunchAfterInstall = true)
            }
            return
        }

        if (downloadUrl == null) {
            _downloadState.value = InAppDownloadState.Error(
                "No direct Windows installer (.msi/.exe) attached to this release. Use 'Open Website' instead."
            )
            return
        }

        // Sync download count with MyPlayer website (Firestore myplayer-660ee)
        InAppDownloadTracker.trackInAppUpdateDownload(
            context = context,
            okHttpClient = okHttpClient,
            update = update,
            assetName = update.apkName ?: targetFile.name,
            downloadUrl = downloadUrl
        )

        activeDownloadJob = scope.launch {
            val isZip = downloadUrl.endsWith(".zip", ignoreCase = true)
            val tempFile = File(getUpdatesDir(), if (isZip) "temp_update.zip" else "${targetFile.name}.part")
            try {
                if (tempFile.exists()) tempFile.delete()
                _downloadState.value = InAppDownloadState.Downloading(
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = update.apkSizeBytes,
                    versionName = update.versionName
                )

                val req = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "MyPlayer-Desktop-InAppUpdater")
                    .build()

                okHttpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Server returned HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    val totalBytes = update.apkSizeBytes.takeIf { it > 0L }
                        ?: body.contentLength().takeIf { it > 0L }
                        ?: -1L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var written = 0L
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                written += read
                                val progress = if (totalBytes > 0L) {
                                    (written.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                _downloadState.value = InAppDownloadState.Downloading(
                                    progress = progress,
                                    downloadedBytes = written,
                                    totalBytes = totalBytes,
                                    versionName = update.versionName
                                )
                            }
                            output.flush()
                        }
                    }
                }

                if (!isActive) return@launch

                if (isZip) {
                    var extracted = false
                    ZipInputStream(tempFile.inputStream()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory && (entry.name.endsWith(".msi", true) || entry.name.endsWith(".exe", true))) {
                                if (targetFile.exists()) targetFile.delete()
                                FileOutputStream(targetFile).use { fos -> zis.copyTo(fos) }
                                extracted = true
                                break
                            }
                            entry = zis.nextEntry
                        }
                    }
                    tempFile.delete()
                    if (!extracted) throw IllegalStateException("No .msi or .exe installer found inside archive.")
                } else {
                    if (targetFile.exists()) targetFile.delete()
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                }

                // Verify MSI/EXE header before installing
                WindowsInstallHelper.verifyInstallerIntegrity(targetFile).getOrThrow()

                withContext(Dispatchers.Main) {
                    _downloadState.value = InAppDownloadState.ReadyToInstall(targetFile, update.versionName)
                    if (autoInstallOnFinish) {
                        installSilentlyAndRelaunch(targetFile, update.versionName, relaunchAfterInstall = true)
                    }
                }
            } catch (_: CancellationException) {
                tempFile.delete()
                _downloadState.value = InAppDownloadState.Idle
            } catch (e: Exception) {
                tempFile.delete()
                _downloadState.value = InAppDownloadState.Error(
                    "Download failed: ${e.message ?: "Please check your internet connection and try again."}"
                )
            }
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _downloadState.value = InAppDownloadState.Idle
    }

    private fun autoCleanOldInstallers() {
        runCatching {
            val cutoff = System.currentTimeMillis() - 5L * 24L * 60L * 60L * 1000L
            getUpdatesDir().listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }
    }
}

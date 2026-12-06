package com.example.myplayer.data.update

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Detected Windows installation context for MyPlayer (FilmCraft-style dual-scope policy).
 *
 * - [isMachineScope] = true  -> installed under Program Files / HKLM (silent MSI passes `ALLUSERS=1`).
 * - [isMachineScope] = false -> installed per-user under %LOCALAPPDATA% / HKCU (zero-UAC silent update).
 */
data class WindowsInstallContext(
    val installDir: File?,
    val exePath: File?,
    val isMachineScope: Boolean
)

/**
 * Post-update status persisted by the detached updater helper and consumed on the next launch
 * (mirrors FilmCraft's `craft_update` `Status::Updated` / `Status::InstallFailed` flow).
 */
data class PostUpdateResult(
    val succeeded: Boolean,
    val versionName: String,
    val message: String,
    val timestampMs: Long
)

/**
 * FilmCraft-style Windows Self-Updater & Auto-Relaunch Engine for MyPlayer Desktop.
 *
 * Handles:
 * 1. Detecting existing install folder & scope (`HKCU` vs `HKLM` / `Program Files` / `jpackage.app-path`).
 * 2. Validating downloaded `.msi` / `.exe` binary headers (and optional SHA-256).
 * 3. Spawning a hidden, detached PowerShell helper script that:
 *    - Waits for the current MyPlayer process to exit cleanly (zero locked files),
 *    - Runs silent in-place upgrade (`msiexec /i ... /qn /norestart` preserving `INSTALLDIR` & `ALLUSERS`),
 *    - Records `update_result.json` so the next launch displays a confirmation or error notice,
 *    - Automatically reopens `MyPlayer.exe` as soon as installation finishes,
 *    - Self-cleans temporary helper scripts.
 */
object WindowsInstallHelper {

    private const val RESULT_FILE_NAME = "last_auto_update_result.json"

    private fun appDataDir(): File {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
            ?: System.getProperty("user.home").orEmpty()
        return File(appData, "MyPlayer").apply { if (!exists()) mkdirs() }
    }

    private fun resultFile(): File = File(appDataDir(), RESULT_FILE_NAME)

    /**
     * Checks whether the downloaded file has a valid Windows MSI (OLE Compound `D0 CF 11 E0`)
     * or Windows EXE (`MZ` / `4D 5A`) header so corrupt/HTML error pages are never executed.
     */
    fun verifyInstallerIntegrity(file: File, expectedSha256: String? = null): Result<Unit> {
        if (!file.exists() || !file.isFile) {
            return Result.failure(IllegalStateException("Installer file does not exist."))
        }
        if (file.length() < 256_000L) {
            return Result.failure(IllegalStateException("Installer file appears incomplete (${file.length()} bytes)."))
        }

        val header = ByteArray(4)
        val read = FileInputStream(file).use { it.read(header) }
        if (read < 4) {
            return Result.failure(IllegalStateException("Unable to read installer header."))
        }

        val lower = file.name.lowercase()
        when {
            lower.endsWith(".msi") -> {
                val isOle = (header[0] == 0xD0.toByte() &&
                    header[1] == 0xCF.toByte() &&
                    header[2] == 0x11.toByte() &&
                    header[3] == 0xE0.toByte())
                if (!isOle) {
                    return Result.failure(IllegalStateException("Downloaded file is not a valid Windows .msi package."))
                }
            }
            lower.endsWith(".exe") -> {
                val isMz = (header[0] == 0x4D.toByte() && header[1] == 0x5A.toByte())
                if (!isMz) {
                    return Result.failure(IllegalStateException("Downloaded file is not a valid Windows .exe installer."))
                }
            }
        }

        if (!expectedSha256.isNullOrBlank()) {
            val actual = computeSha256(file)
            if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                return Result.failure(
                    IllegalStateException("SHA-256 checksum mismatch. Expected $expectedSha256, got $actual.")
                )
            }
        }

        return Result.success(Unit)
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Detects the current installation directory, `MyPlayer.exe` path, and scope (`perUser` vs `perMachine`).
     */
    fun detectInstallContext(): WindowsInstallContext {
        val appPathProp = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }
        val exeFromProp = appPathProp?.let { File(it) }?.takeIf { it.exists() }
        val dirFromProp = exeFromProp?.parentFile

        val hkcuDir = queryRegistryValue("HKCU\\Software\\MyPlayer", "InstallDir")
            ?: queryRegistryValue("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\MyPlayer.exe", "Path")
        val hklmDir = queryRegistryValue("HKLM\\Software\\MyPlayer", "InstallDir")
            ?: queryRegistryValue("HKLM\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\MyPlayer.exe", "Path")

        val resolvedDir = dirFromProp
            ?: hkcuDir?.let { File(it) }?.takeIf { it.exists() }
            ?: hklmDir?.let { File(it) }?.takeIf { it.exists() }
            ?: listOfNotNull(
                System.getenv("LOCALAPPDATA")?.let { File(it, "MyPlayer") },
                System.getenv("LOCALAPPDATA")?.let { File(it, "Programs\\MyPlayer") },
                System.getenv("ProgramFiles")?.let { File(it, "MyPlayer") }
            ).firstOrNull { File(it, "MyPlayer.exe").exists() }

        val resolvedExe = exeFromProp
            ?: resolvedDir?.let { File(it, "MyPlayer.exe") }?.takeIf { it.exists() }

        val programFiles = System.getenv("ProgramFiles").orEmpty()
        val programFilesX86 = System.getenv("ProgramFiles(x86)").orEmpty()
        val dirPath = resolvedDir?.absolutePath.orEmpty()
        val isMachine = when {
            dirPath.isNotBlank() && programFiles.isNotBlank() && dirPath.startsWith(programFiles, ignoreCase = true) -> true
            dirPath.isNotBlank() && programFilesX86.isNotBlank() && dirPath.startsWith(programFilesX86, ignoreCase = true) -> true
            hkcuDir == null && hklmDir != null -> true
            else -> false
        }

        return WindowsInstallContext(
            installDir = resolvedDir,
            exePath = resolvedExe,
            isMachineScope = isMachine
        )
    }

    private fun queryRegistryValue(key: String, valueName: String): String? {
        if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) {
            return null
        }
        return runCatching {
            val proc = ProcessBuilder("reg", "query", key, "/v", valueName)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            if (proc.exitValue() != 0) return null
            output.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith(valueName, ignoreCase = true) }
                ?.let { line ->
                    val parts = line.split(Regex("\\s{2,}"))
                    parts.lastOrNull()?.trim()?.takeIf { it.isNotBlank() }
                }
        }.getOrNull()
    }

    /**
     * Spawns a hidden, detached PowerShell auto-updater process that:
     * 1. Waits for the current MyPlayer process ([currentPid]) to exit cleanly,
     * 2. Installs the `.msi` or `.exe` silently into the remembered folder & scope,
     * 3. Writes the result to `last_auto_update_result.json`,
     * 4. Automatically reopens `MyPlayer.exe` (when [relaunchAfterInstall] is true).
     */
    fun scheduleSilentInstallAndRelaunch(
        installerFile: File,
        versionName: String,
        relaunchAfterInstall: Boolean = true
    ): Result<File> {
        verifyInstallerIntegrity(installerFile).onFailure { return Result.failure(it) }

        val ctx = detectInstallContext()
        val currentPid = ProcessHandle.current().pid()
        val tempDir = File(System.getProperty("java.io.tmpdir"), "MyPlayer_AutoUpdate").apply {
            if (!exists()) mkdirs()
        }
        val stamp = System.currentTimeMillis()
        val scriptFile = File(tempDir, "myplayer_apply_update_$stamp.ps1")
        val logFile = File(tempDir, "myplayer_msi_install_$stamp.log")
        val statusFile = resultFile()

        fun psEscape(s: String): String = s.replace("'", "''")

        val installerPath = psEscape(installerFile.absolutePath)
        val installDir = psEscape(ctx.installDir?.absolutePath.orEmpty())
        val fallbackExe = psEscape(ctx.exePath?.absolutePath.orEmpty())
        val logPath = psEscape(logFile.absolutePath)
        val statusPath = psEscape(statusFile.absolutePath)
        val safeVersion = psEscape(versionName.ifBlank { installerFile.nameWithoutExtension })
        val isMsi = installerFile.name.endsWith(".msi", ignoreCase = true)
        val isMachine = ctx.isMachineScope

        val script = buildString {
            appendLine("\$ErrorActionPreference = 'Continue'")
            appendLine("\$TargetPid = $currentPid")
            appendLine("\$Installer = '$installerPath'")
            appendLine("\$InstallDir = '$installDir'")
            appendLine("\$FallbackExe = '$fallbackExe'")
            appendLine("\$LogPath = '$logPath'")
            appendLine("\$StatusPath = '$statusPath'")
            appendLine("\$VersionName = '$safeVersion'")
            appendLine("\$IsMsi = \$${if (isMsi) "true" else "false"}")
            appendLine("\$IsMachine = \$${if (isMachine) "true" else "false"}")
            appendLine("\$Relaunch = \$${if (relaunchAfterInstall) "true" else "false"}")
            appendLine()
            appendLine("function Write-UpdateStatus([bool]\$ok, [string]\$msg) {")
            appendLine("  try {")
            appendLine("    \$parent = Split-Path -Parent \$StatusPath")
            appendLine("    if (\$parent -and -not (Test-Path \$parent)) { New-Item -ItemType Directory -Force -Path \$parent | Out-Null }")
            appendLine("    \$obj = [ordered]@{")
            appendLine("      succeeded = \$ok")
            appendLine("      versionName = \$VersionName")
            appendLine("      message = \$msg")
            appendLine("      timestampMs = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()")
            appendLine("    }")
            appendLine("    (\$obj | ConvertTo-Json -Compress) | Set-Content -Encoding UTF8 -Path \$StatusPath")
            appendLine("  } catch {}")
            appendLine("}")
            appendLine()
            appendLine("function Resolve-MyPlayerExe {")
            appendLine("  \$candidates = @()")
            appendLine("  if (\$InstallDir) { \$candidates += (Join-Path \$InstallDir 'MyPlayer.exe') }")
            appendLine("  if (\$FallbackExe) { \$candidates += \$FallbackExe }")
            appendLine("  foreach (\$regPath in @('HKCU:\\Software\\MyPlayer', 'HKLM:\\Software\\MyPlayer')) {")
            appendLine("    try {")
            appendLine("      \$d = (Get-ItemProperty -Path \$regPath -Name 'InstallDir' -ErrorAction SilentlyContinue).InstallDir")
            appendLine("      if (\$d) { \$candidates += (Join-Path \$d 'MyPlayer.exe') }")
            appendLine("    } catch {}")
            appendLine("  }")
            appendLine("  foreach (\$ap in @('HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\MyPlayer.exe', 'HKLM:\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\MyPlayer.exe')) {")
            appendLine("    try {")
            appendLine("      \$p = (Get-ItemProperty -Path \$ap -Name '(Default)' -ErrorAction SilentlyContinue).'(Default)'")
            appendLine("      if (\$p) { \$candidates += \$p }")
            appendLine("    } catch {}")
            appendLine("  }")
            appendLine("  if (\$env:LOCALAPPDATA) {")
            appendLine("    \$candidates += (Join-Path \$env:LOCALAPPDATA 'MyPlayer\\MyPlayer.exe')")
            appendLine("    \$candidates += (Join-Path \$env:LOCALAPPDATA 'Programs\\MyPlayer\\MyPlayer.exe')")
            appendLine("  }")
            appendLine("  if (\$env:ProgramFiles) {")
            appendLine("    \$candidates += (Join-Path \$env:ProgramFiles 'MyPlayer\\MyPlayer.exe')")
            appendLine("  }")
            appendLine("  foreach (\$c in (\$candidates | Select-Object -Unique)) {")
            appendLine("    if (\$c -and (Test-Path -LiteralPath \$c)) { return \$c }")
            appendLine("  }")
            appendLine("  return \$null")
            appendLine("}")
            appendLine()
            appendLine("# 1. Wait up to 15s for the current MyPlayer process to exit cleanly")
            appendLine("for (\$i = 0; \$i -lt 60; \$i++) {")
            appendLine("  \$proc = Get-Process -Id \$TargetPid -ErrorAction SilentlyContinue")
            appendLine("  if (-not \$proc) { break }")
            appendLine("  Start-Sleep -Milliseconds 250")
            appendLine("}")
            appendLine("try { Stop-Process -Id \$TargetPid -Force -ErrorAction SilentlyContinue } catch {}")
            appendLine("Start-Sleep -Milliseconds 500")
            appendLine()
            appendLine("# 2. Run silent in-place installation preserving folder & scope")
            appendLine("\$exitCode = -1")
            appendLine("try {")
            appendLine("  if (\$IsMsi) {")
            appendLine("    \$msiArgs = @('/i', \"`\"\$Installer`\"\", '/qn', '/norestart', 'MSIFASTINSTALL=7', 'LAUNCH_APP_AFTER_INSTALL=0', '/L*V', \"`\"\$LogPath`\"\")")
            appendLine("    if (\$IsMachine) { \$msiArgs += 'ALLUSERS=1' }")
            appendLine("    if (\$InstallDir) { \$msiArgs += \"INSTALLDIR=`\"\$InstallDir`\"\" }")
            appendLine("    if (\$IsMachine) {")
            appendLine("      \$p = Start-Process -FilePath 'msiexec.exe' -ArgumentList \$msiArgs -Verb RunAs -PassThru -Wait")
            appendLine("    } else {")
            appendLine("      \$p = Start-Process -FilePath 'msiexec.exe' -ArgumentList \$msiArgs -WindowStyle Hidden -PassThru -Wait")
            appendLine("    }")
            appendLine("    \$exitCode = \$p.ExitCode")
            appendLine("  } else {")
            appendLine("    # jpackage EXE wrapper supports /qn /norestart")
            appendLine("    \$exeArgs = @('/qn', '/norestart')")
            appendLine("    if (\$IsMachine) {")
            appendLine("      \$p = Start-Process -FilePath \$Installer -ArgumentList \$exeArgs -Verb RunAs -PassThru -Wait")
            appendLine("    } else {")
            appendLine("      \$p = Start-Process -FilePath \$Installer -ArgumentList \$exeArgs -WindowStyle Hidden -PassThru -Wait")
            appendLine("    }")
            appendLine("    \$exitCode = \$p.ExitCode")
            appendLine("  }")
            appendLine("} catch {")
            appendLine("  Write-UpdateStatus \$false \"Silent install failed: \$(\$_.Exception.Message)\"")
            appendLine("  # Fallback to interactive installer so the user can finish updating manually")
            appendLine("  try {")
            appendLine("    if (\$IsMsi) { Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', \"`\"\$Installer`\"\") }")
            appendLine("    else { Start-Process -FilePath \$Installer }")
            appendLine("  } catch {}")
            appendLine("  Remove-Item -LiteralPath \$MyInvocation.MyCommand.Path -Force -ErrorAction SilentlyContinue")
            appendLine("  exit 1")
            appendLine("}")
            appendLine()
            appendLine("# 3. Record status & automatically reopen MyPlayer")
            appendLine("if (\$exitCode -eq 0 -or \$exitCode -eq 3010) {")
            appendLine("  Write-UpdateStatus \$true \"MyPlayer was updated automatically to \$VersionName.\"")
            appendLine("  if (\$Relaunch) {")
            appendLine("    Start-Sleep -Milliseconds 700")
            appendLine("    \$exe = Resolve-MyPlayerExe")
            appendLine("    if (\$exe) {")
            appendLine("      Start-Process -FilePath \$exe -WorkingDirectory (Split-Path -Parent \$exe)")
            appendLine("    }")
            appendLine("  }")
            appendLine("} else {")
            appendLine("  Write-UpdateStatus \$false \"Silent installer exited with code \$exitCode. Log: \$LogPath\"")
            appendLine("  # Fallback to interactive installer on unexpected error")
            appendLine("  try {")
            appendLine("    if (\$IsMsi) { Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', \"`\"\$Installer`\"\") }")
            appendLine("    else { Start-Process -FilePath \$Installer }")
            appendLine("  } catch {}")
            appendLine("}")
            appendLine()
            appendLine("# 4. Self-cleanup temporary helper script")
            appendLine("Remove-Item -LiteralPath \$MyInvocation.MyCommand.Path -Force -ErrorAction SilentlyContinue")
        }

        return runCatching {
            scriptFile.writeText(script, Charsets.UTF_8)
            ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy",
                "Bypass",
                "-WindowStyle",
                "Hidden",
                "-File",
                scriptFile.absolutePath
            )
                .directory(tempDir)
                .start()
            scriptFile
        }
    }

    /**
     * Reads and clears the last auto-update result (shown once on the next startup,
     * matching FilmCraft's `Status::Updated` / `Status::InstallFailed` notification).
     */
    fun consumeLastUpdateResult(): PostUpdateResult? {
        val file = resultFile()
        if (!file.exists()) return null
        return runCatching {
            val raw = file.readText(Charsets.UTF_8).trim().removePrefix("\uFEFF")
            file.delete()
            if (raw.isBlank()) return null
            val json = JSONObject(raw)
            PostUpdateResult(
                succeeded = json.optBoolean("succeeded", false),
                versionName = json.optString("versionName", ""),
                message = json.optString("message", ""),
                timestampMs = json.optLong("timestampMs", 0L)
            )
        }.getOrNull()
    }
}

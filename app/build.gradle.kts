import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    sourceSets {
        main {
            kotlin.srcDirs("src/main/java")
            resources.srcDirs("src/main/resources")
        }
    }
}

// Enforce UTF-8 across all Java & Kotlin compilation tasks so Hindi/Urdu/Unicode never corrupts
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

fun isPe64Dll(file: File): Boolean {
    if (!file.isFile || file.length() < 64L) return false
    return runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val mz0 = raf.readUnsignedByte()
            val mz1 = raf.readUnsignedByte()
            if (mz0 != 'M'.code || mz1 != 'Z'.code) return@use false
            raf.seek(0x3CL)
            val b0 = raf.readUnsignedByte()
            val b1 = raf.readUnsignedByte()
            val b2 = raf.readUnsignedByte()
            val b3 = raf.readUnsignedByte()
            val peOffset = (b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)).toLong()
            if (peOffset < 64L || peOffset + 6L > file.length()) return@use false
            raf.seek(peOffset)
            if (raf.readUnsignedByte() != 'P'.code ||
                raf.readUnsignedByte() != 'E'.code ||
                raf.readUnsignedByte() != 0 ||
                raf.readUnsignedByte() != 0
            ) {
                return@use false
            }
            val m0 = raf.readUnsignedByte()
            val m1 = raf.readUnsignedByte()
            val machine = m0 or (m1 shl 8)
            machine == 0x8664 || machine == 0xAA64
        }
    }.getOrDefault(false)
}

val stageBundledVlc = tasks.register("stageBundledVlc") {
    val outDir = layout.buildDirectory.dir("generated/vlc-runtime/vlc")
    outputs.dir(outDir)
    doLast {
        val targetDir = outDir.get().asFile
        val markerLib = File(targetDir, "libvlc.dll")
        val markerCore = File(targetDir, "libvlccore.dll")
        val markerPlugin = File(targetDir, "plugins/audio_output/libamem_plugin.dll")
        val markerMux = File(targetDir, "plugins/mux/libmux_wav_plugin.dll")
        val markerTranscode = File(targetDir, "plugins/stream_out/libstream_out_transcode_plugin.dll")
        val markerAccessOut = File(targetDir, "plugins/access_output/libaccess_output_file_plugin.dll")
        if (isPe64Dll(markerLib) && isPe64Dll(markerCore) &&
            markerPlugin.isFile && markerMux.isFile && markerTranscode.isFile && markerAccessOut.isFile
        ) {
            logger.lifecycle("stageBundledVlc: using cached 64-bit audio-only VLC runtime at ${targetDir.absolutePath}")
            return@doLast
        }

        val candidates = listOfNotNull(
            System.getenv("VLC_SDK_DIR")?.takeIf { it.isNotBlank() }?.let(::File),
            File("C:/Program Files/VideoLAN/VLC"),
            System.getenv("ProgramFiles")?.takeIf { it.isNotBlank() }?.let { File(it, "VideoLAN/VLC") },
            System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { File(it, "Programs/VideoLAN/VLC") }
        ).distinctBy { it.absolutePath.lowercase() }

        val srcDir = candidates.firstOrNull { dir ->
            dir.isDirectory &&
                isPe64Dll(File(dir, "libvlc.dll")) &&
                isPe64Dll(File(dir, "libvlccore.dll")) &&
                File(dir, "plugins").isDirectory
        }
        if (srcDir == null) {
            logger.warn("stageBundledVlc: no 64-bit VLC runtime found in ${candidates.map { it.absolutePath }}; installer will not bundle libvlc.")
            return@doLast
        }

        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        File(srcDir, "libvlc.dll").copyTo(File(targetDir, "libvlc.dll"), overwrite = true)
        File(srcDir, "libvlccore.dll").copyTo(File(targetDir, "libvlccore.dll"), overwrite = true)
        val copying = File(srcDir, "COPYING.txt")
        if (copying.isFile) copying.copyTo(File(targetDir, "COPYING.txt"), overwrite = true)

        val keepPluginDirs = setOf(
            "access",
            "access_output",
            "audio_filter",
            "audio_mixer",
            "audio_output",
            "codec",
            "demux",
            "keystore",
            "logger",
            "meta_engine",
            "misc",
            "mux",
            "packetizer",
            "stream_extractor",
            "stream_filter",
            "stream_out"
        )
        val minimalAllowLists = mapOf(
            "mux" to setOf("libmux_wav_plugin.dll", "libmux_dummy_plugin.dll"),
            "stream_out" to setOf(
                "libstream_out_transcode_plugin.dll",
                "libstream_out_standard_plugin.dll",
                "libstream_out_dummy_plugin.dll"
            ),
            "access_output" to setOf("libaccess_output_file_plugin.dll", "libaccess_output_dummy_plugin.dll")
        )
        val codecExcludes = listOf(
            "x264", "x265", "vpx", "aom", "dav1d", "theora", "schroedinger",
            "crystalhd", "d3d", "dxva", "qsv", "nvdec", "mft", "libass",
            "zvbi", "svcdsub", "spudec", "substx3g", "subsusf", "subsdec",
            "ttml", "webvtt", "kate", "aribsub", "cvdsub", "dvbsub", "scte",
            "jpeg", "png", "svgdec", "bpg", "sdl_image"
        )
        val accessExcludes = listOf(
            "dshow", "screen", "vnc", "bluray", "dvd", "vcd", "cdda", "live555", "dtv"
        )

        var copiedBytes = File(targetDir, "libvlc.dll").length() + File(targetDir, "libvlccore.dll").length()
        var copiedDlls = 2
        val srcPlugins = File(srcDir, "plugins")
        val dstPlugins = File(targetDir, "plugins")
        for (dirName in keepPluginDirs) {
            val subSrc = File(srcPlugins, dirName)
            if (!subSrc.isDirectory) continue
            val subDst = File(dstPlugins, dirName)
            subDst.mkdirs()
            subSrc.listFiles()?.forEach { f ->
                if (!f.isFile || !f.name.endsWith(".dll", ignoreCase = true)) return@forEach
                val lower = f.name.lowercase()
                val allowList = minimalAllowLists[dirName]
                val excluded = when {
                    allowList != null -> lower !in allowList
                    dirName == "codec" -> codecExcludes.any { lower.contains(it) }
                    dirName == "access" -> accessExcludes.any { lower.contains(it) }
                    else -> false
                }
                if (!excluded) {
                    f.copyTo(File(subDst, f.name), overwrite = true)
                    copiedBytes += f.length()
                    copiedDlls++
                }
            }
        }
        val sizeMb = String.format(Locale.US, "%.1f", copiedBytes / (1024.0 * 1024.0))
        logger.lifecycle("stageBundledVlc: staged $copiedDlls 64-bit audio-only VLC DLLs ($sizeMb MB) from ${srcDir.absolutePath}")
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(stageBundledVlc)
    doLast {
        val stagedVlc = layout.buildDirectory.dir("generated/vlc-runtime/vlc").get().asFile
        if (stagedVlc.isDirectory) {
            val targetVlc = layout.buildDirectory.dir("compose/tmp/resources/vlc").get().asFile
            if (targetVlc.exists()) targetVlc.deleteRecursively()
            stagedVlc.copyRecursively(targetVlc, overwrite = true)
        }
    }
}

val generateTelemetryConfig = tasks.register("generateTelemetryConfig") {
    val outDir = layout.buildDirectory.dir("generated/telemetry-resources")
    outputs.dir(outDir)
    doLast {
        val localProps = Properties()
        val localFile = rootProject.file("local.properties")
        if (localFile.exists()) {
            localFile.inputStream().use { localProps.load(it) }
        }
        val envFile = rootProject.file(".env")
        if (envFile.exists()) {
            envFile.readLines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                    val parts = trimmed.split("=", limit = 2)
                    val k = parts[0].trim()
                    val v = parts[1].trim().removeSurrounding("\"").removeSurrounding("'")
                    if (!localProps.containsKey(k) && v.isNotEmpty()) {
                        localProps.setProperty(k, v)
                    }
                }
            }
        }
        val telemetryBaseUrl = (localProps.getProperty("TELEMETRY_BASE_URL")
            ?: project.findProperty("TELEMETRY_BASE_URL")?.toString()
            ?: System.getenv("TELEMETRY_BASE_URL")
            ?: "https://myplayertelemetry.vercel.app").trim()
        val telemetryApiKey = (localProps.getProperty("TELEMETRY_API_KEY")
            ?: project.findProperty("TELEMETRY_API_KEY")?.toString()
            ?: System.getenv("TELEMETRY_API_KEY")
            ?: "").trim()
        if (telemetryApiKey.isBlank()) {
            logger.warn("MyPlayerTelemetry: TELEMETRY_API_KEY is empty; POST /api/logs and /api/users may be rejected with HTTP 401.")
        }

        val targetDir = outDir.get().asFile
        targetDir.mkdirs()
        val props = Properties().apply {
            setProperty("TELEMETRY_BASE_URL", telemetryBaseUrl)
            setProperty("TELEMETRY_API_KEY", telemetryApiKey)
        }
        File(targetDir, "myplayer_telemetry.properties").outputStream().use {
            props.store(it, "Auto-generated MyPlayer Windows Telemetry config")
        }
    }
}

tasks.withType<ProcessResources> {
    dependsOn(generateTelemetryConfig)
    from(layout.buildDirectory.dir("generated/telemetry-resources"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.withType<Copy> {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

compose.desktop {
    application {
        mainClass = "com.example.myplayer.MainKt"
        // Dynamically resolve JDK 21 path so builds succeed on any Windows machine
        val preferredJdk = File("C:/Program Files/Microsoft/jdk-21.0.10.7-hotspot")
        javaHome = when {
            preferredJdk.exists() -> preferredJdk.absolutePath
            !System.getenv("JAVA_HOME").isNullOrBlank() && File(System.getenv("JAVA_HOME")).exists() ->
                System.getenv("JAVA_HOME")
            else -> System.getProperty("java.home")
        }
        // Fast-startup JVM arguments: TieredStopAtLevel=1 + G1GC cuts cold launch latency by ~4x
        jvmArgs(
            "-Xmx2G",
            "-Xms128M",
            "-XX:+UseG1GC",
            "-XX:TieredStopAtLevel=1",
            "-Dfile.encoding=UTF-8",
            "-Dstdout.encoding=UTF-8",
            "-Dstderr.encoding=UTF-8",
            "-Dsun.java2d.uiScale.enabled=true",
            "-Dsun.java2d.dpiaware=true"
        )
        buildTypes.release.proguard {
            isEnabled.set(false)
        }
        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe
            )
            packageName = "MyPlayer"
            packageVersion = "7.5.0"
            vendor = "MyPlayer"
            description = "MyPlayer Desktop Audiophile Music Player"
            appResourcesRootDir.set(project.layout.projectDirectory.dir("package-resources"))
            modules(
                "java.base",
                "java.desktop",
                "java.datatransfer",
                "java.sql",
                "java.naming",
                "java.management",
                "jdk.management",
                "java.instrument",
                "java.logging",
                "java.prefs",
                "java.xml",
                "java.net.http",
                "jdk.unsupported",
                "jdk.dynalink",
                "jdk.crypto.ec"
            )
            windows {
                iconFile.set(project.file("icons/MyPlayer.ico"))
                menuGroup = "MyPlayer"
                upgradeUuid = "68c22756-3474-4ec5-b006-258d4a9ec110"
                // Disable default jpackage dirChooser so jpackage never injects conflicting ui.wxf over our custom MyPlayerSetupUI
                dirChooser = false
                shortcut = true
                menu = true
            }
        }
    }
}

tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask>().configureEach {
    dependsOn(stageBundledVlc)
    iconFile.set(project.file("icons/MyPlayer.ico"))
    val winResDir = project.file("package-resources/windows")
    val icoFile = project.file("icons/MyPlayer.ico")
    val argsFile = project.layout.buildDirectory.file("compose/tmp/${name}.args.txt").get().asFile
    val javaHomeProp = javaHome
    val appProjectDir = project.projectDir
    val taskName = name
    val isPackageInstaller = taskName.equals("packageExe", ignoreCase = true) || taskName.equals("packageMsi", ignoreCase = true)
    val binariesBase = project.layout.buildDirectory.dir("compose/binaries/main").get().asFile
    val wixDirProp = wixToolsetDir

    doFirst {
        // Stop lingering app or installer binaries and wait for handles to release before jpackage cleans binaries/.
        var killedAny = false
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val cmd = ph.info().command().orElse("")
                if (cmd.startsWith(binariesBase.absolutePath, ignoreCase = true) ||
                    cmd.endsWith("\\MyPlayer.exe", ignoreCase = true)
                ) {
                    if (ph.destroyForcibly()) {
                        killedAny = true
                        var waited = 0
                        while (ph.isAlive && waited < 30) {
                            Thread.sleep(100)
                            waited++
                        }
                    }
                }
            }
        }
        if (killedAny) Thread.sleep(300)
        if (winResDir.exists() && icoFile.exists()) {
            runCatching { icoFile.copyTo(File(winResDir, "MyPlayer.ico"), overwrite = true) }
        }
        val stagedVlc = layout.buildDirectory.dir("generated/vlc-runtime/vlc").get().asFile
        if (stagedVlc.isDirectory) {
            val tmpResVlc = layout.buildDirectory.dir("compose/tmp/resources/vlc").get().asFile
            if (!File(tmpResVlc, "libvlc.dll").isFile) {
                stagedVlc.copyRecursively(tmpResVlc, overwrite = true)
            }
        }
    }

    val isCreateDistributable = taskName.equals("createDistributable", ignoreCase = true)
    if ((isPackageInstaller && winResDir.exists()) || isCreateDistributable) {
        doLast {
            if (!argsFile.exists()) return@doLast
            val stagedVlc = layout.buildDirectory.dir("generated/vlc-runtime/vlc").get().asFile
            val taskLibsResVlc = layout.buildDirectory.dir("compose/tmp/$taskName/libs/resources/vlc").get().asFile
            if (stagedVlc.isDirectory) {
                if (taskLibsResVlc.exists()) taskLibsResVlc.deleteRecursively()
                stagedVlc.copyRecursively(taskLibsResVlc, overwrite = true)
                logger.lifecycle("$taskName: bundled audio-only VLC runtime into ${taskLibsResVlc.absolutePath}")
            } else {
                logger.warn("$taskName: staged VLC runtime missing at ${stagedVlc.absolutePath}")
            }

            if (isPackageInstaller && winResDir.exists()) {
                // Compose clears compose/tmp/resources during AbstractJPackageTask execution and appends it last.
                // Rewrite the generated args file to point --resource-dir at package-resources/windows so custom main.wxs is applied.
                val lines = argsFile.readLines(Charsets.UTF_8)
                val patched = mutableListOf<String>()
                val quotedWinRes = "\"${winResDir.absolutePath.replace("\\", "\\\\")}\""
                var i = 0
                while (i < lines.size) {
                    if (lines[i].trim() == "--resource-dir" && i + 1 < lines.size) {
                        patched.add("--resource-dir")
                        patched.add(quotedWinRes)
                        i += 2
                    } else {
                        patched.add(lines[i])
                        i += 1
                    }
                }
                argsFile.writeText(patched.joinToString(System.lineSeparator()), Charsets.UTF_8)
            }

            val outSub = when {
                taskName.equals("packageExe", ignoreCase = true) -> "exe"
                taskName.equals("packageMsi", ignoreCase = true) -> "msi"
                else -> "app"
            }
            val outDir = File(binariesBase, outSub)
            if (outSub == "app") {
                File(outDir, "MyPlayer").deleteRecursively()
            } else {
                outDir.listFiles()?.forEach { it.delete() }
            }

            val resolvedJdk = javaHomeProp.orNull?.takeIf { it.isNotBlank() } ?: System.getProperty("java.home")
            val jpackageExe = File(resolvedJdk, "bin/jpackage.exe").absolutePath
            val pb = ProcessBuilder(jpackageExe, "@${argsFile.absolutePath}")
                .directory(appProjectDir)
                .redirectErrorStream(true)
            wixDirProp.orNull?.asFile?.let { wixDir ->
                val curPath = pb.environment()["PATH"] ?: pb.environment()["Path"] ?: System.getenv("PATH") ?: ""
                pb.environment()["PATH"] = "${wixDir.absolutePath}${File.pathSeparator}$curPath"
            }
            val proc = pb.start()
            val procOut = proc.inputStream.bufferedReader().readText()
            val exitCode = proc.waitFor()
            if (exitCode != 0) {
                throw GradleException("jpackage repack with bundled VLC failed for $taskName (exit $exitCode):\n$procOut")
            }
        }
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.components.resources)

    // Core JVM & DI annotations
    implementation(libs.javax.inject)
    implementation(libs.org.json)
    implementation(libs.androidx.annotation)

    // Navigation & Lifecycle
    implementation(libs.navigation.compose.kmp)
    implementation(libs.lifecycle.viewmodel.compose.kmp)
    implementation(libs.coroutines.swing)

    // Audio Engine: VLCJ & mDNS Auto-Discovery: JmDNS
    implementation(libs.vlcj)
    // On-Device 4-Stem AI Separation (ONNX Runtime JVM for Windows Desktop)
    implementation(libs.onnxruntime.jvm)
    implementation(libs.jmdns)

    // Persistence: SQLite JDBC & DataStore
    implementation(libs.sqlite.jdbc)
    implementation("androidx.datastore:datastore-preferences-core:1.1.1")

    // Image Loading: Coil 3 Multiplatform
    implementation(libs.coil3.compose)
    implementation(libs.coil3.network.okhttp)

    // Networking & YouTube/Streaming
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.5")

    // Testing
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}

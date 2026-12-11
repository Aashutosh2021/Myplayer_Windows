package com.example.myplayer.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Singleton
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

data class BluetoothCodecTelemetry(
    val isConnected: Boolean = false,
    val deviceName: String = "",
    val codecName: String = "",
    val sampleRateHz: Int = 0,
    val bitsPerSample: Int = 0,
    val bitrateNote: String = "",
    val isLeAudio: Boolean = false,
    val hasConnectPermission: Boolean = true
) {
    val badgeLabel: String
        get() {
            if (!isConnected) return ""
            val base = when {
                codecName.isNotBlank() -> codecName
                isLeAudio -> "LC3 • LE"
                else -> "BT AUDIO"
            }
            val ratePart = when {
                sampleRateHz >= 1000 && sampleRateHz % 1000 == 0 -> "${sampleRateHz / 1000}k"
                sampleRateHz >= 1000 -> "${"%.1f".format(sampleRateHz / 1000.0)}k"
                else -> ""
            }
            val bitPart = if (bitsPerSample >= 16) "$bitsPerSample" else ""
            val spec = listOf(ratePart, bitPart).filter { it.isNotEmpty() }.joinToString("/")
            return if (spec.isNotEmpty()) "$base • $spec" else base
        }
}

object BluetoothCodecParser {
    fun inferFromEndpointName(name: String?): Pair<String, Boolean> {
        val raw = name?.trim().orEmpty()
        if (raw.isBlank()) return "" to false
        return when {
            raw.contains("ldac", ignoreCase = true) -> "LDAC" to false
            raw.contains("lhdc", ignoreCase = true) -> "LHDC" to false
            raw.contains("aptx", ignoreCase = true) -> "aptX" to false
            raw.contains("le audio", ignoreCase = true) || raw.contains("lc3", ignoreCase = true) -> "LC3" to true
            raw.contains("aac", ignoreCase = true) -> "AAC" to false
            raw.contains("hands-free", ignoreCase = true) || raw.contains("hfp", ignoreCase = true) -> "HFP" to false
            raw.contains("bluetooth", ignoreCase = true) ||
                raw.contains("bth", ignoreCase = true) ||
                raw.contains("a2dp", ignoreCase = true) ||
                raw.contains("stereo", ignoreCase = true) ||
                raw.contains("buds", ignoreCase = true) ||
                raw.contains("airpods", ignoreCase = true) ||
                raw.contains("headphone", ignoreCase = true) ||
                raw.contains("wh-", ignoreCase = true) ||
                raw.contains("wf-", ignoreCase = true) -> "BT AAC" to false
            else -> "" to false
        }
    }

    fun isLikelyBluetoothEndpoint(name: String?): Boolean {
        val raw = name?.trim().orEmpty()
        if (raw.isBlank()) return false
        val lower = raw.lowercase()
        return lower.contains("bluetooth") ||
            lower.contains("a2dp") ||
            lower.contains("bth") ||
            lower.contains("airpods") ||
            lower.contains("buds") ||
            lower.contains("ldac") ||
            lower.contains("aptx") ||
            lower.contains("lc3") ||
            lower.contains("le audio") ||
            lower.contains("hands-free")
    }
}

/**
 * Monitors active Windows JavaSound / Bluetooth audio endpoints to:
 * 1. Expose live Bluetooth audio badge telemetry in Now Playing (matching Android's BluetoothCodecTelemetry).
 * 2. Trigger Resume-on-Bluetooth-Connect when a new Bluetooth audio output appears after startup.
 */
@Singleton
class WindowsAudioMonitor {
    private val _telemetry = MutableStateFlow(BluetoothCodecTelemetry())
    val telemetry: StateFlow<BluetoothCodecTelemetry> = _telemetry.asStateFlow()

    @Volatile
    var resumeOnConnectEnabled: Boolean = false

    @Volatile
    var onBluetoothConnectedForResume: (() -> Unit)? = null

    private var watchJob: Job? = null
    private var initialSnapshotTaken = false
    private var hadBluetoothConnected = false

    fun start(scope: CoroutineScope) {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                refreshEndpoints()
                delay(4_000L)
            }
        }
    }

    fun refreshNow() {
        refreshEndpoints()
    }

    private fun refreshEndpoints() {
        val btMixerNames = runCatching {
            AudioSystem.getMixerInfo()
                .filter { info ->
                    val lineOk = runCatching {
                        AudioSystem.getMixer(info).isLineSupported(javax.sound.sampled.Line.Info(SourceDataLine::class.java))
                    }.getOrDefault(false)
                    lineOk && BluetoothCodecParser.isLikelyBluetoothEndpoint("${info.name} ${info.description}")
                }
                .map { it.name.trim() }
                .distinct()
        }.getOrDefault(emptyList())

        val isBtConnected = btMixerNames.isNotEmpty()
        val sampleRate = DesktopAudioBackend.activeSampleRateHz.takeIf { it > 0 } ?: 48_000

        if (isBtConnected) {
            val deviceName = btMixerNames.first()
            val (codec, isLe) = BluetoothCodecParser.inferFromEndpointName(deviceName)
            _telemetry.value = BluetoothCodecTelemetry(
                isConnected = true,
                deviceName = deviceName,
                codecName = codec.ifBlank { "BT AAC" },
                sampleRateHz = sampleRate,
                bitsPerSample = 16,
                isLeAudio = isLe
            )
            if (initialSnapshotTaken && !hadBluetoothConnected && resumeOnConnectEnabled) {
                runCatching { onBluetoothConnectedForResume?.invoke() }
            }
        } else {
            _telemetry.value = BluetoothCodecTelemetry(isConnected = false)
        }

        initialSnapshotTaken = true
        hadBluetoothConnected = isBtConnected
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
    }
}

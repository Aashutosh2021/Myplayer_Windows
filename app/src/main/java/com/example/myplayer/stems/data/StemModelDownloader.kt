package com.example.myplayer.stems.data

import android.content.Context
import android.util.Log
import com.example.myplayer.stems.model.StemModelTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.lang.management.ManagementFactory
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Handles on-demand download, SHA-256 integrity verification, and Windows PC RAM detection
 * for local 4-stem ONNX models so the desktop installer stays lightweight.
 */
@Singleton
class StemModelDownloader @Inject constructor(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    companion object {
        private const val TAG = "StemModelDownloader"
        private const val MODELS_DIR = "stem_models"
    }

    private val modelsDir: File
        get() = File(context.filesDir, MODELS_DIR).apply { mkdirs() }

    fun getModelFile(tier: StemModelTier): File = File(modelsDir, tier.fileName)

    fun isModelDownloaded(tier: StemModelTier): Boolean {
        val f = getModelFile(tier)
        val minExpectedBytes = (tier.approxSizeMb.toLong() * 750_000L).coerceAtLeast(1_000_000L)
        return f.exists() && f.length() >= minExpectedBytes
    }

    fun getDeviceTotalRamMb(): Int {
        return runCatching {
            val osBean = ManagementFactory.getOperatingSystemMXBean()
            if (osBean is com.sun.management.OperatingSystemMXBean) {
                val totalBytes = osBean.totalMemorySize
                if (totalBytes > 0L) return (totalBytes / (1024L * 1024L)).toInt()
            }
            8192
        }.getOrDefault(8192)
    }

    fun getAvailableRamMb(): Int {
        return runCatching {
            val osBean = ManagementFactory.getOperatingSystemMXBean()
            if (osBean is com.sun.management.OperatingSystemMXBean) {
                val freePhysMb = (osBean.freeMemorySize / (1024L * 1024L)).toInt()
                val totalPhysMb = (osBean.totalMemorySize / (1024L * 1024L)).toInt()
                // Windows caches unused RAM in its Standby List (`ullAvailPhys` excludes Standby Cache);
                // account for reclaimable Standby memory on >=6 GB PCs unless free physical RAM is critically low.
                if (freePhysMb >= 250 && totalPhysMb >= 5800) {
                    return maxOf(freePhysMb, (totalPhysMb * 35) / 100)
                }
                if (freePhysMb > 0) return freePhysMb
            }
            4096
        }.getOrDefault(4096)
    }

    fun recommendedTier(): StemModelTier {
        val ramMb = getDeviceTotalRamMb()
        return when {
            ramMb >= StemModelTier.PRO_6GB_PLUS.minRecommendedRamMb -> StemModelTier.PRO_6GB_PLUS
            ramMb >= StemModelTier.BALANCED_6GB.minRecommendedRamMb -> StemModelTier.BALANCED_6GB
            else -> StemModelTier.LITE_4GB
        }
    }

    fun deleteModel(tier: StemModelTier): Boolean {
        val file = getModelFile(tier)
        val tmp = File(modelsDir, "${tier.fileName}.tmp")
        runCatching { tmp.delete() }
        return !file.exists() || file.delete()
    }

    /**
     * Downloads the ONNX model file with streaming progress and atomic rename.
     * Supports resuming partial `.tmp` downloads via HTTP Range header when the server allows it.
     */
    suspend fun ensureModelDownloaded(
        tier: StemModelTier,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val target = getModelFile(tier)
        if (isModelDownloaded(tier)) {
            onProgress(1f)
            return@withContext target
        }

        val tmpFile = File(modelsDir, "${tier.fileName}.tmp")
        var existingBytes = if (tmpFile.exists()) tmpFile.length() else 0L
        if (existingBytes >= tier.approxSizeMb * 1_150_000L) {
            tmpFile.delete()
            existingBytes = 0L
        }

        val reqBuilder = Request.Builder().url(tier.downloadUrl)
        if (existingBytes > 0L) {
            reqBuilder.addHeader("Range", "bytes=$existingBytes-")
        }

        val call = okHttpClient.newCall(reqBuilder.build())
        try {
            call.execute().use { response ->
                if (response.code == 416) {
                    tmpFile.delete()
                    throw IllegalStateException("Model download range mismatch (HTTP 416); partial file cleared, please retry.")
                }
                if (!response.isSuccessful && response.code != 206) {
                    throw IllegalStateException("Model download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw IllegalStateException("Empty model response body")
                val isResumed = response.code == 206 && existingBytes > 0L
                val contentLength = body.contentLength()
                val totalBytes = if (contentLength > 0L) {
                    if (isResumed) existingBytes + contentLength else contentLength
                } else {
                    tier.approxSizeMb * 1024L * 1024L
                }

                FileOutputStream(tmpFile, isResumed).use { fos ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var downloaded = if (isResumed) existingBytes else 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            fos.write(buffer, 0, read)
                            downloaded += read
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f))
                        }
                        fos.flush()
                    }
                }
            }

            // Optional SHA-256 verification
            val expectedHash = tier.expectedSha256?.trim()?.lowercase()
            if (!expectedHash.isNullOrBlank()) {
                val actualHash = sha256Hex(tmpFile)
                if (actualHash != expectedHash) {
                    tmpFile.delete()
                    throw IllegalStateException("Model checksum mismatch (corrupted download)")
                }
            }

            if (target.exists()) target.delete()
            if (!tmpFile.renameTo(target)) {
                tmpFile.copyTo(target, overwrite = true)
                tmpFile.delete()
            }
            onProgress(1f)
            Log.i(TAG, "Downloaded stem model ${tier.fileName} (${target.length() / (1024 * 1024)} MB)")
            target
        } catch (e: Exception) {
            call.cancel()
            throw e
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val r = fis.read(buf)
                if (r <= 0) break
                digest.update(buf, 0, r)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

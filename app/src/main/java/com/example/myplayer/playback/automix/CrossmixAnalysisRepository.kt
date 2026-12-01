package com.example.myplayer.playback.automix

import android.content.Context
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Analyses tracks for Crossmix/MixIt and caches them on disk. */
@UnstableApi
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class CrossmixAnalysisRepository @Inject constructor(
    @ApplicationContext private val context: Context = Context.DEFAULT,
    private val cacheDataSourceFactory: CacheDataSource.Factory = CacheDataSource.Factory(),
) {
    constructor() : this(Context.DEFAULT, CacheDataSource.Factory())
    constructor(context: Context) : this(context, CacheDataSource.Factory())

    private val memory = LruCache<String, TrackAnalysis>(16)
    private val bpmCache = LruCache<String, Int>(2048)
    private val inFlight = ConcurrentHashMap<String, Deferred<TrackAnalysis?>>()
    private val failures = ConcurrentHashMap<String, String>()
    private val cacheDir = File(context.cacheDir, "automix-analysis-v2").also { it.mkdirs() }

    private val dispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "crossmix-analysis").apply {
            isDaemon = true
            priority = (Thread.MIN_PRIORITY + 1).coerceAtMost(Thread.NORM_PRIORITY)
        }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    fun release() {
        scope.coroutineContext[Job]?.cancel()
        dispatcher.close()
        memory.evictAll()
        bpmCache.evictAll()
    }

    fun trimMemory() {
        trimCacheTo(memory, 4)
        trimCacheTo(bpmCache, 256)
        failures.clear()
    }

    private fun <K : Any, V : Any> trimCacheTo(cache: LruCache<K, V>, maxEntries: Int) {
        val keys = cache.snapshot().keys.toList()
        val excess = keys.size - maxEntries
        if (excess > 0) {
            for (i in 0 until excess) cache.remove(keys[i])
        }
    }

    suspend fun analyze(item: MediaItem, wholeTrack: Boolean): TrackAnalysis? {
        val uri = item.localConfiguration?.uri ?: return null
        val mediaId = item.mediaId.ifBlank { uri.toString() }
        val cacheKey = item.localConfiguration?.customCacheKey?.takeIf { it.isNotBlank() } ?: mediaId
        usable(memory.get(mediaId), wholeTrack)?.let { return it }

        val key = "$mediaId|$wholeTrack"
        val job = inFlight.getOrPut(key) {
            scope.async(start = CoroutineStart.LAZY) {
                val progress = Progress()
                val timeoutMs = if (wholeTrack) 60_000L else 40_000L
                try {
                    usable(read(mediaId), wholeTrack)?.also { memory.put(mediaId, it); failures.remove(mediaId) }
                        ?: (
                            withTimeoutOrNull(timeoutMs) { decodeAndAnalyze(uri, cacheKey, wholeTrack, progress) }
                                ?: null.also {
                                    failures[mediaId] = "timed out after ${timeoutMs / 1_000} s with " +
                                        "${progress.decodedUs / 1_000_000} s of audio decoded"
                                }
                            )?.also { analysis ->
                            failures.remove(mediaId)
                            Log.i(
                                "Crossmix",
                                "analysed $mediaId: ${analysis.analyzedMs / 1_000} s of audio in " +
                                    "${(System.currentTimeMillis() - progress.startedAt) / 1_000} s, " +
                                    "bpm ${analysis.bpm}, ${analysis.beatsMs.size} beats, complete=${analysis.complete}",
                            )
                            if (memory.get(mediaId)?.complete != true || analysis.complete) {
                                memory.put(mediaId, analysis)
                                bpmCache.put(mediaId, reliableBpmOf(analysis) ?: NoBpm)
                                write(mediaId, analysis)
                            }
                        }
                } catch (error: Throwable) {
                    failures[mediaId] = error.message ?: error.javaClass.simpleName
                    null
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        job.start()
        return job.await()
    }

    fun cached(mediaId: String): TrackAnalysis? = memory.get(mediaId)

    fun cachedFromDisk(mediaId: String): TrackAnalysis? =
        memory.get(mediaId) ?: read(mediaId)?.also {
            memory.put(mediaId, it)
            bpmCache.put(mediaId, reliableBpmOf(it) ?: NoBpm)
        }

    fun cachedReliableBpm(mediaId: String): Int? {
        memory.get(mediaId)?.let { analysis ->
            val bpm = reliableBpmOf(analysis)
            bpmCache.put(mediaId, bpm ?: NoBpm)
            return bpm
        }
        bpmCache.get(mediaId)?.let { return it.takeIf { v -> v > 0 } }
        val bpm = readReliableBpmHeader(mediaId)
        bpmCache.put(mediaId, bpm ?: NoBpm)
        return bpm
    }

    private fun reliableBpmOf(analysis: TrackAnalysis): Int? =
        analysis.takeIf { it.isBeatReliable }?.bpm?.takeIf { it.isFinite() }?.roundToInt()

    private fun readReliableBpmHeader(mediaId: String): Int? = runCatching {
        val file = cacheFile(mediaId)
        if (!file.exists()) return null
        DataInputStream(BufferedInputStream(file.inputStream(), 64)).use { input ->
            if (input.readInt() != CacheVersion) return null
            input.readLong()
            input.readBoolean()
            val bpm = input.readFloat().takeUnless { it.isNaN() } ?: return null
            val bpmConfidence = input.readFloat()
            val beatsCount = input.readInt()
            if (bpm.isFinite() && bpmConfidence >= 0.35f && beatsCount >= 16) bpm.roundToInt() else null
        }
    }.getOrNull()

    fun lastFailure(mediaId: String): String? = failures[mediaId]

    private class Progress {
        val startedAt = System.currentTimeMillis()
        @Volatile var decodedUs = 0L
    }

    private fun usable(analysis: TrackAnalysis?, wholeTrack: Boolean): TrackAnalysis? =
        analysis?.takeIf { !wholeTrack || it.complete }

    private suspend fun decodeAndAnalyze(uri: Uri, mediaId: String, wholeTrack: Boolean, progress: Progress): TrackAnalysis {
        val analyzer = StreamingTrackAnalyzer()
        val limitUs = if (wholeTrack) MaxTrackMs * 1_000L else HeadMs * 1_000L
        val resampler = MonoResampler()
        val outcome = StreamPcmDecoder.decode(cacheDataSourceFactory, uri, mediaId, limitUs) { pcm, channels, sampleRate, presentationUs ->
            resampler.push(pcm, channels, sampleRate, analyzer)
            progress.decodedUs = presentationUs
        }
        val lastPresentationUs = outcome.lastPresentationUs
        val durationUs = outcome.durationUs
        val wholeStream = outcome.reachedEnd && (durationUs <= 0L || lastPresentationUs >= durationUs - 3_000_000L)
        val complete = wholeStream || lastPresentationUs >= MaxTrackMs * 1_000L
        if (wholeTrack && !complete) {
            error("stream ended at ${lastPresentationUs / 1_000_000} s of ${durationUs / 1_000_000} s")
        }
        return analyzer.finish(complete = wholeTrack && complete)
            ?: error("only ${lastPresentationUs / 1_000_000} s of audio came through")
    }

    private fun read(mediaId: String): TrackAnalysis? = runCatching {
        val file = cacheFile(mediaId)
        if (!file.exists()) return null
        DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
            if (input.readInt() != CacheVersion) return null
            TrackAnalysis(
                analyzedMs = input.readLong(),
                complete = input.readBoolean(),
                bpm = input.readFloat().takeUnless { it.isNaN() },
                bpmConfidence = input.readFloat(),
                beatsMs = input.readLongArray(),
                barBeats = input.readIntArray(),
                sectionBars = input.readIntArray(),
                key = input.readUTF().ifBlank { null },
                keyConfidence = input.readFloat(),
                leadingSilenceEndMs = input.readLong(),
                trailingSilenceStartMs = input.readLong(),
                energy = input.readFloatArray(),
                bass = input.readFloatArray(),
                brightness = input.readFloatArray(),
                vibe = Vibe(
                    energy = input.readFloat(),
                    danceability = input.readFloat(),
                    brightness = input.readFloat(),
                    bassWeight = input.readFloat(),
                    minor = input.readBoolean(),
                ),
                vocal = input.readFloatArray(),
                waveform = input.readFloatArray(),
            ).takeIf { analysis -> analysis.barBeats.all { it in analysis.beatsMs.indices } }
        }
    }.getOrNull()

    private fun write(mediaId: String, analysis: TrackAnalysis) = runCatching {
        val target = cacheFile(mediaId)
        val temp = File(target.parentFile, target.name + ".tmp")
        DataOutputStream(BufferedOutputStream(temp.outputStream())).use { out ->
            out.writeInt(CacheVersion)
            out.writeLong(analysis.analyzedMs)
            out.writeBoolean(analysis.complete)
            out.writeFloat(analysis.bpm ?: Float.NaN)
            out.writeFloat(analysis.bpmConfidence)
            out.writeLongArray(analysis.beatsMs)
            out.writeIntArray(analysis.barBeats)
            out.writeIntArray(analysis.sectionBars)
            out.writeUTF(analysis.key.orEmpty())
            out.writeFloat(analysis.keyConfidence)
            out.writeLong(analysis.leadingSilenceEndMs)
            out.writeLong(analysis.trailingSilenceStartMs)
            out.writeFloatArray(analysis.energy)
            out.writeFloatArray(analysis.bass)
            out.writeFloatArray(analysis.brightness)
            out.writeFloat(analysis.vibe.energy)
            out.writeFloat(analysis.vibe.danceability)
            out.writeFloat(analysis.vibe.brightness)
            out.writeFloat(analysis.vibe.bassWeight)
            out.writeBoolean(analysis.vibe.minor)
            out.writeFloatArray(analysis.vocal)
            out.writeFloatArray(analysis.waveform)
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun cacheFile(mediaId: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(mediaId.toByteArray())
        val hex = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val b = digest[i].toInt() and 0xFF
            hex[i * 2] = HexChars[b ushr 4]
            hex[i * 2 + 1] = HexChars[b and 0x0F]
        }
        return File(cacheDir, String(hex))
    }

    private fun DataInputStream.readLongArray(): LongArray = LongArray(readInt().coerceIn(0, MaxCachedArray)) { readLong() }
    private fun DataInputStream.readFloatArray(): FloatArray = FloatArray(readInt().coerceIn(0, MaxCachedArray)) { readFloat() }
    private fun DataInputStream.readIntArray(): IntArray = IntArray(readInt().coerceIn(0, MaxCachedArray)) { readInt() }

    private fun DataOutputStream.writeLongArray(values: LongArray) {
        writeInt(values.size)
        values.forEach(::writeLong)
    }

    private fun DataOutputStream.writeFloatArray(values: FloatArray) {
        writeInt(values.size)
        values.forEach(::writeFloat)
    }

    private fun DataOutputStream.writeIntArray(values: IntArray) {
        writeInt(values.size)
        values.forEach(::writeInt)
    }

    private companion object {
        const val CacheVersion = 7
        const val MaxCachedArray = 200_000
        const val NoBpm = -1
        val HexChars = "0123456789abcdef".toCharArray()
        const val HeadMs = 150_000L
        const val MaxTrackMs = 15 * 60_000L
    }
}

private class MonoResampler {
    private val out = FloatArray(8_192)
    private var samples = ShortArray(0)
    private var count = 0
    private var position = 0.0
    private var previous = 0f

    fun push(pcm: java.nio.ShortBuffer, channels: Int, inputRate: Int, analyzer: StreamingTrackAnalyzer) {
        val step = inputRate.toDouble() / StreamingTrackAnalyzer.SampleRate
        val frames = pcm.remaining() / channels
        val total = frames * channels
        if (total <= 0) return
        if (samples.size < total) samples = ShortArray(total)
        pcm.get(samples, 0, total)
        val invScale = 1f / (32_768f * channels)
        var idx = 0
        for (frame in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) sum += samples[idx++]
            val current = sum * invScale
            while (position <= 1.0) {
                out[count++] = previous + (current - previous) * position.toFloat()
                if (count == out.size) { analyzer.feed(out, count); count = 0 }
                position += step
            }
            position -= 1.0
            previous = current
        }
        if (count > 0) { analyzer.feed(out, count); count = 0 }
    }
}

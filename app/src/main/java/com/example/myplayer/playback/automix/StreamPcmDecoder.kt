package com.example.myplayer.playback.automix

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheDataSource
import com.example.myplayer.data.online.InnertubeApi
import com.example.myplayer.di.AppContainer
import com.example.myplayer.playback.DesktopAudioBackend
import com.example.myplayer.playback.DesktopChunkStreamProxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.base.State
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlin.coroutines.coroutineContext

/**
 * Desktop 16-bit PCM decoder replacing Android `MediaExtractor`/`MediaCodec`.
 *
 * Uses pure Java Sound `AudioSystem` directly for local WAV/AIFF containers and falls back
 * to a fast non-realtime libVLC `s16l` WAV transcode for MP3/M4A/FLAC/Opus/HTTP streams.
 */
@UnstableApi
internal object StreamPcmDecoder {

    class Outcome(val reachedEnd: Boolean, val durationUs: Long, val lastPresentationUs: Long)

    private val factoryLock = Any()
    @Volatile private var vlcDecodeFactory: MediaPlayerFactory? = null

    private fun getOrCreateDecodeFactory(): MediaPlayerFactory? {
        vlcDecodeFactory?.let { return it }
        synchronized(factoryLock) {
            vlcDecodeFactory?.let { return it }
            return runCatching {
                System.setProperty("jna.encoding", "UTF-8")
                DesktopAudioBackend.discoverWindowsVlcPath()?.let { dir ->
                    System.setProperty("jna.library.path", dir.absolutePath)
                }
                NativeDiscovery().discover()
                MediaPlayerFactory("--no-video", "--quiet", "--no-stats", "--no-osd")
            }.getOrNull()?.also { vlcDecodeFactory = it }
        }
    }

    suspend fun decode(
        @Suppress("UNUSED_PARAMETER") factory: CacheDataSource.Factory,
        uri: Uri,
        key: String,
        limitUs: Long,
        onPcm: (pcm: ShortBuffer, channels: Int, sampleRate: Int, presentationUs: Long) -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        val rawUri = uri.toString()
        val localFile = DesktopAudioBackend.resolveLocalFile(rawUri)
        if (localFile != null && localFile.extension.lowercase() in setOf("wav", "wave", "aiff", "aif", "aifc")) {
            return@withContext decodeJavaSoundFile(localFile, limitUs, onPcm)
        }

        val mrl = resolveMrl(rawUri, localFile, key)
        val vlcFactory = getOrCreateDecodeFactory() ?: error("libVLC not available for PCM decode")
        val tempDir = File(Context.DEFAULT.cacheDir, "automix-pcm").apply { mkdirs() }
        val tempWav = File.createTempFile("pcm_", ".wav", tempDir)
        val player = vlcFactory.mediaPlayers().newMediaPlayer()
        val done = CompletableDeferred<Boolean>()
        val listener = object : MediaPlayerEventAdapter() {
            override fun finished(mp: MediaPlayer?) { done.complete(true) }
            override fun stopped(mp: MediaPlayer?) { done.complete(true) }
            override fun error(mp: MediaPlayer?) { done.complete(false) }
        }
        player.events().addMediaPlayerEventListener(listener)
        try {
            var ok = false
            try {
                val dst = tempWav.absolutePath.replace('\\', '/').replace("'", "\\'")
                val sout = "#transcode{acodec=s16l,channels=1,samplerate=${StreamingTrackAnalyzer.SampleRate}}:standard{access=file,mux=wav,dst='$dst'}"
                val opts = buildList {
                    add(":sout=$sout")
                    add(":no-sout-video")
                    add(":no-sout-spu")
                    if (limitUs > 0L) {
                        val stopSec = ((limitUs / 1_000_000.0) + 1.0)
                        add(":stop-time=$stopSec")
                    }
                }.toTypedArray()
                val started = player.media().play(mrl, *opts)
                if (!started) error("libVLC could not open stream for analysis")
                val startMs = System.currentTimeMillis()
                var lastLen = 0L
                var lastGrowthMs = startMs
                while (true) {
                    coroutineContext.ensureActive()
                    val res = withTimeoutOrNull(80L) { done.await() }
                    if (res != null) {
                        ok = res
                        break
                    }
                    val curLen = if (tempWav.exists()) tempWav.length() else 0L
                    val now = System.currentTimeMillis()
                    if (curLen > lastLen) {
                        lastLen = curLen
                        lastGrowthMs = now
                    }
                    val st = runCatching { player.status().state() }.getOrNull()
                    if (st == State.ENDED || st == State.STOPPED) { ok = true; break }
                    if (st == State.ERROR) { ok = false; break }
                    if (curLen > 44L && (now - lastGrowthMs) >= 2500L &&
                        !runCatching { player.status().isPlaying }.getOrDefault(true)
                    ) {
                        ok = true
                        break
                    }
                    if (curLen <= 44L && (now - startMs) >= 25_000L) break
                }
            } finally {
                runCatching { player.events().removeMediaPlayerEventListener(listener) }
                runCatching { player.controls().stop() }
                runCatching { player.release() }
            }
            if (!ok && tempWav.length() <= 44L) error("libVLC decode failed")
            if (!tempWav.exists() || tempWav.length() <= 44L) error("libVLC produced empty PCM")
            com.example.myplayer.stems.data.StemAudioDecoder.repairWavHeaderIfNeeded(tempWav)
            decodeJavaSoundFile(tempWav, limitUs, onPcm)
        } finally {
            runCatching { tempWav.delete() }
        }
    }

    private suspend fun resolveMrl(rawUri: String, localFile: File?, key: String): String {
        if (localFile != null) {
            return DesktopChunkStreamProxy.wrapLocalFile(localFile)
        }
        if (rawUri.startsWith("online://", ignoreCase = true) || rawUri.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) {
            val videoId = rawUri.removePrefix("online://").trim()
            val api = AppContainer.get(InnertubeApi::class.java)
            val resolved = api?.getCachedStreamUrl(videoId)
                ?: api?.getStreamUrl(videoId)
                ?: error("No stream URL for $videoId")
            return DesktopChunkStreamProxy.wrapUrlIfNeeded(resolved, videoId)
        }
        return DesktopChunkStreamProxy.wrapUrlIfNeeded(rawUri, key)
    }

    private suspend fun decodeJavaSoundFile(
        file: File,
        limitUs: Long,
        onPcm: (pcm: ShortBuffer, channels: Int, sampleRate: Int, presentationUs: Long) -> Unit,
    ): Outcome {
        AudioSystem.getAudioInputStream(file).use { rawStream ->
            val src = rawStream.format
            val channels = src.channels.coerceIn(1, 2)
            val sampleRate = src.sampleRate.toInt().takeIf { it > 0 } ?: 44_100
            val pcmFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                sampleRate.toFloat(),
                16,
                channels,
                channels * 2,
                sampleRate.toFloat(),
                false,
            )
            val pcmStream = if (src.encoding == AudioFormat.Encoding.PCM_SIGNED &&
                src.sampleSizeInBits == 16 &&
                !src.isBigEndian &&
                src.channels == channels
            ) {
                rawStream
            } else {
                AudioSystem.getAudioInputStream(pcmFormat, rawStream)
            }

            val totalFrames = rawStream.frameLength
            val durationUs = if (totalFrames > 0L) (totalFrames * 1_000_000L) / sampleRate else 0L

            pcmStream.use { stream ->
                val frameBytes = channels * 2
                val buf = ByteArray(4096 * frameBytes)
                var framesDecoded = 0L
                var reachedEnd = false
                var lastPresentationUs = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val presentationUs = (framesDecoded * 1_000_000L) / sampleRate
                    if (limitUs in 1L..presentationUs) break
                    val read = stream.read(buf, 0, buf.size)
                    if (read <= 0) {
                        reachedEnd = true
                        break
                    }
                    val aligned = (read / frameBytes) * frameBytes
                    if (aligned <= 0) continue
                    val shortBuf = ByteBuffer.wrap(buf, 0, aligned).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    onPcm(shortBuf, channels, sampleRate, presentationUs)
                    lastPresentationUs = presentationUs
                    framesDecoded += aligned / frameBytes
                }
                return Outcome(reachedEnd = reachedEnd, durationUs = durationUs, lastPresentationUs = lastPresentationUs)
            }
        }
    }
}

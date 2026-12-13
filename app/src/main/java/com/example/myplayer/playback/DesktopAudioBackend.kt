package com.example.myplayer.playback

import android.content.Context
import android.os.Environment
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.myplayer.di.AppContainer
import com.example.myplayer.myplayerfx.AudioFxService
import com.example.myplayer.myplayerfx.DesktopMyPlayerDspPipeline
import com.example.myplayer.playback.dsp.MasterAudioDspProcessor
import com.example.myplayer.playback.dsp.MyPlayerCrossmixAudioProcessor
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.Equalizer
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.base.callback.DefaultAudioCallbackAdapter
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

object DesktopAudioBackend {
    @Volatile private var mediaPlayer: MediaPlayer? = null
    @Volatile private var mediaPlayerFactory: MediaPlayerFactory? = null
    @Volatile var isVlcAvailable: Boolean = false
        private set

    const val DEFAULT_CALLBACK_RATE = 48000
    const val HI_RES_ONLINE_RATE = 96_000
    private const val CALLBACK_CHANNELS = 2
    private const val BYTES_PER_SAMPLE = 2
    private const val BLOCK_ALIGN = CALLBACK_CHANNELS * BYTES_PER_SAMPLE
    @Volatile private var soundLine: SourceDataLine? = null
    @Volatile private var currentRate: Float = 1f
    @Volatile var activeSampleRateHz: Int = DEFAULT_CALLBACK_RATE
        private set
    @Volatile var bitPerfectActive: Boolean = false
        private set
    @Volatile var isCurrentTrackOnline: Boolean = false
        private set
    @Volatile var pendingStartPositionMs: Long = 0L

    fun setCurrentTrackIsOnline(online: Boolean) {
        isCurrentTrackOnline = online
    }

    internal fun isOnlineUri(pathOrUri: String?): Boolean {
        val trimmed = pathOrUri?.trim() ?: return false
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("online://", ignoreCase = true)
    }

    // Separate user volume slider (0..1) from crossfade/pause-fade envelope (0..1)
    @Volatile private var userTargetVolume: Float = 1f
    @Volatile private var crossfadeEnvelope: Float = 1f
    @Volatile var isCrossfading: Boolean = false
        internal set
    @Volatile internal var isExternallyManagedCrossfade: Boolean = false

    private var pauseFadeJob: Job? = null

    // Secondary Deck for True Apple-Style Overlapping Crossfade
    @Volatile private var outgoingMediaPlayer: MediaPlayer? = null
    @Volatile private var outgoingSoundLine: SourceDataLine? = null
    @Volatile private var outgoingDeckRateHz: Int = DEFAULT_CALLBACK_RATE
    @Volatile var outgoingEnvelope: Float = 0f
    private var outgoingFadeJob: Job? = null
    private var manualCrossfadeRampInJob: Job? = null

    val outgoingCrossmixProcessor: MyPlayerCrossmixAudioProcessor = MyPlayerCrossmixAudioProcessor()
    fun incomingCrossmixProcessor(): MyPlayerCrossmixAudioProcessor? = DesktopMyPlayerDspPipeline.crossmixProcessor

    private val outgoingCrossmixLock = Any()
    private var outgoingStagingBuffer: ByteBuffer = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder())
    @Volatile private var activeMediaFrameCursor: Double = 0.0
    @Volatile private var outgoingMediaFrameCursor: Double = 0.0

    private val backendScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // VLC's native band table (fixed frequencies, Hz): 60, 170, 310, 600, 1k, 3k, 6k, 12k, 14k, 16k.
    private val VLC_BAND_CENTERS = floatArrayOf(60f, 170f, 310f, 600f, 1000f, 3000f, 6000f, 12000f, 14000f, 16000f)
    private const val VLC_EQ_BAND_COUNT = 10
    private const val VLC_AMP_MIN_DB = -20f
    private const val VLC_AMP_MAX_DB = 20f
    private val dspLock = Any()
    @Volatile private var lastDspSignature: String? = null

    private var onCompletionCallback: (() -> Unit)? = null
    private var onPlayingChangedCallback: ((Boolean) -> Unit)? = null
    @Volatile var currentPath: String? = null
        private set
    @Volatile var isPaused: Boolean = false
        private set
    private var simulatedStartTime: Long = 0L
    private var simulatedPauseTime: Long = 0L
    private var isSimulatedPlaying: Boolean = false

    fun discoverWindowsVlcPath(): File? {
        val candidates = buildList {
            System.getenv("VLC_PLUGIN_PATH")?.let { add(File(it).parentFile ?: File(it)) }
            System.getenv("ProgramFiles")?.let { add(File(it, "VideoLAN\\VLC")) }
            System.getenv("ProgramFiles(x86)")?.let { add(File(it, "VideoLAN\\VLC")) }
            System.getenv("LOCALAPPDATA")?.let { add(File(it, "Programs\\VideoLAN\\VLC")) }
            add(File("C:\\Program Files\\VideoLAN\\VLC"))
            add(File("C:\\Program Files (x86)\\VideoLAN\\VLC"))
        }
        return candidates.firstOrNull { dir ->
            dir.exists() && dir.isDirectory && File(dir, "libvlc.dll").exists()
        }
    }

    @Volatile private var initStarted: Boolean = false
    private val initLatch = java.util.concurrent.CountDownLatch(1)

    /**
     * Non-blocking asynchronous initialization:
     * Installs the lightweight DSP pipeline immediately (<1ms) and moves heavy native VLC DLL
     * discovery (`NativeDiscovery`), `MediaPlayerFactory` creation, and Windows WASAPI/DirectSound
     * `SourceDataLine` opening onto `Dispatchers.IO` so the UI window opens instantaneously!
     */
    fun init() {
        if (initStarted) return
        synchronized(this) {
            if (initStarted) return
            initStarted = true
        }
        DesktopMyPlayerDspPipeline.install()
        backendScope.launch(Dispatchers.IO) {
            try {
                System.setProperty("jna.encoding", "UTF-8")
                val fastVlcDir = discoverWindowsVlcPath()
                if (fastVlcDir != null) {
                    System.setProperty("jna.library.path", fastVlcDir.absolutePath)
                }
                NativeDiscovery().discover()
                val factory = MediaPlayerFactory(
                    "--no-video",
                    "--quiet",
                    "--no-stats",
                    "--no-osd",
                    "--network-caching=1500",
                    "--file-caching=1000",
                    "--audio-resampler=soxr"
                )
                mediaPlayerFactory = factory
                val primaryDeck = createDeckPlayer(factory, DEFAULT_CALLBACK_RATE)
                mediaPlayer = primaryDeck.first
                soundLine = primaryDeck.second
                activeSampleRateHz = DEFAULT_CALLBACK_RATE
                ensureOutgoingCrossmixConfigured(DEFAULT_CALLBACK_RATE)
                isVlcAvailable = true
                println("[DesktopAudioBackend] Async VLC Media Engine initialized (Dual-Deck Crossfade ready).")
            } catch (t: Throwable) {
                println("[DesktopAudioBackend] VLC native engine not available: ${t.message}. Using fallback playback.")
                isVlcAvailable = false
            } finally {
                initLatch.countDown()
            }
        }
    }

    private fun ensureOutgoingCrossmixConfigured(rateHz: Int) {
        val safeRate = rateHz.coerceAtLeast(8000)
        val desired = "$safeRate Hz, $CALLBACK_CHANNELS ch, enc ${C.ENCODING_PCM_16BIT}"
        if (outgoingCrossmixProcessor.format != desired) {
            outgoingCrossmixProcessor.configure(
                AudioProcessor.AudioFormat(safeRate, CALLBACK_CHANNELS, C.ENCODING_PCM_16BIT)
            )
            outgoingCrossmixProcessor.flush()
        }
    }

    private fun awaitEngineReady(timeoutMs: Long = 2500L) {
        if (!initStarted) init()
        if (initLatch.count > 0L) {
            runCatching { initLatch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) }
        }
    }

    private fun createDeckPlayer(
        factory: MediaPlayerFactory,
        targetRateHz: Int = DEFAULT_CALLBACK_RATE
    ): Pair<MediaPlayer, SourceDataLine?> {
        val deckRateHz = targetRateHz.coerceAtLeast(8000)
        val player = factory.mediaPlayers().newMediaPlayer()
        player.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun finished(mp: MediaPlayer?) {
                if (mp !== mediaPlayer) return
                isPaused = false
                backendScope.launch {
                    onCompletionCallback?.invoke()
                }
            }

            override fun playing(mp: MediaPlayer?) {
                if (mp !== mediaPlayer) return
                isPaused = false
                backendScope.launch {
                    onPlayingChangedCallback?.invoke(true)
                }
            }

            override fun paused(mp: MediaPlayer?) {
                if (mp !== mediaPlayer) return
                isPaused = true
                backendScope.launch {
                    onPlayingChangedCallback?.invoke(false)
                }
            }

            override fun stopped(mp: MediaPlayer?) {
                if (mp !== mediaPlayer) return
                isPaused = false
                backendScope.launch {
                    onPlayingChangedCallback?.invoke(false)
                }
            }

            override fun error(mp: MediaPlayer?) {
                if (mp !== mediaPlayer) return
                isPaused = false
                backendScope.launch {
                    onPlayingChangedCallback?.invoke(false)
                }
            }
        })

        var deckLine: SourceDataLine? = null
        try {
            val lineFormat = javax.sound.sampled.AudioFormat(
                deckRateHz.toFloat(), 16, CALLBACK_CHANNELS, true, false
            )
            val line = AudioSystem.getSourceDataLine(lineFormat)
            val bufferBytes = (((deckRateHz * BLOCK_ALIGN * 150) / 1000) / BLOCK_ALIGN) * BLOCK_ALIGN
            line.open(lineFormat, bufferBytes)
            line.start()
            deckLine = line

            // Per-deck high-pass state for outgoing crossfade mud-guard
            var outHpfInL = 0.0
            var outHpfOutL = 0.0
            var outHpfInR = 0.0
            var outHpfOutR = 0.0

            val adapter = object : DefaultAudioCallbackAdapter(BLOCK_ALIGN) {
                override fun onPlay(
                    mp: MediaPlayer?,
                    samples: ByteArray,
                    sampleCount: Int,
                    pts: Long
                ) {
                    try {
                        val rawBytes = if (sampleCount > 0) {
                            minOf(samples.size, sampleCount * BLOCK_ALIGN)
                        } else {
                            samples.size
                        }
                        val alignedByteCount = (rawBytes / BLOCK_ALIGN) * BLOCK_ALIGN
                        if (alignedByteCount <= 0) return

                        val activeLine = deckLine ?: return
                        if (!activeLine.isRunning) activeLine.start()
                        val frames = alignedByteCount / BLOCK_ALIGN

                        if (mp === mediaPlayer) {
                            val ptsUs = ((activeMediaFrameCursor * 1_000_000.0) / deckRateHz.toDouble()).toLong()
                            activeMediaFrameCursor += frames * currentRate.toDouble()
                            val frame = DesktopMyPlayerDspPipeline.process(samples, alignedByteCount, ptsUs)
                            val writeLen = (frame.size / BLOCK_ALIGN) * BLOCK_ALIGN
                            if (writeLen > 0) {
                                activeLine.write(frame, 0, writeLen)
                            }
                        } else if (mp === outgoingMediaPlayer) {
                            val outRate = outgoingDeckRateHz.coerceAtLeast(8000).toDouble()
                            val outPtsUs = ((outgoingMediaFrameCursor * 1_000_000.0) / outRate).toLong()
                            outgoingMediaFrameCursor += frames.toDouble()

                            if (!outgoingCrossmixProcessor.idle) {
                                ensureOutgoingCrossmixConfigured(outgoingDeckRateHz)
                                val outBytes = processOutgoingCrossmix(samples, alignedByteCount, outPtsUs)
                                val writeLen = (outBytes.size / BLOCK_ALIGN) * BLOCK_ALIGN
                                if (writeLen > 0) {
                                    activeLine.write(outBytes, 0, writeLen)
                                }
                                return
                            }

                            // Fallback outgoing crossfade deck: equal-power cosine envelope + 110Hz sub-bass mud-guard
                            val gain = (userTargetVolume * outgoingEnvelope).coerceIn(0f, 1f).toDouble()
                            if (gain <= 0.001) return
                            val frame = samples.copyOfRange(0, alignedByteCount)
                            val rc = 1.0 / (2.0 * PI * 110.0)
                            val dt = 1.0 / outRate
                            val alpha = rc / (rc + dt)
                            val cut = 0.55
                            var i = 0
                            while (i <= frame.size - 4) {
                                val sL = ((frame[i].toInt() and 0xFF) or (frame[i + 1].toInt() shl 8)).toShort().toInt()
                                val sR = ((frame[i + 2].toInt() and 0xFF) or (frame[i + 3].toInt() shl 8)).toShort().toInt()
                                var inL = sL / 32768.0
                                var inR = sR / 32768.0
                                val hpfL = alpha * (outHpfOutL + inL - outHpfInL)
                                val hpfR = alpha * (outHpfOutR + inR - outHpfInR)
                                outHpfInL = inL; outHpfOutL = hpfL
                                outHpfInR = inR; outHpfOutR = hpfR
                                inL = inL * (1.0 - cut) + hpfL * cut
                                inR = inR * (1.0 - cut) + hpfR * cut
                                val outL = (tanh(inL * gain) * 32767.0).roundToInt().coerceIn(-32768, 32767)
                                val outR = (tanh(inR * gain) * 32767.0).roundToInt().coerceIn(-32768, 32767)
                                frame[i] = (outL and 0xFF).toByte()
                                frame[i + 1] = (outL shr 8).toByte()
                                frame[i + 2] = (outR and 0xFF).toByte()
                                frame[i + 3] = (outR shr 8).toByte()
                                i += 4
                            }
                            activeLine.write(frame, 0, frame.size)
                        }
                    } catch (t: Throwable) {
                        println("[DesktopAudioBackend] DSP play failed: ${t.message}")
                    }
                }

                override fun pause(mp: MediaPlayer?, pts: Long) {
                    try { deckLine?.stop() } catch (_: Throwable) {}
                }

                override fun resume(mp: MediaPlayer?, pts: Long) {
                    try { deckLine?.start() } catch (_: Throwable) {}
                }

                override fun flush(mp: MediaPlayer?, pts: Long) {
                    try { deckLine?.flush() } catch (_: Throwable) {}
                }

                override fun drain(mp: MediaPlayer?) {
                    try { deckLine?.drain() } catch (_: Throwable) {}
                }

                override fun setVolume(volume: Float, mute: Boolean) {
                    if (mute) {
                        DesktopMyPlayerDspPipeline.setPlayerVolume(0f)
                    } else {
                        applyEffectiveVolume()
                    }
                }
            }
            player.audio().callback("S16N", deckRateHz, CALLBACK_CHANNELS, adapter)
            DesktopMyPlayerDspPipeline.beginStream(deckRateHz, CALLBACK_CHANNELS)
            DesktopMyPlayerDspPipeline.markCallbackMode()
        } catch (t: Throwable) {
            println("[DesktopAudioBackend] Callback audio fallback on deck: ${t.message}")
            try { deckLine?.stop(); deckLine?.close() } catch (_: Throwable) {}
            deckLine = null
            DesktopMyPlayerDspPipeline.setCallbackMode(false)
        }
        return player to deckLine
    }

    private fun processOutgoingCrossmix(samples: ByteArray, alignedByteCount: Int, ptsUs: Long): ByteArray {
        synchronized(outgoingCrossmixLock) {
            if (outgoingStagingBuffer.capacity() < alignedByteCount) {
                outgoingStagingBuffer = ByteBuffer.allocateDirect(alignedByteCount * 2).order(ByteOrder.nativeOrder())
            }
            outgoingStagingBuffer.clear()
            outgoingStagingBuffer.put(samples, 0, alignedByteCount)
            outgoingStagingBuffer.flip()
            outgoingCrossmixProcessor.onInputTimestamp(ptsUs)
            outgoingCrossmixProcessor.queueInput(outgoingStagingBuffer)
            val outBuf = outgoingCrossmixProcessor.getOutput()
            val outLen = outBuf.remaining().coerceAtMost(alignedByteCount)
            if (outLen <= 0) return ByteArray(0)
            outBuf.order(ByteOrder.nativeOrder())
            val out = ByteArray(outLen)
            outBuf.get(out)
            val vol = userTargetVolume.coerceIn(0f, 1f).toDouble()
            if (vol < 0.999) {
                var i = 0
                while (i <= out.size - 2) {
                    val s = ((out[i].toInt() and 0xFF) or (out[i + 1].toInt() shl 8)).toShort().toInt()
                    val scaled = (s * vol).roundToInt().coerceIn(-32768, 32767)
                    out[i] = (scaled and 0xFF).toByte()
                    out[i + 1] = (scaled shr 8).toByte()
                    i += 2
                }
            }
            return out
        }
    }

    /**
     * Hands off the currently playing VLC deck to [outgoingMediaPlayer] so the outgoing track
     * continues playing its tail and fading out smoothly (via [outgoingCrossmixProcessor] when armed,
     * or equal-power cosine + 110Hz mud-guard otherwise) while the new track loads on [mediaPlayer].
     */
    @Synchronized
    fun beginCrossfadeHandoff(
        fadeDurationMs: Long = (MyPlayerAudioFxDspBridge.crossfadeSeconds * 1000f).toLong(),
        managedExternally: Boolean = false
    ): Boolean {
        val factory = mediaPlayerFactory ?: return false
        val currentMp = mediaPlayer ?: return false
        val fx = AppContainer.resolveDependency(AudioFxService::class.java) as? AudioFxService
        if (bitPerfectActive || fx?.bitPerfectBypass == true) return false
        if (!isVlcAvailable || !isPlaying()) return false
        if (outgoingMediaPlayer != null && isCrossfading) return true

        if (outgoingMediaPlayer != null || outgoingSoundLine != null) {
            stopOutgoingDeckImmediate(clearCrossmix = true)
        }

        return try {
            val currentLine = soundLine
            outgoingMediaPlayer = currentMp
            outgoingSoundLine = currentLine
            outgoingDeckRateHz = activeSampleRateHz
            outgoingMediaFrameCursor = activeMediaFrameCursor
            activeMediaFrameCursor = 0.0
            outgoingEnvelope = crossfadeEnvelope.coerceIn(0.15f, 1.0f)
            ensureOutgoingCrossmixConfigured(outgoingDeckRateHz)

            val newDeck = createDeckPlayer(factory, activeSampleRateHz)
            mediaPlayer = newDeck.first
            soundLine = newDeck.second
            lastDspSignature = null

            isCrossfading = true
            isExternallyManagedCrossfade = managedExternally
            crossfadeEnvelope = if (managedExternally) 1.0f else 0.04f
            applyEffectiveVolume()

            if (!managedExternally) {
                val totalFadeMs = fadeDurationMs.coerceIn(800L, 28_000L)
                val startEnv = outgoingEnvelope
                outgoingFadeJob = backendScope.launch {
                    val steps = 36
                    val stepDelay = (totalFadeMs / steps).coerceAtLeast(30L)
                    for (step in 1..steps) {
                        if (!isActive) break
                        val progress = step.toFloat() / steps.toFloat()
                        outgoingEnvelope = (startEnv * cos(progress * (PI / 2.0)).toFloat()).coerceIn(0f, 1f)
                        if (!DesktopMyPlayerDspPipeline.isCallbackMode) {
                            try {
                                val vlcVol = (userTargetVolume * outgoingEnvelope * 100f).roundToInt().coerceIn(0, 100)
                                outgoingMediaPlayer?.audio()?.setVolume(vlcVol)
                            } catch (_: Throwable) {}
                        }
                        delay(stepDelay)
                    }
                    outgoingEnvelope = 0f
                    stopOutgoingDeckImmediate(clearCrossmix = true)
                }
            }
            true
        } catch (t: Throwable) {
            println("[DesktopAudioBackend] Crossfade handoff fallback: ${t.message}")
            false
        }
    }

    private fun stopOutgoingDeckImmediate(clearCrossmix: Boolean = true) {
        outgoingFadeJob?.cancel()
        outgoingFadeJob = null
        val oldMp = outgoingMediaPlayer
        val oldLine = outgoingSoundLine
        outgoingMediaPlayer = null
        outgoingSoundLine = null
        outgoingEnvelope = 0f
        outgoingMediaFrameCursor = 0.0
        if (clearCrossmix) {
            synchronized(outgoingCrossmixLock) {
                outgoingCrossmixProcessor.clear()
            }
        }
        if (oldMp != null || oldLine != null) {
            backendScope.launch(Dispatchers.IO) {
                try { oldMp?.controls()?.stop() } catch (_: Throwable) {}
                try { oldMp?.release() } catch (_: Throwable) {}
                try { oldLine?.stop(); oldLine?.close() } catch (_: Throwable) {}
            }
        }
    }

    @Synchronized
    fun finishCrossfadeHandoff() {
        isAutoCrossfadePending = false
        isExternallyManagedCrossfade = false
        manualCrossfadeRampInJob?.cancel()
        manualCrossfadeRampInJob = null
        stopOutgoingDeckImmediate(clearCrossmix = true)
        incomingCrossmixProcessor()?.let { proc ->
            if (proc.finishing || proc.idle) proc.clear()
        }
        isCrossfading = false
        crossfadeEnvelope = 1.0f
        DesktopMyPlayerDspPipeline.crossfadeBassCutFactor = 0f
        applyEffectiveVolume()
    }

    // Only true when AudioFeatureManagers initiates an automatic end-of-track crossfade.
    // Manual song changes (Next/Prev/click) leave this false so they switch directly without crossfade.
    @Volatile var isAutoCrossfadePending: Boolean = false

    /**
     * Immediately cancels any in-progress dual-deck crossfade and restores full volume
     * so manual track skips or playlist clicks switch directly with zero overlap.
     */
    @Synchronized
    fun abortActiveCrossfade() {
        isAutoCrossfadePending = false
        isExternallyManagedCrossfade = false
        manualCrossfadeRampInJob?.cancel()
        manualCrossfadeRampInJob = null
        stopOutgoingDeckImmediate(clearCrossmix = true)
        incomingCrossmixProcessor()?.clear()
        isCrossfading = false
        crossfadeEnvelope = 1.0f
        DesktopMyPlayerDspPipeline.crossfadeBassCutFactor = 0f
        applyEffectiveVolume()
    }

    /**
     * Called by Session.kt during track switches (`seekToNext`, `setMediaItem`, `setMediaItems`).
     * Crossfade runs STRICTLY on automatic end-of-track transitions (`isAutoCrossfadePending == true`).
     * Manual skips / clicks abort any active crossfade and switch immediately.
     */
    fun prepareForTrackSwitch() {
        val autoTriggered = isAutoCrossfadePending
        isAutoCrossfadePending = false
        if (autoTriggered && isCrossfading) {
            // AudioFeatureManagers already handed off the outgoing deck; keep outgoing fading out!
            return
        }
        abortActiveCrossfade()
        stopActiveDeckOnly()
    }

    private fun stopActiveDeckOnly() {
        pauseFadeJob?.cancel()
        isPaused = false
        currentPath = null
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                mediaPlayer?.controls()?.stop()
            } catch (_: Exception) {}
        }
        isSimulatedPlaying = false
    }

    fun resolveLocalFile(pathOrUri: String?): File? {
        if (pathOrUri.isNullOrBlank()) return null
        val trimmed = pathOrUri.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("online://", ignoreCase = true)
        ) {
            return null
        }

        val candidates = mutableListOf<File>()
        candidates.add(File(trimmed))

        if (trimmed.startsWith("file:", ignoreCase = true)) {
            runCatching { File(URI(trimmed)) }.getOrNull()?.let { candidates.add(it) }
            val stripped = trimmed
                .removePrefix("file:///")
                .removePrefix("file://")
                .removePrefix("file:/")
                .removePrefix("file:")
            val decoded = runCatching { URLDecoder.decode(stripped, "UTF-8") }.getOrDefault(stripped.replace("%20", " "))
            val winFixed = if (decoded.matches(Regex("^/[a-zA-Z]:[\\\\/].*"))) decoded.substring(1) else decoded
            candidates.add(File(winFixed))
        } else {
            val decoded = runCatching { URLDecoder.decode(trimmed, "UTF-8") }.getOrDefault(trimmed.replace("%20", " "))
            val winFixed = if (decoded.matches(Regex("^/[a-zA-Z]:[\\\\/].*"))) decoded.substring(1) else decoded
            candidates.add(File(winFixed))
        }

        for (candidate in candidates) {
            if (candidate.exists() && candidate.isFile && candidate.length() > 0L) {
                return candidate
            }
        }

        val fileName = candidates.firstOrNull()?.name?.takeIf { it.isNotBlank() }
        if (fileName != null) {
            val musicDir = Context.DEFAULT.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: Context.DEFAULT.filesDir
            val inMusicDir = File(musicDir, fileName)
            if (inMusicDir.exists() && inMusicDir.isFile && inMusicDir.length() > 0L) {
                return inMusicDir
            }
        }

        return null
    }

    internal fun isSampleRateSupported(rateHz: Int): Boolean {
        if (rateHz !in 8000..384000) return false
        if (rateHz == DEFAULT_CALLBACK_RATE) return true
        return try {
            val fmt = javax.sound.sampled.AudioFormat(rateHz.toFloat(), 16, CALLBACK_CHANNELS, true, false)
            AudioSystem.isLineSupported(DataLine.Info(SourceDataLine::class.java, fmt))
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolvePlayableSampleRateHz(
        candidateHz: Int?,
        lineSupportCheck: (Int) -> Boolean = ::isSampleRateSupported
    ): Int {
        val rate = candidateHz?.takeIf { it in 8000..384000 } ?: return DEFAULT_CALLBACK_RATE
        if (rate == DEFAULT_CALLBACK_RATE) return rate
        return if (lineSupportCheck(rate)) rate else DEFAULT_CALLBACK_RATE
    }

    internal fun resolveTargetSampleRateHz(
        inputSampleRateHz: Int?,
        isOnline: Boolean,
        wantsBitPerfect: Boolean,
        lineSupportCheck: (Int) -> Boolean = ::isSampleRateSupported
    ): Int {
        if (!wantsBitPerfect) return DEFAULT_CALLBACK_RATE
        val baseRate = inputSampleRateHz?.takeIf { it in 8000..384000 }
        if (isOnline && (baseRate == null || baseRate < HI_RES_ONLINE_RATE)) {
            if (lineSupportCheck(HI_RES_ONLINE_RATE)) return HI_RES_ONLINE_RATE
        }
        return resolvePlayableSampleRateHz(baseRate, lineSupportCheck)
    }

    @Synchronized
    private fun switchPrimaryDeckRate(targetRateHz: Int) {
        val factory = mediaPlayerFactory ?: return
        val safeRate = targetRateHz.coerceAtLeast(8000)
        if (safeRate == activeSampleRateHz && mediaPlayer != null) return
        val oldMp = mediaPlayer
        val oldLine = soundLine
        val newDeck = createDeckPlayer(factory, safeRate)
        mediaPlayer = newDeck.first
        soundLine = newDeck.second
        activeSampleRateHz = safeRate
        lastDspSignature = null
        currentPath = null
        if (oldMp != null || oldLine != null) {
            backendScope.launch(Dispatchers.IO) {
                try { oldMp?.controls()?.stop() } catch (_: Throwable) {}
                try { oldMp?.release() } catch (_: Throwable) {}
                try { oldLine?.stop(); oldLine?.close() } catch (_: Throwable) {}
            }
        }
    }

    fun play(pathOrUri: String, startPositionMs: Long = 0L) {
        awaitEngineReady(2500L)
        pauseFadeJob?.cancel()
        val resolvedStartMs = if (startPositionMs > 0L) startPositionMs else pendingStartPositionMs
        pendingStartPositionMs = 0L

        if (!isCrossfading) {
            crossfadeEnvelope = 1.0f
        }
        applyEffectiveVolume()

        val localFile = resolveLocalFile(pathOrUri)
        val cleanPath = if (localFile != null) {
            DesktopChunkStreamProxy.wrapLocalFile(localFile)
        } else {
            val rawCleanPath = when {
                pathOrUri.startsWith("file://") -> pathOrUri.removePrefix("file://")
                pathOrUri.startsWith("file:/") -> pathOrUri.removePrefix("file:")
                else -> pathOrUri
            }
            DesktopChunkStreamProxy.wrapUrlIfNeeded(rawCleanPath)
        }

        val audioFx = AppContainer.resolveDependency(AudioFxService::class.java) as? AudioFxService
        val masterDsp = AppContainer.resolveDependency(MasterAudioDspProcessor::class.java) as? MasterAudioDspProcessor
        val wantsBitPerfect = audioFx?.bitPerfectBypass == true
        val wantsHighResDirect = wantsBitPerfect || (masterDsp?.isDirectOutputRequested() == true)
        bitPerfectActive = wantsBitPerfect
        val trackIsOnline = if (localFile != null) false else (isCurrentTrackOnline || isOnlineUri(pathOrUri))
        isCurrentTrackOnline = trackIsOnline
        var deckSwitched = false
        if (!isCrossfading && isVlcAvailable && mediaPlayerFactory != null) {
            val targetRate = if (wantsHighResDirect) {
                if (localFile != null) {
                    val inspected = AudioHeaderInspector.inspect(Context.DEFAULT, localFile.absolutePath)
                    val targetPcmHz = if (inspected?.isDsd == true) inspected.dsdOutputRateHz else inspected?.sampleRateHz
                    resolveTargetSampleRateHz(
                        inputSampleRateHz = targetPcmHz,
                        isOnline = false,
                        wantsBitPerfect = true,
                    )
                } else if (trackIsOnline) {
                    val resolver = AppContainer.resolveDependency(PlaybackSourceResolver::class.java) as? PlaybackSourceResolver
                    val streamRateHz = resolver?.currentAudioQuality?.value?.sampleRateHz
                    resolveTargetSampleRateHz(
                        inputSampleRateHz = streamRateHz,
                        isOnline = true,
                        wantsBitPerfect = true,
                    )
                } else {
                    DEFAULT_CALLBACK_RATE
                }
            } else {
                DEFAULT_CALLBACK_RATE
            }
            if (targetRate != activeSampleRateHz) {
                switchPrimaryDeckRate(targetRate)
                deckSwitched = true
            }
        }

        if (!deckSwitched && cleanPath == currentPath && isPaused && resolvedStartMs <= 0L) {
            resume()
            return
        }
        DesktopMyPlayerDspPipeline.onTrackChange()
        activeMediaFrameCursor = (resolvedStartMs.coerceAtLeast(0L) * activeSampleRateHz.toDouble()) / 1000.0
        currentPath = cleanPath
        isPaused = false
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                if (resolvedStartMs > 0L) {
                    val startArg = ":start-time=${String.format(Locale.US, "%.3f", resolvedStartMs / 1000.0)}"
                    mediaPlayer?.media()?.play(cleanPath, startArg)
                } else {
                    mediaPlayer?.media()?.play(cleanPath)
                }
                if (abs(currentRate - 1f) > 0.001f) {
                    try { mediaPlayer?.controls()?.setRate(currentRate) } catch (_: Exception) {}
                }
                return
            } catch (e: Exception) {
                println("[DesktopAudioBackend] Error playing via VLC: ${e.message}")
            }
        }
        simulatedStartTime = System.currentTimeMillis() - resolvedStartMs
        isSimulatedPlaying = true
        onPlayingChangedCallback?.invoke(true)
    }

    fun pause() {
        isPaused = true
        pauseFadeJob?.cancel()
        manualCrossfadeRampInJob?.cancel()
        isExternallyManagedCrossfade = false
        isCrossfading = false
        DesktopMyPlayerDspPipeline.crossfadeBassCutFactor = 0f
        stopOutgoingDeckImmediate()
        if (isVlcAvailable && mediaPlayer != null) {
            if (MyPlayerAudioFxDspBridge.pauseFadeEnabled) {
                val fadeMs = (MyPlayerAudioFxDspBridge.pauseFadeDurationSec * 180f).toLong().coerceIn(80L, 450L)
                pauseFadeJob = backendScope.launch {
                    val steps = 8
                    val stepDelay = (fadeMs / steps).coerceAtLeast(10L)
                    for (s in 1..steps) {
                        val p = s.toFloat() / steps.toFloat()
                        crossfadeEnvelope = cos(p * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                        applyEffectiveVolume()
                        delay(stepDelay)
                    }
                    try {
                        mediaPlayer?.controls()?.setPause(true)
                    } catch (_: Exception) {
                        try { mediaPlayer?.controls()?.pause() } catch (_: Exception) {}
                    }
                    crossfadeEnvelope = 1f
                    applyEffectiveVolume()
                }
                return
            }
            try {
                mediaPlayer?.controls()?.setPause(true)
                return
            } catch (e: Exception) {
                println("[DesktopAudioBackend] Error pausing VLC: ${e.message}")
            }
        }
        if (isSimulatedPlaying) {
            simulatedPauseTime = System.currentTimeMillis()
            isSimulatedPlaying = false
            onPlayingChangedCallback?.invoke(false)
        }
    }

    fun resume() {
        isPaused = false
        pauseFadeJob?.cancel()
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                if (MyPlayerAudioFxDspBridge.pauseFadeEnabled) {
                    crossfadeEnvelope = 0.05f
                    applyEffectiveVolume()
                }
                mediaPlayer?.controls()?.play()
                if (MyPlayerAudioFxDspBridge.pauseFadeEnabled) {
                    val fadeMs = (MyPlayerAudioFxDspBridge.pauseFadeDurationSec * 180f).toLong().coerceIn(80L, 450L)
                    pauseFadeJob = backendScope.launch {
                        val steps = 8
                        val stepDelay = (fadeMs / steps).coerceAtLeast(10L)
                        for (s in 1..steps) {
                            val p = s.toFloat() / steps.toFloat()
                            crossfadeEnvelope = sin(p * (PI / 2.0)).toFloat().coerceIn(0.05f, 1f)
                            applyEffectiveVolume()
                            delay(stepDelay)
                        }
                        crossfadeEnvelope = 1f
                        applyEffectiveVolume()
                    }
                }
                return
            } catch (e: Exception) {
                println("[DesktopAudioBackend] Error resuming VLC: ${e.message}")
            }
        }
        if (!isSimulatedPlaying) {
            val pausedDuration = System.currentTimeMillis() - simulatedPauseTime
            simulatedStartTime += pausedDuration
            isSimulatedPlaying = true
            onPlayingChangedCallback?.invoke(true)
        }
    }

    fun stop() {
        pauseFadeJob?.cancel()
        manualCrossfadeRampInJob?.cancel()
        isExternallyManagedCrossfade = false
        isCrossfading = false
        crossfadeEnvelope = 1f
        DesktopMyPlayerDspPipeline.crossfadeBassCutFactor = 0f
        stopOutgoingDeckImmediate()
        isPaused = false
        currentPath = null
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                mediaPlayer?.controls()?.stop()
            } catch (_: Exception) {}
        }
        isSimulatedPlaying = false
        onPlayingChangedCallback?.invoke(false)
    }

    fun seekTo(positionMs: Long) {
        val validPos = positionMs.coerceAtLeast(0L)
        activeMediaFrameCursor = (validPos * activeSampleRateHz.toDouble()) / 1000.0
        incomingCrossmixProcessor()?.onInputTimestamp(validPos * 1000L)
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                mediaPlayer?.controls()?.setTime(validPos)
                return
            } catch (_: Exception) {}
        }
        if (isSimulatedPlaying) {
            simulatedStartTime = System.currentTimeMillis() - validPos
        } else {
            simulatedPauseTime = System.currentTimeMillis()
            simulatedStartTime = simulatedPauseTime - validPos
        }
    }

    private fun applyEffectiveVolume() {
        val effective = (userTargetVolume * crossfadeEnvelope).coerceIn(0f, 1f)
        if (DesktopMyPlayerDspPipeline.isCallbackMode) {
            DesktopMyPlayerDspPipeline.setPlayerVolume(effective)
            return
        }
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                val vlcVolume = (effective * 100).toInt().coerceIn(0, 100)
                mediaPlayer?.audio()?.setVolume(vlcVolume)
            } catch (_: Exception) {}
        }
    }

    /** Called by the user's volume slider in NowPlayingScreen / MainViewModel. */
    fun setVolume(volume: Float) {
        userTargetVolume = volume.coerceIn(0f, 1f)
        applyEffectiveVolume()
    }

    /** Returns the current user-selected linear player volume (0..1). */
    fun currentVolume(): Float = userTargetVolume

    /** Called by AudioFeatureManagers / MediaController for crossfade volume enveloping. */
    fun setCrossfadeEnvelope(envelope: Float) {
        val clamped = envelope.coerceIn(0f, 1f)
        crossfadeEnvelope = clamped
        // Never overwrite dual-deck crossfade state when player.volume = 1.0f is set for DSP/AutoMix scripts
        // or during late equal-power blend ramp-in; only finish/abort terminates dual-deck handoff.
        if (!isExternallyManagedCrossfade && outgoingMediaPlayer == null) {
            isCrossfading = clamped < 0.99f
        }
        applyEffectiveVolume()
    }

    fun getPosition(): Long {
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                val time = mediaPlayer?.status()?.time() ?: -1L
                if (time >= 0L) return time
            } catch (_: Exception) {}
        }
        return if (isSimulatedPlaying) {
            System.currentTimeMillis() - simulatedStartTime
        } else {
            simulatedPauseTime - simulatedStartTime
        }.coerceAtLeast(0L)
    }

    fun getDuration(): Long {
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                val length = mediaPlayer?.status()?.length() ?: -1L
                if (length > 0L) return length
            } catch (_: Exception) {}
        }
        return 180_000L
    }

    fun isPlaying(): Boolean {
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                return mediaPlayer?.status()?.isPlaying ?: false
            } catch (_: Exception) {}
        }
        return isSimulatedPlaying
    }

    fun setOnCompletion(callback: () -> Unit) {
        onCompletionCallback = callback
    }

    fun setSpeed(speed: Float) {
        currentRate = speed.coerceIn(0.10f, 8.00f)
        if (isVlcAvailable && mediaPlayer != null) {
            try {
                mediaPlayer?.controls()?.setRate(currentRate)
            } catch (_: Exception) {}
        }
    }

    fun setDspParams(eqEnabled: Boolean, eqBandGains: List<Float>?, loudnessPreampDb: Float) {
        if (DesktopMyPlayerDspPipeline.isCallbackMode) return
        if (isVlcAvailable && mediaPlayer == null) return
        val signature = buildString {
            append("eq=").append(eqEnabled)
            append(";gains=").append(eqBandGains?.joinToString(",") { "%.3f".format(it) }.orEmpty())
            append(";preamp=").append("%.3f".format(loudnessPreampDb))
        }
        synchronized(dspLock) {
            if (signature == lastDspSignature) return
            try {
                if (!isVlcAvailable) {
                    lastDspSignature = signature
                    return
                }
                val target = mediaPlayer ?: return
                if (!eqEnabled && loudnessPreampDb == 0f) {
                    lastDspSignature = signature
                    target.audio().setEqualizer(null)
                    return
                }
                val equalizer = Equalizer(VLC_EQ_BAND_COUNT)
                val amps = foldIsoGainsToVlcBins(eqBandGains.takeIf { eqEnabled })
                val maxBoost = amps.maxOrNull()?.coerceAtLeast(0f) ?: 0f
                val autoHeadroomDb = if (eqEnabled) -maxBoost else 0f
                val safePreamp = (loudnessPreampDb + autoHeadroomDb).coerceIn(-18f, 6f)
                equalizer.setPreamp(safePreamp)
                for (bin in 0 until VLC_EQ_BAND_COUNT) {
                    equalizer.setAmp(bin, amps[bin].coerceIn(VLC_AMP_MIN_DB, VLC_AMP_MAX_DB))
                }
                target.audio().setEqualizer(equalizer)
                lastDspSignature = signature
            } catch (t: Throwable) {
                println("[DesktopAudioBackend] setDspParams failed: ${t.message}")
            }
        }
    }

    private fun foldIsoGainsToVlcBins(gainsDb: List<Float>?): FloatArray {
        val bins = FloatArray(VLC_EQ_BAND_COUNT)
        val counts = IntArray(VLC_EQ_BAND_COUNT)
        val isoCenters = com.example.myplayer.playback.dsp.MasterAudioDspProcessor.BAND_FREQUENCIES
        for (isoIndex in isoCenters.indices) {
            val gain = gainsDb?.getOrNull(isoIndex)?.takeIf { it.isFinite() } ?: continue
            val isoHz = isoCenters[isoIndex]
            var bestBin = 0
            var bestDistance = Double.MAX_VALUE
            for (bin in 0 until VLC_EQ_BAND_COUNT) {
                val distance = abs(ln(isoHz.toDouble()) - ln(VLC_BAND_CENTERS[bin].toDouble()))
                if (distance < bestDistance) {
                    bestDistance = distance
                    bestBin = bin
                }
            }
            bins[bestBin] += gain
            counts[bestBin]++
        }
        for (bin in bins.indices) {
            if (counts[bin] > 0) bins[bin] /= counts[bin]
        }
        return bins
    }

    fun setOnPlayingChanged(callback: (Boolean) -> Unit) {
        onPlayingChangedCallback = callback
    }

    fun release() {
        try {
            pauseFadeJob?.cancel()
            manualCrossfadeRampInJob?.cancel()
            stopOutgoingDeckImmediate()
            val player = mediaPlayer
            val factory = mediaPlayerFactory
            val line = soundLine
            mediaPlayer = null
            mediaPlayerFactory = null
            soundLine = null
            val shutdownThread = Thread({
                try {
                    player?.controls()?.stop()
                    player?.release()
                } catch (_: Throwable) {}
                try {
                    factory?.release()
                } catch (_: Throwable) {}
                try {
                    line?.stop()
                    line?.close()
                } catch (_: Throwable) {}
            }, "MyPlayer-AudioShutdown").apply {
                isDaemon = true
                start()
            }
            runCatching { shutdownThread.join(1200L) }
        } catch (_: Throwable) {}
    }
}
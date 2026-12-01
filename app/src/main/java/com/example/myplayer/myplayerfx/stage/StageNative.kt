// StageNative.kt

package com.example.myplayer.myplayerfx.stage

import android.content.Context
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** pure-kotlin jvm backend for 3d sims, matching the native jni contract */
object StageNative {

    val loaded: Boolean = true

    @Volatile
    private var hrtfLoaded = false

    private val nextHandle = AtomicLong(1L)
    private val engines = ConcurrentHashMap<Long, StageEngine>()

    fun ensureHrtfLoaded(@Suppress("UNUSED_PARAMETER") context: Context): Boolean {
        if (hrtfLoaded) return true
        synchronized(this) {
            if (hrtfLoaded) return true
            val ok = runCatching {
                val stream = StageNative::class.java.getResourceAsStream("/stage_hrtf.bin")
                    ?: Thread.currentThread().contextClassLoader?.getResourceAsStream("stage_hrtf.bin")
                stream?.use { loadHrtf(it.readBytes()) } ?: false
            }.getOrDefault(false)
            if (ok) hrtfLoaded = true
            return ok
        }
    }

    // the parameter array's layout, the same as engine.h
    const val Enabled = 0
    const val Mode = 1
    const val RoomWidth = 2
    const val RoomDepth = 3
    const val RoomHeight = 4
    const val Absorption = 5
    const val Damping = 6
    const val RoomAmount = 7
    const val ListenerX = 8
    const val ListenerY = 9
    const val ListenerZ = 10
    const val ListenerYaw = 11
    const val Master = 12
    const val Objects = 13
    const val ObjectStride = 5
    // each kind of sound (StageSource, in order) has this many slots; an object's slot is kind * Copies + copy
    const val Copies = 4
    const val Kinds = 6
    const val ObjectCount = Kinds * Copies
    const val ParamCount = Objects + ObjectCount * ObjectStride

    const val ModeHeadphones = 0f
    const val ModeSpeakers = 1f

    fun loadHrtf(data: ByteArray): Boolean {
        val ok = StageHrtf.load(data)
        if (ok) hrtfLoaded = true
        return ok
    }

    fun create(sampleRate: Int, channels: Int): Long {
        if (sampleRate <= 0 || channels !in 2..8) return 0L
        val handle = nextHandle.getAndIncrement()
        engines[handle] = StageEngine(sampleRate, channels)
        return handle
    }

    fun setParams(handle: Long, params: FloatArray) {
        engines[handle]?.setParams(params)
    }

    fun process(handle: Long, input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int): Boolean {
        val engine = engines[handle] ?: return true
        if (frames <= 0) return true
        return engine.process(input, inputOffset, output, frames)
    }

    fun levels(handle: Long, out: FloatArray) {
        engines[handle]?.levels(out)
    }

    fun clear(handle: Long) {
        engines[handle]?.clear()
    }

    fun destroy(handle: Long) {
        engines.remove(handle)
    }
}

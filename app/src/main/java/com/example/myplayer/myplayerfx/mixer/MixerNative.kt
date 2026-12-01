// MixerNative.kt

package com.example.myplayer.myplayerfx.mixer

import java.nio.ByteBuffer

/** Pure-Kotlin JVM replacement for Mochi's libmyplayerfx JNI mixer engine. */
internal object MixerNative {

    /** Pure-Kotlin engine is always loaded in-process without native libraries. */
    val loaded: Boolean = true

    /** the master's id, after the sixteen mix buses; the same as model.h */
    const val Master = 16
    const val MaxBuses = 16
    const val MaxMeters = 8
    /** [peakL, peakR] per bus with the master last, then a clip flag */
    const val PeakCount = (MaxBuses + 1) * 2 + 1

    // focus values, the same as model.h; a lane is FocusLane + its index
    const val FocusAll = 0
    const val FocusMid = 1
    const val FocusSide = 2
    const val FocusLeft = 3
    const val FocusRight = 4
    const val FocusLane = 10

    fun create(rate: Int, channels: Int): Long = DesktopMixerEngine.create(rate, channels)
    fun destroy(handle: Long) = DesktopMixerEngine.destroy(handle)
    fun process(handle: Long, input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int): Boolean =
        DesktopMixerEngine.process(handle, input, inputOffset, output, frames)
    fun reset(handle: Long) = DesktopMixerEngine.reset(handle)
    fun bitstream(handle: Long, data: ByteBuffer, offset: Int, size: Int, timeUs: Long) =
        DesktopMixerEngine.bitstream(handle, data, offset, size, timeUs)

    fun begin() = DesktopMixerEngine.begin()
    fun bus(id: Int, songIn: Boolean, focus: Int, sends: Int, master: Boolean) =
        DesktopMixerEngine.bus(id, songIn, focus, sends, master)
    fun slot(bus: Int, uid: Long, type: String, source: String, vars: Array<String>, revision: Int, values: FloatArray) =
        DesktopMixerEngine.slot(bus, uid, type, source, vars, revision, values)
    fun commit(enabled: Boolean) = DesktopMixerEngine.commit(enabled)

    fun busControl(id: Int, gainDb: Float, pan: Float, mute: Boolean, solo: Boolean) =
        DesktopMixerEngine.busControl(id, gainDb, pan, mute, solo)
    fun sendLevel(from: Int, to: Int, level: Float) = DesktopMixerEngine.sendLevel(from, to, level)
    fun params(uid: Long, values: FloatArray) = DesktopMixerEngine.params(uid, values)
    fun bypass(uid: Long, bypassed: Boolean) = DesktopMixerEngine.bypass(uid, bypassed)

    fun metering(on: Boolean) = DesktopMixerEngine.metering(on)
    fun peaks(out: FloatArray) = DesktopMixerEngine.peaks(out)
    fun loudness(out: FloatArray) = DesktopMixerEngine.loudness(out)
    fun resetLoudness() = DesktopMixerEngine.resetLoudness()
    fun slotReadings(uid: Long, out: FloatArray): Boolean = DesktopMixerEngine.slotReadings(uid, out)
    fun slotProblem(uid: Long): String? = DesktopMixerEngine.slotProblem(uid)
    fun console(uid: Long): String = DesktopMixerEngine.console(uid)
    fun resume(uid: Long) = DesktopMixerEngine.resume(uid)

    fun builtins(): String = DesktopMixerEngine.builtins()
    fun loadLibrary(path: String): String? = DesktopMixerEngine.loadLibrary(path)
    fun checkScript(source: String): String = DesktopMixerEngine.checkScript(source)
    fun renderTail(type: String, source: String, vars: Array<String>, values: FloatArray, rate: Int, seconds: Float, points: Int): FloatArray =
        DesktopMixerEngine.renderTail(type, source, vars, values, rate, seconds, points)
}

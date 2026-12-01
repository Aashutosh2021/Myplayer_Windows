package com.example.myplayer.ui.myplayer.audiolab

import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import kotlin.math.roundToInt

/**
 * Desktop RenderEffect cache stub for Compose Multiplatform.
 *
 * Compose Desktop applies blur directly via `Modifier.blur(radius)` rather than
 * native RenderEffect APIs, so [get] and [element] cleanly return `null`
 * while preserving the shared API surface and radius quantization helpers.
 */
object BlurEffectCache {
    fun get(
        radius: Float,
        tileMode: TileMode = TileMode.Clamp,
        allowLargeRadius: Boolean = false,
    ): RenderEffect? = null

    /** A blur on a specific element (such as a morphing header or backdrop). */
    fun element(
        radius: Float,
        tileMode: TileMode = TileMode.Clamp,
    ): RenderEffect? = null

    /** The radius [get] actually blurs by. */
    fun effectiveRadius(radius: Float, allowLargeRadius: Boolean = false): Float =
        radius.coerceAtLeast(0f)

    /** [radius] rounded to the quantization step, so a cache keyed on it matches. */
    fun quantize(radius: Float): Float {
        if (radius <= 0f) return 0f
        val quant = when {
            radius <= 16f -> 0.5f
            radius <= 32f -> 1.0f
            radius <= 64f -> 2.0f
            else -> 4.0f
        }
        return (radius / quant).roundToInt().coerceAtLeast(1) * quant
    }

    /** Clears any cached effects when the UI hides. */
    fun clear() {}
}

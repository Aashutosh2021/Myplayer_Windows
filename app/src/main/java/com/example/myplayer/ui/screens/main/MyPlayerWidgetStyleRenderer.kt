package com.example.myplayer.ui.screens.main

import androidx.compose.ui.graphics.Color
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.util.Collections
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min

data class DesktopWidgetPalette(
    val accent: Color,
    val cardStart: Color,
    val cardEnd: Color
) {
    companion object {
        val Default = DesktopWidgetPalette(
            accent = Color(0xFFB39DDB),
            cardStart = Color(0xFF1E1730),
            cardEnd = Color(0xFF100E18)
        )
    }
}

/**
 * JVM/Desktop port of Android's `MyPlayerWidgetStyleRenderer.extractAccentColor` for
 * album-art-adaptive widget gradients, pastel accents, and circular progress colors.
 */
object MyPlayerWidgetStyleRenderer {

    private val paletteCache: MutableMap<String, DesktopWidgetPalette> = Collections.synchronizedMap(
        object : LinkedHashMap<String, DesktopWidgetPalette>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DesktopWidgetPalette>?): Boolean = size > 24
        }
    )

    fun extractPalette(artUri: String?, title: String? = null, artist: String? = null): DesktopWidgetPalette {
        val clean = artUri?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            paletteCache[clean]?.let { return it }
            val loaded = loadBufferedImage(clean)?.let { computePaletteFromImage(it) }
            if (loaded != null) {
                paletteCache[clean] = loaded
                return loaded
            }
        }
        val localArtFile = resolveAppArtCacheFile(clean, title, artist)
        if (localArtFile != null) {
            paletteCache[localArtFile.absolutePath]?.let { return it }
            val loaded = runCatching { ImageIO.read(localArtFile) }.getOrNull()?.let { computePaletteFromImage(it) }
            if (loaded != null) {
                paletteCache[localArtFile.absolutePath] = loaded
                return loaded
            }
        }
        return DesktopWidgetPalette.Default
    }

    private fun loadBufferedImage(uriOrPath: String): BufferedImage? = runCatching {
        when {
            uriOrPath.startsWith("http://", true) || uriOrPath.startsWith("https://", true) -> {
                URI(uriOrPath).toURL().openConnection().apply {
                    connectTimeout = 2000
                    readTimeout = 2500
                }.getInputStream().use { ImageIO.read(it) }
            }
            uriOrPath.startsWith("file://", true) -> ImageIO.read(File(URI(uriOrPath)))
            else -> File(uriOrPath).takeIf { it.isFile }?.let { ImageIO.read(it) }
        }
    }.getOrNull()

    private fun resolveAppArtCacheFile(artUri: String, title: String?, artist: String?): File? {
        val filesDir = File(System.getProperty("user.home"), ".myplayer/files/artwork")
        if (!filesDir.isDirectory) return null
        val ytId = Regex("/vi/([a-zA-Z0-9_-]{11})/").find(artUri)?.groupValues?.getOrNull(1)
        if (ytId != null) {
            File(filesDir, "$ytId.jpg").takeIf { it.isFile && it.length() > 512L }?.let { return it }
        }
        return null
    }

    internal fun computePaletteFromImage(source: BufferedImage): DesktopWidgetPalette {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return DesktopWidgetPalette.Default

        val stepX = max(1, w / 24)
        val stepY = max(1, h / 24)
        var bestR = 179
        var bestG = 157
        var bestB = 219
        var bestScore = -1f
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val rgb = source.getRGB(x, y)
                val r = (rgb ushr 16) and 0xFF
                val g = (rgb ushr 8) and 0xFF
                val b = rgb and 0xFF
                sumR += r
                sumG += g
                sumB += b
                count++

                val maxC = max(r, max(g, b)) / 255f
                val minC = min(r, min(g, b)) / 255f
                val lum = (maxC + minC) * 0.5f
                val sat = if (maxC == minC) 0f else (maxC - minC) / (1f - kotlin.math.abs(2f * lum - 1f)).coerceAtLeast(0.01f)
                val score = sat * 2.2f + (if (lum in 0.25f..0.78f) 1.0f else 0.2f)
                if (score > bestScore) {
                    bestScore = score
                    bestR = r
                    bestG = g
                    bestB = b
                }
                x += stepX
            }
            y += stepY
        }

        if (bestScore < 0.2f && count > 0) {
            bestR = (sumR / count).toInt()
            bestG = (sumG / count).toInt()
            bestB = (sumB / count).toInt()
        }

        // Lift accent toward pastel high contrast against deep frosted backdrops
        val accent = Color(
            red = ((bestR * 0.65f + 255f * 0.35f) / 255f).coerceIn(0.45f, 0.96f),
            green = ((bestG * 0.65f + 255f * 0.35f) / 255f).coerceIn(0.45f, 0.96f),
            blue = ((bestB * 0.65f + 255f * 0.35f) / 255f).coerceIn(0.45f, 0.96f),
            alpha = 1f
        )

        val avgR = if (count > 0) (sumR / count).toInt() else bestR
        val avgG = if (count > 0) (sumG / count).toInt() else bestG
        val avgB = if (count > 0) (sumB / count).toInt() else bestB

        val cardStart = Color(
            red = (avgR * 0.32f / 255f).coerceIn(0.06f, 0.30f),
            green = (avgG * 0.32f / 255f).coerceIn(0.06f, 0.30f),
            blue = (avgB * 0.32f / 255f).coerceIn(0.07f, 0.32f),
            alpha = 0.96f
        )
        val cardEnd = Color(
            red = (avgR * 0.16f / 255f).coerceIn(0.04f, 0.18f),
            green = (avgG * 0.16f / 255f).coerceIn(0.04f, 0.18f),
            blue = (avgB * 0.16f / 255f).coerceIn(0.05f, 0.20f),
            alpha = 0.98f
        )
        return DesktopWidgetPalette(accent = accent, cardStart = cardStart, cardEnd = cardEnd)
    }
}

package com.example.myplayer.ui.theme

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.LinkedHashMap
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Port of BitChord-PC's `artworkColor.ts` result.
 */
data class BitChordArtworkColor(
    val background: Color,
    val dark: Boolean,
    val accent: Color?
)

/**
 * Port of BitChord-PC's `meshPalette.ts` reduced 3-colour Apple TV mood palette.
 */
data class BitChordMeshTrio(
    val deep: Color,
    val prim: Color,
    val acc: Color
)

val BIT_CHORD_FALLBACK_TRIO = BitChordMeshTrio(
    deep = Color(0.07f, 0.07f, 0.085f),
    prim = Color(0.16f, 0.16f, 0.19f),
    acc = Color(0.28f, 0.28f, 0.33f)
)

const val BIT_CHORD_MESH_GRID = 4
private const val MAX_PALETTE_CACHE = 48
private const val IMAGE_IO_TIMEOUT_MS = 4000

private class BoundedLruCache<V>(private val maxEntries: Int = MAX_PALETTE_CACHE) {
    private val map = object : LinkedHashMap<String, V>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(key: String): V? = map[key]

    @Synchronized
    fun put(key: String, value: V) {
        map[key] = value
    }
}

private val artworkColorCache = BoundedLruCache<BitChordArtworkColor>()
private val trioCache = BoundedLruCache<BitChordMeshTrio>()
private val meshGridCache = BoundedLruCache<List<Color>>()

private fun clampFloat(v: Float, lo: Float, hi: Float): Float =
    if (v < lo) lo else if (v > hi) hi else v

private fun rgbToHsl(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val l = (maxC + minC) * 0.5f
    val d = maxC - minC
    if (d < 1e-4f) return Triple(0f, 0f, l)
    val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
    val h = when (maxC) {
        r -> ((g - b) / d + if (g < b) 6f else 0f) / 6f
        g -> ((b - r) / d + 2f) / 6f
        else -> ((r - g) / d + 4f) / 6f
    }
    return Triple(h, s, l)
}

private fun hslToRgb(h: Float, s: Float, l: Float): Color {
    if (s <= 1e-4f) return Color(l, l, l)
    val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
    val p = 2f * l - q
    fun hue(t: Float): Float {
        val x = when {
            t < 0f -> t + 1f
            t > 1f -> t - 1f
            else -> t
        }
        return when {
            x < 1f / 6f -> p + (q - p) * 6f * x
            x < 0.5f -> q
            x < 2f / 3f -> p + (q - p) * (2f / 3f - x) * 6f
            else -> p
        }
    }
    return Color(
        red = clampFloat(hue(h + 1f / 3f), 0f, 1f),
        green = clampFloat(hue(h), 0f, 1f),
        blue = clampFloat(hue(h - 1f / 3f), 0f, 1f)
    )
}

/** Shapes an HSL colour so perceptual Rec.709 luminance stays consistent across hues. */
private fun shapeHsl(h: Float, s: Float, targetLuma: Float): Color {
    var l = targetLuma
    var rgb = hslToRgb(h, s, l)
    val y = 0.2126f * rgb.red + 0.7152f * rgb.green + 0.0722f * rgb.blue
    if (y > 1e-4f) {
        l = clampFloat(l + (targetLuma - y) * 0.75f, 0.05f, 0.72f)
        rgb = hslToRgb(h, s, l)
    }
    return rgb
}

private fun shapeGridCell(r: Float, g: Float, b: Float): Color {
    val gray = 0.2126f * r + 0.7152f * g + 0.0722f * b
    val sr = gray + (r - gray) * 1.3f
    val sg = gray + (g - gray) * 1.3f
    val sb = gray + (b - gray) * 1.3f
    val luminance = gray / 255f
    val k = if (luminance > 0.38f) 0.38f / luminance else 1f
    val cr = (sr * k).roundToInt().coerceIn(0, 255)
    val cg = (sg * k).roundToInt().coerceIn(0, 255)
    val cb = (sb * k).roundToInt().coerceIn(0, 255)
    return Color(red = cr, green = cg, blue = cb)
}

private fun downsampleToPixels(image: BufferedImage, side: Int): IntArray {
    val scaled = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
    val g2d = scaled.createGraphics()
    try {
        g2d.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_BILINEAR
        )
        g2d.drawImage(image, 0, 0, side, side, null)
    } finally {
        g2d.dispose()
    }
    return scaled.getRGB(0, 0, side, side, null, 0, side)
}

/**
 * Pure-Kotlin port of BitChord-PC's `artworkColor.ts` `measure()`.
 * Expects ARGB `0xAARRGGBB` pixels (typically from an 8×8 downsample).
 */
fun extractArtworkColorFromPixels(pixels: IntArray): BitChordArtworkColor {
    if (pixels.isEmpty()) {
        return BitChordArtworkColor(
            background = Color(0xFF1F1F1F),
            dark = true,
            accent = null
        )
    }
    var sumR = 0.0
    var sumG = 0.0
    var sumB = 0.0
    var bestScore = 0.0
    var bestRgb: IntArray? = null

    for (argb in pixels) {
        val pr = (argb shr 16) and 0xFF
        val pg = (argb shr 8) and 0xFF
        val pb = argb and 0xFF
        sumR += pr
        sumG += pg
        sumB += pb

        val maxC = max(pr, max(pg, pb))
        val minC = min(pr, min(pg, pb))
        val chroma = maxC - minC
        val luma = 0.2126 * pr + 0.7152 * pg + 0.0722 * pb
        if (chroma >= 24 && luma in 28.0..232.0) {
            val score = chroma * (1.0 - abs(luma - 130.0) / 160.0)
            if (score > bestScore) {
                bestScore = score
                bestRgb = intArrayOf(pr, pg, pb)
            }
        }
    }

    val n = pixels.size.toDouble()
    val r = sumR / n
    val g = sumG / n
    val b = sumB / n
    val avgChroma = max(r, max(g, b)) - min(r, min(g, b))
    val accent = when {
        bestRgb != null -> Color(bestRgb[0], bestRgb[1], bestRgb[2])
        avgChroma >= 20.0 -> Color(
            red = r.roundToInt().coerceIn(0, 255),
            green = g.roundToInt().coerceIn(0, 255),
            blue = b.roundToInt().coerceIn(0, 255)
        )
        else -> null
    }

    val luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
    val dark = luminance < 0.6
    val k = if (dark) min(1.0, 0.55 / max(luminance, 0.05)) * 0.6 else 1.0
    fun scale(v: Double): Int =
        (if (dark) min(v * k, 90.0) else v).roundToInt().coerceIn(0, 255)

    return BitChordArtworkColor(
        background = Color(scale(r), scale(g), scale(b)),
        dark = dark,
        accent = accent
    )
}

fun extractArtworkColor(image: BufferedImage): BitChordArtworkColor =
    extractArtworkColorFromPixels(downsampleToPixels(image, 8))

/**
 * Pure-Kotlin port of BitChord-PC's `meshPalette.ts` `trioFromPixels()`.
 * Expects ARGB `0xAARRGGBB` pixels (typically from a 24×24 downsample).
 */
fun extractMeshTrioFromPixels(pixels: IntArray): BitChordMeshTrio {
    if (pixels.isEmpty()) return BIT_CHORD_FALLBACK_TRIO

    val binCount = 12
    val binW = DoubleArray(binCount)
    val binR = DoubleArray(binCount)
    val binG = DoubleArray(binCount)
    val binB = DoubleArray(binCount)

    var sumR = 0.0
    var sumG = 0.0
    var sumB = 0.0
    var sumL = 0.0
    var sumS = 0.0
    var count = 0

    for (argb in pixels) {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val (h, s, l) = rgbToHsl(r, g, b)
        sumR += r
        sumG += g
        sumB += b
        sumL += l
        sumS += s
        count++

        val midtone = sin(PI * l.toDouble())
        val w = s.toDouble() * s.toDouble() * midtone
        if (w > 0.008) {
            val idx = (h * binCount).toInt().coerceIn(0, binCount - 1)
            binW[idx] += w
            binR[idx] += r * w
            binG[idx] += g * w
            binB[idx] += b * w
        }
    }

    if (count == 0) return BIT_CHORD_FALLBACK_TRIO

    val avgL = (sumL / count).toFloat()
    val avgS = (sumS / count).toFloat()
    var bestIdx = 0
    for (i in 1 until binCount) {
        if (binW[i] > binW[bestIdx]) bestIdx = i
    }
    val bestW = binW[bestIdx]

    // Achromatic / black-and-white cover guard.
    if (bestW / count < 0.012 || avgS < 0.08f) {
        val (nh, ns, _) = rgbToHsl(
            (sumR / count).toFloat(),
            (sumG / count).toFloat(),
            (sumB / count).toFloat()
        )
        val s = min(ns, 0.07f)
        val k = if (avgL < 0.18f) 0.78f else 1f
        return BitChordMeshTrio(
            deep = hslToRgb(nh, s, 0.08f * k),
            prim = hslToRgb(nh, s, 0.17f * k),
            acc = hslToRgb(nh, s, 0.30f * k)
        )
    }

    val (ph, ps, pl) = rgbToHsl(
        (binR[bestIdx] / bestW).toFloat(),
        (binG[bestIdx] / bestW).toFloat(),
        (binB[bestIdx] / bestW).toFloat()
    )

    // Pick a distinct harmonious secondary hue (>= 60° away) if prominent enough; else analogous shift.
    var secondIdx = -1
    for (i in 0 until binCount) {
        val rawDist = abs(i - bestIdx)
        val dist = min(rawDist, binCount - rawDist)
        if (dist < 2) continue
        if (binW[i] >= bestW * 0.25 && (secondIdx == -1 || binW[i] > binW[secondIdx])) {
            secondIdx = i
        }
    }

    val (ah, asat, al) = if (secondIdx != -1) {
        val sw = binW[secondIdx]
        rgbToHsl(
            (binR[secondIdx] / sw).toFloat(),
            (binG[secondIdx] / sw).toFloat(),
            (binB[secondIdx] / sw).toFloat()
        )
    } else {
        Triple((ph + 0.06f) % 1f, ps, pl)
    }

    val darkScale = if (avgL < 0.18f) 0.72f + (avgL / 0.18f) * 0.28f else 1f
    return BitChordMeshTrio(
        deep = shapeHsl(ph, clampFloat(ps * 0.85f, 0.24f, 0.58f), clampFloat(0.08f + pl * 0.05f, 0.07f, 0.12f) * darkScale),
        prim = shapeHsl(ph, clampFloat(ps * 1.12f, 0.42f, 0.76f), clampFloat(0.18f + pl * 0.10f, 0.17f, 0.27f) * darkScale),
        acc = shapeHsl(ah, clampFloat(asat * 1.18f, 0.48f, 0.84f), clampFloat(0.28f + al * 0.12f, 0.28f, 0.40f) * darkScale)
    )
}

fun extractMeshTrio(image: BufferedImage): BitChordMeshTrio =
    extractMeshTrioFromPixels(downsampleToPixels(image, 24))

/**
 * Pure-Kotlin port of BitChord-PC's `meshPalette.ts` 4×4 spatial average grid
 * from a 12×12 (`GRID * 3`) ARGB pixel array, with 1.3× saturation boost and 0.38 luma clamp.
 */
fun extractMeshGridFromPixels(pixels: IntArray, side: Int = BIT_CHORD_MESH_GRID * 3): List<Color> {
    if (pixels.isEmpty() || side < BIT_CHORD_MESH_GRID) {
        return List(BIT_CHORD_MESH_GRID * BIT_CHORD_MESH_GRID) { BIT_CHORD_FALLBACK_TRIO.deep }
    }
    val cellStep = side / BIT_CHORD_MESH_GRID
    val cells = ArrayList<Color>(BIT_CHORD_MESH_GRID * BIT_CHORD_MESH_GRID)
    for (row in 0 until BIT_CHORD_MESH_GRID) {
        for (col in 0 until BIT_CHORD_MESH_GRID) {
            var sumR = 0f
            var sumG = 0f
            var sumB = 0f
            var n = 0
            val yStart = row * cellStep
            val xStart = col * cellStep
            for (y in yStart until (yStart + cellStep).coerceAtMost(side)) {
                for (x in xStart until (xStart + cellStep).coerceAtMost(side)) {
                    val idx = y * side + x
                    if (idx < pixels.size) {
                        val argb = pixels[idx]
                        sumR += (argb shr 16) and 0xFF
                        sumG += (argb shr 8) and 0xFF
                        sumB += argb and 0xFF
                        n++
                    }
                }
            }
            if (n > 0) {
                cells.add(shapeGridCell(sumR / n, sumG / n, sumB / n))
            } else {
                cells.add(BIT_CHORD_FALLBACK_TRIO.deep)
            }
        }
    }
    return cells
}

fun extractMeshGrid(image: BufferedImage): List<Color> {
    val side = BIT_CHORD_MESH_GRID * 3
    return extractMeshGridFromPixels(downsampleToPixels(image, side), side)
}

fun cachedBitChordArtworkColor(artUri: String?): BitChordArtworkColor? =
    artUri?.takeIf { it.isNotBlank() }?.let { artworkColorCache.get(it) }

fun cachedBitChordTrio(artUri: String?): BitChordMeshTrio? =
    artUri?.takeIf { it.isNotBlank() }?.let { trioCache.get(it) }

fun cachedBitChordMeshGrid(artUri: String?): List<Color>? =
    artUri?.takeIf { it.isNotBlank() }?.let { meshGridCache.get(it) }

suspend fun loadBitChordArtworkColor(artUri: String?): BitChordArtworkColor? {
    val key = artUri?.takeIf { it.isNotBlank() } ?: return null
    artworkColorCache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
        val img = loadBufferedImage(key) ?: return@withContext null
        extractArtworkColor(img).also { artworkColorCache.put(key, it) }
    }
}

suspend fun loadBitChordTrio(artUri: String?): BitChordMeshTrio {
    val key = artUri?.takeIf { it.isNotBlank() } ?: return BIT_CHORD_FALLBACK_TRIO
    trioCache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
        val img = loadBufferedImage(key) ?: return@withContext BIT_CHORD_FALLBACK_TRIO
        extractMeshTrio(img).also { trioCache.put(key, it) }
    }
}

suspend fun loadBitChordMeshGrid(artUri: String?): List<Color>? {
    val key = artUri?.takeIf { it.isNotBlank() } ?: return null
    meshGridCache.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
        val img = loadBufferedImage(key) ?: return@withContext null
        extractMeshGrid(img).also { meshGridCache.put(key, it) }
    }
}

/**
 * Snaps remote Google/YouTube artwork URLs to small cached thumbnails so palette extraction
 * avoids downloading and decoding megapixel cover images just to downsample to 24×24.
 */
internal fun smallArtworkUrlForPalette(artUri: String): String {
    if (!artUri.startsWith("http://", ignoreCase = true) && !artUri.startsWith("https://", ignoreCase = true)) {
        return artUri
    }
    if (artUri.contains("googleusercontent.com", ignoreCase = true) || artUri.contains("ggpht.com", ignoreCase = true)) {
        val base = artUri.substringBeforeLast("=")
        if (base != artUri && artUri.contains("=w", ignoreCase = true)) {
            return "$base=w120-h120-l90-rj"
        }
    }
    if (artUri.contains("ytimg.com/vi/", ignoreCase = true)) {
        return artUri
            .replace("/maxresdefault.jpg", "/default.jpg", ignoreCase = true)
            .replace("/sddefault.jpg", "/default.jpg", ignoreCase = true)
            .replace("/hqdefault.jpg", "/default.jpg", ignoreCase = true)
            .replace("/mqdefault.jpg", "/default.jpg", ignoreCase = true)
    }
    return artUri
}

private fun loadBufferedImage(artUri: String): BufferedImage? = runCatching {
    val resolvedUri = smallArtworkUrlForPalette(artUri)
    when {
        resolvedUri.startsWith("http://", ignoreCase = true) ||
            resolvedUri.startsWith("https://", ignoreCase = true) -> {
            val conn = (URI(resolvedUri).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = IMAGE_IO_TIMEOUT_MS
                readTimeout = IMAGE_IO_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MyPlayer-Desktop")
            }
            try {
                conn.inputStream.use { ImageIO.read(it) }
            } finally {
                conn.disconnect()
            }
        }
        artUri.startsWith("file://", ignoreCase = true) -> {
            val file = File(URI(artUri))
            if (file.isFile) ImageIO.read(file) else null
        }
        else -> {
            val file = File(artUri)
            if (file.isFile) ImageIO.read(file) else null
        }
    }
}.getOrNull()

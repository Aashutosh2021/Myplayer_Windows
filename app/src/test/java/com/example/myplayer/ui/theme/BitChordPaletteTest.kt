package com.example.myplayer.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BitChordPaletteTest {

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun luma(color: Color): Float =
        0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue

    private fun chroma(color: Color): Float =
        maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)

    @Test
    fun extractArtworkColor_vibrantDarkCover_extractsAccentAndCapsBackground() {
        // Mostly saturated teal/cyan cover with moderate brightness -> dark=true, channels capped <= 90
        val pixels = IntArray(64) { i ->
            if (i < 48) argb(18, 120, 140) else argb(240, 80, 100)
        }
        val result = extractArtworkColorFromPixels(pixels)
        assertTrue(result.dark)
        assertNotNull(result.accent)
        assertTrue((result.background.red * 255f) <= 90.5f)
        assertTrue((result.background.green * 255f) <= 90.5f)
        assertTrue((result.background.blue * 255f) <= 90.5f)
        assertTrue(chroma(result.accent!!) > 0.3f)
    }

    @Test
    fun extractArtworkColor_brightCover_isNotDark() {
        val pixels = IntArray(64) { argb(245, 240, 235) }
        val result = extractArtworkColorFromPixels(pixels)
        assertFalse(result.dark)
    }

    @Test
    fun extractMeshTrio_emptyPixels_returnsFallback() {
        assertEquals(BIT_CHORD_FALLBACK_TRIO, extractMeshTrioFromPixels(IntArray(0)))
    }

    @Test
    fun extractMeshTrio_vibrantFramedCover_extractsSaturatedPrimaryAndSecondary() {
        // 60% white border, 25% warm gold, 15% crimson
        val pixels = IntArray(100) { i ->
            when {
                i < 60 -> argb(252, 252, 252)
                i < 85 -> argb(230, 175, 45)
                else -> argb(205, 42, 78)
            }
        }
        val trio = extractMeshTrioFromPixels(pixels)
        assertTrue(chroma(trio.prim) > 0.18f)
        assertTrue(chroma(trio.acc) > 0.20f)
        assertTrue(luma(trio.deep) < 0.20f)
        assertTrue(luma(trio.acc) > luma(trio.prim))
        assertTrue(trio.prim.red > trio.prim.blue)
        assertTrue(trio.acc.red > trio.acc.green * 1.4f)
    }

    @Test
    fun extractMeshTrio_achromaticBlackAndWhiteCover_staysNeutral() {
        val pixels = IntArray(100) { i ->
            if (i < 50) argb(30, 30, 30) else argb(210, 210, 210)
        }
        val trio = extractMeshTrioFromPixels(pixels)
        assertTrue(chroma(trio.deep) < 0.03f)
        assertTrue(chroma(trio.prim) < 0.03f)
        assertTrue(chroma(trio.acc) < 0.04f)
    }

    @Test
    fun extractMeshGrid_returns16CellsAndClampsBrightLuminance() {
        // 12x12 bright white/yellow grid -> 16 cells, each luminance clamped <= ~0.38
        val side = BIT_CHORD_MESH_GRID * 3
        val pixels = IntArray(side * side) { i ->
            if (i % 2 == 0) argb(255, 255, 240) else argb(255, 200, 60)
        }
        val cells = extractMeshGridFromPixels(pixels, side)
        assertEquals(16, cells.size)
        cells.forEach { cell ->
            assertTrue("Cell luma ${luma(cell)} should be clamped <= 0.42", luma(cell) <= 0.42f)
        }
    }

    @Test
    fun smallArtworkUrlForPalette_snapsGoogleAndYouTubeThumbnails() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj",
            smallArtworkUrlForPalette("https://lh3.googleusercontent.com/abc=w1200-h1200-l90-rj")
        )
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg",
            smallArtworkUrlForPalette("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg")
        )
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/default.jpg",
            smallArtworkUrlForPalette("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
        )
        assertEquals(
            "https://example.com/custom.png",
            smallArtworkUrlForPalette("https://example.com/custom.png")
        )
    }
}

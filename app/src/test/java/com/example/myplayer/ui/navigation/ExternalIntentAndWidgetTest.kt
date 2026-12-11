package com.example.myplayer.ui.navigation

import com.example.myplayer.ui.screens.main.DesktopFloatingWidgetStyle
import com.example.myplayer.ui.screens.main.DesktopWidgetPalette
import com.example.myplayer.ui.screens.main.MyPlayerWidgetStyleRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage

class ExternalIntentAndWidgetTest {

    @Test
    fun externalIntentParser_handlesDeepLinksYouTubeAndAudioFiles() {
        val deepLink = ExternalIntentParser.parseArgument("myplayer://audiolab/eq10")
        assertTrue(deepLink is ParsedExternalIntent.MyPlayerDeepLink)

        val ytWatch = ExternalIntentParser.parseArgument("https://music.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals(ParsedExternalIntent.YouTubeVideo("dQw4w9WgXcQ"), ytWatch)

        val ytShort = ExternalIntentParser.parseArgument("https://youtu.be/dQw4w9WgXcQ?t=12")
        assertEquals(ParsedExternalIntent.YouTubeVideo("dQw4w9WgXcQ"), ytShort)

        val localFlac = ExternalIntentParser.parseArgument("C:\\Music\\Track 01.flac")
        assertTrue(localFlac is ParsedExternalIntent.LocalAudioFile)

        val batch = ExternalIntentParser.parseArgs(
            arrayOf("--flag", "myplayer://nowplaying", "D:\\Songs\\demo.mp3")
        )
        assertEquals(2, batch.size)
    }

    @Test
    fun desktopFloatingWidgetStyle_cyclesAllThreeLayouts() {
        assertEquals(DesktopFloatingWidgetStyle.SQUARE_2X2, DesktopFloatingWidgetStyle.PILL_4X1.next())
        assertEquals(DesktopFloatingWidgetStyle.WIDE_4X2, DesktopFloatingWidgetStyle.SQUARE_2X2.next())
        assertEquals(DesktopFloatingWidgetStyle.PILL_4X1, DesktopFloatingWidgetStyle.WIDE_4X2.next())
        assertEquals(DesktopFloatingWidgetStyle.PILL_4X1, DesktopFloatingWidgetStyle.fromKey("pill"))
        assertEquals(DesktopFloatingWidgetStyle.WIDE_4X2, DesktopFloatingWidgetStyle.fromKey("unknown"))
    }

    @Test
    fun widgetStyleRenderer_extractsVibrantAdaptivePaletteFromImage() {
        val img = BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 32) {
            for (x in 0 until 32) {
                img.setRGB(x, y, 0xE63946) // vibrant crimson coral
            }
        }
        val palette = MyPlayerWidgetStyleRenderer.computePaletteFromImage(img)
        assertNotEquals(DesktopWidgetPalette.Default.accent, palette.accent)
        assertTrue(palette.accent.red > palette.accent.blue)
    }
}

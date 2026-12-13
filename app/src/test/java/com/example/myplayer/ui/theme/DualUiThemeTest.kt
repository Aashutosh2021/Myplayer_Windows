package com.example.myplayer.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DualUiThemeTest {

    @Test
    fun appUiThemeFromKey_resolvesKnownAndFallsBackToOriginal() {
        assertEquals(AppUiTheme.ORIGINAL, AppUiTheme.fromKey("original"))
        assertEquals(AppUiTheme.CRIMSON_POSTER, AppUiTheme.fromKey("crimson_poster"))
        assertEquals(AppUiTheme.CRIMSON_POSTER, AppUiTheme.fromKey("CRIMSON_POSTER"))
        assertEquals(AppUiTheme.ORIGINAL, AppUiTheme.fromKey("liquid_glass"))
        assertFalse(ThemeState.LIQUID_GLASS_UI_ENABLED)
        assertEquals(AppUiTheme.ORIGINAL, AppUiTheme.fromKey("unknown"))
        assertEquals(AppUiTheme.ORIGINAL, AppUiTheme.fromKey(null))
    }

    @Test
    fun themeState_crimsonUiEnforcesLightModeOnlyAndAdaptsColorTokensCleanly() {
        val prevDark = ThemeState.isDarkMode
        val prevTheme = ThemeState.uiTheme
        val prevUiCallback = ThemeState.onUiThemeChanged
        val prevDarkCallback = ThemeState.onThemeChanged
        val uiCallbackEvents = mutableListOf<AppUiTheme>()
        val darkCallbackEvents = mutableListOf<Boolean>()
        try {
            ThemeState.uiTheme = AppUiTheme.ORIGINAL
            ThemeState.isDarkMode = true
            ThemeState.onUiThemeChanged = { uiCallbackEvents += it }
            ThemeState.onThemeChanged = { darkCallbackEvents += it }

            // Re-selecting the current theme must not re-fire persistence callbacks
            ThemeState.setUiTheme(AppUiTheme.ORIGINAL)
            assertFalse(ThemeState.isCrimsonTheme)
            assertTrue(ThemeState.effectiveDarkMode)
            assertTrue(uiCallbackEvents.isEmpty())

            // Switching to Crimson UI must automatically force Light Mode (Dark Mode removed from Crimson UI)
            ThemeState.setUiTheme(AppUiTheme.CRIMSON_POSTER)
            assertTrue(ThemeState.isCrimsonTheme)
            assertFalse(ThemeState.isDarkMode)
            assertFalse(ThemeState.effectiveDarkMode)
            assertEquals(listOf(AppUiTheme.CRIMSON_POSTER), uiCallbackEvents)
            assertEquals(listOf(false), darkCallbackEvents)
            assertEquals(CrimsonHeroRed, Primary)
            assertEquals(CrimsonDayBg, Background)
            assertEquals(CrimsonDayInk, Outline)

            // Trying to enable Dark Mode while Crimson UI is active must keep Light Mode locked
            ThemeState.setDark(true)
            assertFalse(ThemeState.isDarkMode)
            assertFalse(ThemeState.effectiveDarkMode)
            ThemeState.toggle()
            assertFalse(ThemeState.isDarkMode)
            assertFalse(ThemeState.effectiveDarkMode)

            // With Liquid Glass UI temporarily disabled, toggling from Crimson UI returns directly to Original UI
            ThemeState.toggleUiTheme()
            assertEquals(AppUiTheme.ORIGINAL, ThemeState.uiTheme)
            assertFalse(ThemeState.isLiquidGlassTheme)
            assertFalse(ThemeState.isCrimsonTheme)

            // Explicitly requesting LIQUID_GLASS while disabled falls back to ORIGINAL
            ThemeState.setUiTheme(AppUiTheme.LIQUID_GLASS)
            assertEquals(AppUiTheme.ORIGINAL, ThemeState.uiTheme)
            assertFalse(ThemeState.isLiquidGlassTheme)

            ThemeState.setDark(true)
            assertTrue(ThemeState.isDarkMode)
            assertTrue(ThemeState.effectiveDarkMode)
            assertEquals(listOf(AppUiTheme.CRIMSON_POSTER, AppUiTheme.ORIGINAL), uiCallbackEvents)
        } finally {
            ThemeState.onUiThemeChanged = prevUiCallback
            ThemeState.onThemeChanged = prevDarkCallback
            ThemeState.isDarkMode = prevDark
            ThemeState.uiTheme = prevTheme
        }
    }

    @Test
    fun crimsonPosterBlock_exposesLightOnlyMultiColorNeoBrutalistBands() {
        val dayBgs = (0..6).map { crimsonPosterBlock(it).bg }
        assertEquals(7, dayBgs.distinct().size)
        assertEquals(CrimsonHeroRed, dayBgs[0])
        assertEquals(CrimsonEmerald, dayBgs[1])
        assertEquals(CrimsonRoyalBlue, dayBgs[2])
        assertEquals(CrimsonGold, dayBgs[3])
        assertEquals(CrimsonMagenta, dayBgs[4])
        assertEquals(CrimsonTeal, dayBgs[5])
        assertEquals(CrimsonDayBg, dayBgs[6])

        // Even if isDark=true is passed by a legacy caller, Crimson UI stays strictly Light Mode
        assertEquals(crimsonPosterBlock(0, isDark = false), crimsonPosterBlock(0, isDark = true))
        assertEquals(crimsonPosterBlock(0), crimsonPosterBlock(7))
    }

    @Test
    fun crimsonCustomPalette_serializeDeserializeAndInvalidInputResilience() {
        assertEquals("", CrimsonCustomPalette.Default.serialize())
        assertEquals(CrimsonCustomPalette.Default, CrimsonCustomPalette.deserialize(null))
        assertEquals(CrimsonCustomPalette.Default, CrimsonCustomPalette.deserialize(""))
        assertEquals(CrimsonCustomPalette.Default, CrimsonCustomPalette.deserialize("bad_token;b1=ZZZZZZ"))

        val custom = CrimsonCustomPalette(
            band1 = Color(0xFF112233),
            band2 = Color(0xFF223344),
            band3 = Color(0xFF334455),
            band4 = Color(0xFF445566),
            band5 = Color(0xFF556677),
            band6 = Color(0xFF667788),
            navBarBg = Color(0xFFAA1122),
            navBarActive = Color(0xFFBB2233),
            miniPlayerBg = Color(0xFFCC3344),
            canvasBg = Color(0xFFFAF0E6)
        )
        val encoded = custom.serialize()
        assertEquals(custom, CrimsonCustomPalette.deserialize(encoded))

        val partial = CrimsonCustomPalette.deserialize("nb=102030;unknown=123456;b1=INVALID")
        assertEquals(Color(0xFF102030), partial.navBarBg)
        assertEquals(CrimsonCustomPalette.Default.band1, partial.band1)
    }

    @Test
    fun themeState_customCrimsonColorsPropagateAndAutoContrastInk() {
        val prevPalette = ThemeState.crimsonPalette
        val prevTheme = ThemeState.uiTheme
        val prevCallback = ThemeState.onCrimsonPaletteChanged
        val paletteEvents = mutableListOf<CrimsonCustomPalette>()
        try {
            ThemeState.uiTheme = AppUiTheme.CRIMSON_POSTER
            ThemeState.crimsonPalette = CrimsonCustomPalette.Default
            ThemeState.onCrimsonPaletteChanged = { paletteEvents += it }

            val customBand1 = Color(0xFF00AAFF)
            val customNavBg = Color(0xFF222222)
            val customNavActive = Color(0xFFFFFF00)
            val customMini = Color(0xFF00FF88)
            val customCanvas = Color(0xFFF0F4FF)

            ThemeState.updateCrimsonColor(CrimsonColorSlot.BAND_1, customBand1)
            ThemeState.updateCrimsonColor(CrimsonColorSlot.NAV_BAR_BG, customNavBg)
            ThemeState.updateCrimsonColor(CrimsonColorSlot.NAV_BAR_ACTIVE, customNavActive)
            ThemeState.updateCrimsonColor(CrimsonColorSlot.MINI_PLAYER, customMini)
            ThemeState.updateCrimsonColor(CrimsonColorSlot.CANVAS_BG, customCanvas)

            assertEquals(customBand1, CrimsonHeroRed)
            assertEquals(customNavBg, CrimsonNavBarBg)
            assertEquals(customNavActive, CrimsonNavBarActiveBg)
            assertEquals(customMini, CrimsonMiniPlayerBg)
            assertEquals(customCanvas, CrimsonDayBg)
            assertEquals(customBand1, crimsonPosterBlock(0).bg)
            assertEquals(customCanvas, crimsonPosterBlock(6).bg)

            // Auto-contrast ink selects black ink on bright backgrounds and white on dark
            assertEquals(CrimsonDayInk, contrastInkFor(Color.White))
            assertEquals(CrimsonDayInk, contrastInkFor(customNavActive))
            assertEquals(Color.White, contrastInkFor(customNavBg))
            assertEquals(Color.White, contrastInkFor(Color.Black))

            // Color utilities: hex + HSV roundtrip
            assertEquals("#112233", colorToHex(Color(0xFF112233)))
            assertEquals(Color(0xFFABCDEF), parseHexColorOrNull("#abcdef"))
            assertNull(parseHexColorOrNull("#12345"))
            val (h, s, v) = colorToHsv(Color(0xFFFF0000))
            assertEquals(0f, h, 0.5f)
            assertEquals(1f, s, 0.01f)
            assertEquals(1f, v, 0.01f)
            assertEquals(Color(0xFFFF0000), Color.hsv(h, s, v))

            ThemeState.resetCrimsonPalette()
            assertEquals(CrimsonCustomPalette.Default, ThemeState.crimsonPalette)
            assertEquals(6, paletteEvents.size)
        } finally {
            ThemeState.onCrimsonPaletteChanged = prevCallback
            ThemeState.crimsonPalette = prevPalette
            ThemeState.uiTheme = prevTheme
        }
    }
}

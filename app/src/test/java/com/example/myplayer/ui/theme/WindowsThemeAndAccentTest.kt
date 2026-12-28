package com.example.myplayer.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.myplayer.ui.myplayer.MyPlayerAccentGreen
import com.example.myplayer.ui.myplayer.MyPlayerAccentOption
import com.example.myplayer.ui.myplayer.MyPlayerAppearanceThemeBridge
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WindowsThemeAndAccentTest {

    private var savedDarkMode = true
    private lateinit var savedUiTheme: AppUiTheme
    private lateinit var savedAccentOption: MyPlayerAccentOption

    @Before
    fun setUp() {
        savedDarkMode = ThemeState.isDarkMode
        savedUiTheme = ThemeState.uiTheme
        savedAccentOption = MyPlayerAppearanceThemeBridge.accentOption
    }

    @After
    fun tearDown() {
        ThemeState.isDarkMode = savedDarkMode
        ThemeState.uiTheme = savedUiTheme
        MyPlayerAppearanceThemeBridge.accentOption = savedAccentOption
    }

    @Test
    fun nightColorScheme_matchesBitChordDarkTokensWithReadableContrast() {
        ThemeState.isDarkMode = true
        ThemeState.uiTheme = AppUiTheme.ORIGINAL

        assertEquals(
            "Night primary must match BitChord dark key accent (#FA586A)",
            BitChordKeyColorDark,
            MyPlayerNightColorScheme.primary
        )
        assertEquals(
            "Night background must match BitChord dark page surface (#1F1F1F)",
            BitChordPageDark,
            MyPlayerNightColorScheme.background
        )
        assertTrue(
            "Night onPrimary must be bright white for button/label readability on key color",
            MyPlayerNightColorScheme.onPrimary.luminance() > 0.8f
        )
        assertTrue(
            "Night onBackground must be bright legible text on #1F1F1F",
            MyPlayerNightColorScheme.onBackground.luminance() > 0.7f
        )
        assertTrue(
            "Night onError must be bright white",
            MyPlayerNightColorScheme.onError.luminance() > 0.8f
        )
    }

    @Test
    fun accentOptions_removeNeonGreenAndMigrateLegacyPrefs() {
        val optionNames = MyPlayerAccentOption.entries.map { it.name }
        assertFalse(optionNames.contains("NEON_GREEN"))

        assertEquals(
            MyPlayerAccentOption.PURE_EDITORIAL,
            MyPlayerAppearanceThemeBridge.resolveOrMigrateAccent("NEON_GREEN")
        )
        assertEquals(
            MyPlayerAccentOption.PURE_EDITORIAL,
            MyPlayerAppearanceThemeBridge.resolveOrMigrateAccent(null)
        )
        assertEquals(
            MyPlayerAccentOption.PURE_EDITORIAL,
            MyPlayerAppearanceThemeBridge.resolveOrMigrateAccent("UNKNOWN_VALUE")
        )
        assertEquals(
            MyPlayerAccentOption.OCEAN_CYAN,
            MyPlayerAppearanceThemeBridge.resolveOrMigrateAccent("OCEAN_CYAN")
        )
    }

    @Test
    fun accentGreenToken_adaptsAcrossLightDarkAndCrimsonModes() {
        ThemeState.uiTheme = AppUiTheme.ORIGINAL
        MyPlayerAppearanceThemeBridge.accentOption = MyPlayerAccentOption.PURE_EDITORIAL

        ThemeState.isDarkMode = true
        assertEquals(MyPlayerAccentOption.PURE_EDITORIAL.color, MyPlayerAccentGreen)

        ThemeState.isDarkMode = false
        assertEquals(Color(0xFF17171C), MyPlayerAccentGreen)

        ThemeState.uiTheme = AppUiTheme.CRIMSON_POSTER
        assertEquals(CrimsonHeroRed, MyPlayerAccentGreen)
    }
}

package com.example.myplayer.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

// ── BitChord-PC Appearance & Full-Screen Player Modes ──
enum class BitChordThemeMode(val key: String, val label: String) {
    DARK("dark", "Dark"),
    SYSTEM("system", "System"),
    LIGHT("light", "Light");

    companion object {
        fun fromKey(key: String?): BitChordThemeMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DARK
    }
}

enum class BitChordFullScreenTheme(val key: String, val label: String) {
    SIMPLE("simple", "Simple"),
    GLASSY("glassy", "Glassy");

    companion object {
        fun fromKey(key: String?): BitChordFullScreenTheme =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SIMPLE
    }
}

// ── Tri-Mode UI Themes (Original UI, Neo-Brutalist Crimson Poster UI, Liquid Glass UI) ──
enum class AppUiTheme(
    val key: String,
    val displayName: String,
    val tagline: String
) {
    ORIGINAL(
        key = "original",
        displayName = "Original UI",
        tagline = "Signature smooth rounded glass (Light & Dark)"
    ),
    CRIMSON_POSTER(
        key = "crimson_poster",
        displayName = "Crimson UI",
        tagline = "Light-only Neo-Brutalist • Multi-color & sharp edges"
    ),
    LIQUID_GLASS(
        key = "liquid_glass",
        displayName = "Liquid Glass",
        tagline = "Optical Skiko glass • Live silk & prism rims"
    );

    companion object {
        fun fromKey(key: String?): AppUiTheme {
            val parsed = entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ORIGINAL
            return if (!ThemeState.LIQUID_GLASS_UI_ENABLED && parsed == LIQUID_GLASS) ORIGINAL else parsed
        }
    }
}

/**
 * Live ambient backdrops for the Liquid Glass 3rd UI Theme Mode.
 * Each preset pairs flowing silk/prism geometry with a matching luminous accent.
 */
enum class LiquidGlassBackdrop(
    val key: String,
    val displayName: String,
    val modeIndex: Int,
    val primaryAccent: Color,
    val swatchColors: List<Color>
) {
    EMERALD_SILK(
        key = "emerald_silk",
        displayName = "Emerald Silk",
        modeIndex = 0,
        primaryAccent = Color(0xFFFF6B2B),
        swatchColors = listOf(Color(0xFF041407), Color(0xFF15701A), Color(0xFFAEE85C))
    ),
    AMBER_SILK(
        key = "amber_silk",
        displayName = "Amber Silk",
        modeIndex = 1,
        primaryAccent = Color(0xFFFF7A2F),
        swatchColors = listOf(Color(0xFF1C0A02), Color(0xFFA8510F), Color(0xFFFFC75C))
    ),
    OBSIDIAN_PRISM(
        key = "obsidian_prism",
        displayName = "Obsidian Prism",
        modeIndex = 2,
        primaryAccent = Color(0xFFFF5A1F),
        swatchColors = listOf(Color(0xFF06070A), Color(0xFF1A1D26), Color(0xFFFF5A1F))
    );

    companion object {
        fun fromKey(key: String?): LiquidGlassBackdrop =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: EMERALD_SILK
    }
}

/**
 * Shared frame-synchronized state between [LiquidGlassBackdropLayer] and every
 * [Modifier.liquidGlassSurface] card/pill/dock on Windows Compose Desktop.
 */
object LiquidGlassClock {
    var phase by mutableFloatStateOf(0f)
    var screenWidthPx by mutableFloatStateOf(1280f)
    var screenHeightPx by mutableFloatStateOf(800f)
}

// ── Theme State Bridge (0ms instant sync across App, DataStore & SharedPreferences) ──
object ThemeState {
    /** Temporary feature gate disabling Liquid Glass UI mode across the app without removing code. */
    const val LIQUID_GLASS_UI_ENABLED = false

    private const val SYSTEM_DARK_CACHE_TTL_MS = 10_000L
    @Volatile private var cachedSystemDarkMode: Boolean = true
    @Volatile private var cachedSystemDarkModeAtMs: Long = 0L

    var isDarkMode by mutableStateOf(true)
    var themeMode by mutableStateOf(BitChordThemeMode.DARK)
    var fullScreenTheme by mutableStateOf(BitChordFullScreenTheme.SIMPLE)
    var uiTheme by mutableStateOf(AppUiTheme.ORIGINAL)
    var crimsonPalette by mutableStateOf(CrimsonCustomPalette.Default)
    var liquidGlassBackdrop by mutableStateOf(LiquidGlassBackdrop.EMERALD_SILK)
    var onThemeChanged: ((Boolean) -> Unit)? = null
    var onThemeModeChanged: ((BitChordThemeMode) -> Unit)? = null
    var onFullScreenThemeChanged: ((BitChordFullScreenTheme) -> Unit)? = null
    var onUiThemeChanged: ((AppUiTheme) -> Unit)? = null
    var onCrimsonPaletteChanged: ((CrimsonCustomPalette) -> Unit)? = null
    var onLiquidGlassBackdropChanged: ((LiquidGlassBackdrop) -> Unit)? = null

    /**
     * Checks the Windows registry (`AppsUseLightTheme`) safely with fallback `true` (dark).
     * Caches the result for 10 seconds to avoid spawning subprocesses during recompositions.
     */
    fun detectSystemDarkMode(): Boolean {
        val now = System.currentTimeMillis()
        if (cachedSystemDarkModeAtMs != 0L && now - cachedSystemDarkModeAtMs < SYSTEM_DARK_CACHE_TTL_MS) {
            return cachedSystemDarkMode
        }
        val detected = runCatching {
            val osName = System.getProperty("os.name").orEmpty()
            if (!osName.contains("win", ignoreCase = true)) {
                return@runCatching true
            }
            val process = ProcessBuilder(
                "reg", "query",
                "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                "/v", "AppsUseLightTheme"
            ).redirectErrorStream(true).start()
            val finished = process.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching true
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val match = Regex("""AppsUseLightTheme\s+REG_DWORD\s+0x([0-9a-fA-F]+)""").find(output)
            val value = match?.groupValues?.getOrNull(1)?.toIntOrNull(16)
            when (value) {
                0 -> true
                1 -> false
                else -> true
            }
        }.getOrDefault(true)
        cachedSystemDarkMode = detected
        cachedSystemDarkModeAtMs = now
        return detected
    }

    fun applyThemeMode(mode: BitChordThemeMode) {
        val modeChanged = themeMode != mode
        themeMode = mode
        val resolvedDark = when {
            isCrimsonTheme -> false
            isLiquidGlassTheme -> true
            mode == BitChordThemeMode.DARK -> true
            mode == BitChordThemeMode.LIGHT -> false
            else -> detectSystemDarkMode()
        }
        val darkChanged = isDarkMode != resolvedDark
        isDarkMode = resolvedDark
        if (modeChanged) onThemeModeChanged?.invoke(mode)
        if (darkChanged || modeChanged) onThemeChanged?.invoke(resolvedDark)
    }

    fun applyFullScreenTheme(mode: BitChordFullScreenTheme) {
        if (fullScreenTheme == mode) return
        fullScreenTheme = mode
        onFullScreenThemeChanged?.invoke(mode)
    }

    val isCrimsonTheme: Boolean
        get() = uiTheme == AppUiTheme.CRIMSON_POSTER

    val isLiquidGlassTheme: Boolean
        get() = LIQUID_GLASS_UI_ENABLED && uiTheme == AppUiTheme.LIQUID_GLASS

    /** Crimson UI is strictly Light Mode; Liquid Glass uses luminous dark-backdrop white ink. */
    val effectiveDarkMode: Boolean
        get() = when {
            uiTheme == AppUiTheme.CRIMSON_POSTER -> false
            isLiquidGlassTheme -> true
            else -> isDarkMode
        }

    /** Legacy Windows alias used by ThemeManager.isDark callers. */
    val isDark: Boolean
        get() = effectiveDarkMode

    fun toggle() {
        if (isCrimsonTheme) {
            if (isDarkMode) {
                isDarkMode = false
                onThemeChanged?.invoke(false)
            }
            return
        }
        val next = !isDarkMode
        isDarkMode = next
        onThemeChanged?.invoke(next)
    }

    fun setDark(enabled: Boolean) {
        val resolved = if (isCrimsonTheme) false else enabled
        if (isDarkMode == resolved) return
        isDarkMode = resolved
        onThemeChanged?.invoke(resolved)
    }

    @JvmName("applyDarkMode")
    fun setDarkMode(enabled: Boolean) = setDark(enabled)

    @JvmName("applyUiTheme")
    fun setUiTheme(theme: AppUiTheme) {
        val targetTheme = if (!LIQUID_GLASS_UI_ENABLED && theme == AppUiTheme.LIQUID_GLASS) {
            AppUiTheme.ORIGINAL
        } else {
            theme
        }
        if (uiTheme == targetTheme) {
            if (targetTheme == AppUiTheme.CRIMSON_POSTER && isDarkMode) {
                isDarkMode = false
                onThemeChanged?.invoke(false)
            } else if (LIQUID_GLASS_UI_ENABLED && targetTheme == AppUiTheme.LIQUID_GLASS && !isDarkMode) {
                isDarkMode = true
                onThemeChanged?.invoke(true)
            }
            return
        }
        uiTheme = targetTheme
        if (targetTheme == AppUiTheme.CRIMSON_POSTER && isDarkMode) {
            isDarkMode = false
            onThemeChanged?.invoke(false)
        } else if (LIQUID_GLASS_UI_ENABLED && targetTheme == AppUiTheme.LIQUID_GLASS && !isDarkMode) {
            isDarkMode = true
            onThemeChanged?.invoke(true)
        }
        onUiThemeChanged?.invoke(targetTheme)
    }

    @JvmName("applyLiquidGlassBackdrop")
    fun setLiquidGlassBackdrop(backdrop: LiquidGlassBackdrop) {
        if (liquidGlassBackdrop == backdrop) return
        liquidGlassBackdrop = backdrop
        onLiquidGlassBackdropChanged?.invoke(backdrop)
    }

    fun toggleUiTheme() {
        val next = when (uiTheme) {
            AppUiTheme.ORIGINAL -> AppUiTheme.CRIMSON_POSTER
            AppUiTheme.CRIMSON_POSTER -> if (LIQUID_GLASS_UI_ENABLED) AppUiTheme.LIQUID_GLASS else AppUiTheme.ORIGINAL
            AppUiTheme.LIQUID_GLASS -> AppUiTheme.ORIGINAL
        }
        setUiTheme(next)
    }

    @JvmName("applyCrimsonPalette")
    fun setCrimsonPalette(palette: CrimsonCustomPalette) {
        if (crimsonPalette == palette) return
        crimsonPalette = palette
        onCrimsonPaletteChanged?.invoke(palette)
    }

    fun updateCrimsonColor(slot: CrimsonColorSlot, color: Color) {
        setCrimsonPalette(slot.write(crimsonPalette, color))
    }

    fun resetCrimsonPalette() {
        setCrimsonPalette(CrimsonCustomPalette.Default)
    }
}

// ── Inverting Day (Light) and Night (Dark) Legacy Reference Tokens ───────────
val CharcoalPrimary: Color get() = if (ThemeState.effectiveDarkMode) Color(0xFFFFFFFF) else Color(0xFF171C26)
val SlateSecondary: Color  get() = if (ThemeState.effectiveDarkMode) Color(0xFFA4AAB7) else Color(0xFF6C7689)
val SilverMuted: Color     get() = if (ThemeState.effectiveDarkMode) Color(0xFF7E8798) else Color(0xFFA4AAB7)
val PureWhite: Color       get() = if (ThemeState.effectiveDarkMode) Color(0xFF14171F) else Color(0xFFFFFFFF)
val SoftGraySurface: Color get() = if (ThemeState.effectiveDarkMode) Color(0xFF1F2532) else Color(0xFFF3F5F8)
val PureBlack: Color       get() = if (ThemeState.effectiveDarkMode) Color(0xFFFFFFFF) else Color(0xFF000000)

// ── BitChord-PC Normal UI Design Tokens (Apple Music-inspired frosted glass) ──
val BitChordKeyColorDark   = Color(0xFFFFFFFF)
val BitChordKeyColorLight  = Color(0xFF000000)
val BitChordGlassDark      = Color(0xCC262628)
val BitChordGlassLight     = Color(0xB8F5F5F7)
val BitChordPageDark       = Color(0xFF1F1F1F)
val BitChordPageLight      = Color(0xFFFFFFFF)
val BitChordShelfDark      = Color(0x0DFFFFFF)
val BitChordShelfLight     = Color(0x0D000000)
val BitChordDividerDark    = Color(0x1AFFFFFF)
val BitChordDividerLight   = Color(0x26000000)
val BitChordGreenDark      = Color(0xFF32D74B)
val BitChordGreenLight     = Color(0xFF28CD41)
val BitChordTertiaryDark   = Color(0x66FFFFFF)
val BitChordTertiaryLight  = Color(0x7A000000)
val BitChordQuaternaryDark = Color(0x1AFFFFFF)
val BitChordQuaternaryLight = Color(0x1A000000)
val BitChordQuinaryDark    = Color(0x0DFFFFFF)
val BitChordQuinaryLight   = Color(0x0D000000)
val BitChordKeyBgDark      = Color(0xFFFFFFFF)
val BitChordKeyBgLight     = Color(0xFF000000)
val BitChordRedDark        = Color(0xFFFFFFFF)
val BitChordRedLight       = Color(0xFF1C1C1E)
val BitChordMenuBgDark     = Color(0xCC28282C)
val BitChordMenuBgLight    = Color(0xE6FFFFFF)
val BitChordSegBgDark      = Color(0x3D767680)
val BitChordSegBgLight     = Color(0x1F767680)
val BitChordSegSelDark     = Color(0xFF636366)
val BitChordSegSelLight    = Color(0xFFFFFFFF)
val BitChordLockupHover    = Color(0x4D333333)
val BitChordToasterBg      = Color(0xEB1E1E22)
val BitChordBaseDark       = Color(0xFF121212)

// ── Original MyPlayer palettes (aligned to BitChord-PC exact tokens) ──
// Night (dark)
private val MyPlayerBlack         = Color(0xFF1F1F1F)
private val MyPlayerSurface       = Color(0xFF28282C)
private val MyPlayerSurfaceHigh   = Color(0xFF2C2C2E)
private val MyPlayerCardBorder    = Color.White.copy(alpha = 0.10f)
private val MyPlayerTextPrimary   = Color.White.copy(alpha = 0.92f)
private val MyPlayerTextSecondary = Color.White.copy(alpha = 0.64f)
// Day (light)
private val MyPlayerDayBackground = Color(0xFFFFFFFF)
private val MyPlayerDaySurface    = Color(0xFFF5F5F7)
private val MyPlayerDaySurfaceHigh = Color(0xFFEFEFF2)
private val MyPlayerDayCardBorder = Color.Black.copy(alpha = 0.10f)
private val MyPlayerDayTextPrimary = Color.Black.copy(alpha = 0.88f)
private val MyPlayerDayTextSecondary = Color.Black.copy(alpha = 0.56f)

// ── Crimson Neo-Brutalist Light Poster Palette (Customizable + Strictly Light Mode Only) ──
val CrimsonBrightRed        = Color(0xFFE8302A) // High-energy accent red
val CrimsonDeepRed          = Color(0xFF9B1410) // Deep red highlight
val CrimsonInkNavy          = Color(0xFF0F1B38) // Deep ink navy accent
val CrimsonLiveGreen        = Color(0xFF38E54D) // Live indicator dot

val CrimsonDaySurface: Color get() = ThemeState.crimsonPalette.cardSurface // Customizable poster card surface
val CrimsonDaySurfaceLow    = Color(0xFFF6EFE1) // Warm cream subtle panel
val CrimsonDaySurfaceHigh   = Color(0xFFFFF3C4) // Warm sunlit highlight
val CrimsonDayInk           = Color(0xFF111111) // Solid comic black ink / borders / hard shadows
val CrimsonDayMuted         = Color(0xFF3E3B34) // High-contrast muted ink
val CrimsonDayBorder        = Color(0xFF111111) // Crisp solid Neo-Brutalist black border

/** User-customizable color configuration for Crimson UI multi-color bands, navbar & surfaces. */
data class CrimsonCustomPalette(
    val band1: Color = Color(0xFFC81912),
    val band2: Color = Color(0xFF0E7A43),
    val band3: Color = Color(0xFF144BC6),
    val band4: Color = Color(0xFFF7C61D),
    val band5: Color = Color(0xFFC01860),
    val band6: Color = Color(0xFF0D736B),
    val navBarBg: Color = Color(0xFFFBF7EE),
    val navBarActive: Color = Color(0xFFC81912),
    val miniPlayerBg: Color = Color(0xFFC81912),
    val canvasBg: Color = Color(0xFFFBF7EE),
    val cardSurface: Color = Color(0xFFFFFFFF)
) {
    fun serialize(): String {
        if (this == Default) return ""
        return CrimsonColorSlot.entries.joinToString(";") { slot ->
            "${slot.key}=${colorToHex(slot.read(this)).removePrefix("#")}"
        }
    }

    /** Generates a shareable `myplayer://crimson/custom?...` deep link that reproduces this exact palette. */
    fun toDeepLinkUrl(): String {
        val query = CrimsonColorSlot.entries.joinToString("&") { slot ->
            "${slot.key}=${colorToHex(slot.read(this)).removePrefix("#")}"
        }
        return "myplayer://crimson/custom?$query"
    }

    companion object {
        val Default = CrimsonCustomPalette()

        fun deserialize(raw: String?): CrimsonCustomPalette {
            if (raw.isNullOrBlank()) return Default
            var result = Default
            raw.split(';').forEach { token ->
                val sep = token.indexOf('=')
                if (sep <= 0) return@forEach
                val key = token.substring(0, sep).trim()
                val hex = token.substring(sep + 1).trim()
                val slot = CrimsonColorSlot.entries.firstOrNull { it.key == key } ?: return@forEach
                val parsed = parseHexColorOrNull(hex) ?: return@forEach
                result = slot.write(result, parsed)
            }
            return result
        }
    }
}

enum class CrimsonColorSlot(
    val key: String,
    val label: String,
    val isBand: Boolean,
    val read: (CrimsonCustomPalette) -> Color,
    val write: (CrimsonCustomPalette, Color) -> CrimsonCustomPalette
) {
    BAND_1("b1", "Band 1 (Hero)", true, { it.band1 }, { p, c -> p.copy(band1 = c) }),
    BAND_2("b2", "Band 2 (Emerald)", true, { it.band2 }, { p, c -> p.copy(band2 = c) }),
    BAND_3("b3", "Band 3 (Blue)", true, { it.band3 }, { p, c -> p.copy(band3 = c) }),
    BAND_4("b4", "Band 4 (Gold)", true, { it.band4 }, { p, c -> p.copy(band4 = c) }),
    BAND_5("b5", "Band 5 (Magenta)", true, { it.band5 }, { p, c -> p.copy(band5 = c) }),
    BAND_6("b6", "Band 6 (Teal)", true, { it.band6 }, { p, c -> p.copy(band6 = c) }),
    NAV_BAR_BG("nb", "Navbar Bar", false, { it.navBarBg }, { p, c -> p.copy(navBarBg = c) }),
    NAV_BAR_ACTIVE("na", "Navbar Active", false, { it.navBarActive }, { p, c -> p.copy(navBarActive = c) }),
    MINI_PLAYER("mp", "MiniPlayer", false, { it.miniPlayerBg }, { p, c -> p.copy(miniPlayerBg = c) }),
    CANVAS_BG("bg", "Background", false, { it.canvasBg }, { p, c -> p.copy(canvasBg = c) }),
    CARD_SURFACE("cs", "Card Boxes", false, { it.cardSurface }, { p, c -> p.copy(cardSurface = c) });

    val defaultColor: Color
        get() = read(CrimsonCustomPalette.Default)
}

data class CrimsonPalettePreset(
    val name: String,
    val palette: CrimsonCustomPalette
)

val CrimsonPalettePresets: List<CrimsonPalettePreset> = listOf(
    CrimsonPalettePreset("Classic Crimson", CrimsonCustomPalette.Default),
    CrimsonPalettePreset(
        "Neon Pop",
        CrimsonCustomPalette(
            band1 = Color(0xFFFF1E56),
            band2 = Color(0xFF00B894),
            band3 = Color(0xFF0984E3),
            band4 = Color(0xFFFFD32A),
            band5 = Color(0xFF8E44AD),
            band6 = Color(0xFF00A8CC),
            navBarBg = Color(0xFFFFFBF2),
            navBarActive = Color(0xFFFF1E56),
            miniPlayerBg = Color(0xFF8E44AD),
            canvasBg = Color(0xFFFFFBF2)
        )
    ),
    CrimsonPalettePreset(
        "Retro Bauhaus",
        CrimsonCustomPalette(
            band1 = Color(0xFFD62828),
            band2 = Color(0xFF2A9D8F),
            band3 = Color(0xFF1D3557),
            band4 = Color(0xFFF4A261),
            band5 = Color(0xFF7B2CBF),
            band6 = Color(0xFF264653),
            navBarBg = Color(0xFFFAF3E0),
            navBarActive = Color(0xFF1D3557),
            miniPlayerBg = Color(0xFFD62828),
            canvasBg = Color(0xFFFAF3E0)
        )
    ),
    CrimsonPalettePreset(
        "Pastel Poster",
        CrimsonCustomPalette(
            band1 = Color(0xFFFF6B6B),
            band2 = Color(0xFF4ECDC4),
            band3 = Color(0xFF5C7AEA),
            band4 = Color(0xFFFFE66D),
            band5 = Color(0xFFFF8FAB),
            band6 = Color(0xFF38B6A9),
            navBarBg = Color(0xFFFFFDF7),
            navBarActive = Color(0xFFFF6B6B),
            miniPlayerBg = Color(0xFF5C7AEA),
            canvasBg = Color(0xFFFFF9F0)
        )
    )
)

fun contrastInkFor(background: Color): Color =
    if (background.luminance() > 0.42f) CrimsonDayInk else Color.White

fun colorToHex(color: Color): String {
    val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(r, g, b)
}

fun parseHexColorOrNull(raw: String): Color? {
    val clean = raw.trim().removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toIntOrNull(16) ?: return null
    return Color((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)
}

fun colorToHsv(color: Color): Triple<Float, Float, Float> {
    val r = color.red.coerceIn(0f, 1f)
    val g = color.green.coerceIn(0f, 1f)
    val b = color.blue.coerceIn(0f, 1f)
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val hue = when {
        delta < 1e-5f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val sat = if (max <= 1e-5f) 0f else delta / max
    return Triple(hue.coerceIn(0f, 360f), sat.coerceIn(0f, 1f), max.coerceIn(0f, 1f))
}

val CrimsonHeroRed: Color       get() = ThemeState.crimsonPalette.band1
val CrimsonEmerald: Color       get() = ThemeState.crimsonPalette.band2
val CrimsonRoyalBlue: Color     get() = ThemeState.crimsonPalette.band3
val CrimsonGold: Color          get() = ThemeState.crimsonPalette.band4
val CrimsonMagenta: Color       get() = ThemeState.crimsonPalette.band5
val CrimsonTeal: Color          get() = ThemeState.crimsonPalette.band6
val CrimsonDayBg: Color         get() = ThemeState.crimsonPalette.canvasBg
val CrimsonNavBarBg: Color      get() = ThemeState.crimsonPalette.navBarBg
val CrimsonNavBarActiveBg: Color get() = ThemeState.crimsonPalette.navBarActive
val CrimsonMiniPlayerBg: Color  get() = ThemeState.crimsonPalette.miniPlayerBg

/** Multi-color section/card block matching the MyPlayer Poster multi-band Light UI. */
data class PosterBlockPalette(
    val bg: Color,
    val fg: Color,
    val mutedFg: Color,
    val border: Color,
    val badgeBg: Color,
    val badgeFg: Color
)

/** Returns the Light-mode Neo-Brutalist multi-color poster block (Crimson UI is Light Mode only). */
fun crimsonPosterBlock(index: Int, @Suppress("UNUSED_PARAMETER") isDark: Boolean = false): PosterBlockPalette {
    val p = ThemeState.crimsonPalette
    val (bg, badgeBg) = when (Math.floorMod(index, 7)) {
        0 -> p.band1 to p.band4
        1 -> p.band2 to p.band4
        2 -> p.band3 to Color.White
        3 -> p.band4 to CrimsonDayInk
        4 -> p.band5 to Color.White
        5 -> p.band6 to p.band4
        else -> p.canvasBg to p.band1
    }
    val fg = contrastInkFor(bg)
    return PosterBlockPalette(
        bg = bg,
        fg = fg,
        mutedFg = fg.copy(alpha = 0.88f),
        border = CrimsonDayInk,
        badgeBg = badgeBg,
        badgeFg = contrastInkFor(badgeBg)
    )
}

// ── Theme Tokens (Original Light/Dark + Crimson Light-Only Neo-Brutalist + Liquid Glass) ──
val Primary: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonHeroRed
        ThemeState.isLiquidGlassTheme -> ThemeState.liquidGlassBackdrop.primaryAccent
        else -> if (ThemeState.isDarkMode) BitChordKeyColorDark else BitChordKeyColorLight
    }

val OnPrimary: Color
    get() = when {
        ThemeState.isCrimsonTheme -> contrastInkFor(CrimsonHeroRed)
        ThemeState.isLiquidGlassTheme -> Color.White
        else -> if (ThemeState.isDarkMode) Color.Black else Color.White
    }

val PrimaryContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> Color(0xFFFCE2E0)
        ThemeState.isLiquidGlassTheme -> ThemeState.liquidGlassBackdrop.primaryAccent.copy(alpha = 0.28f)
        else -> if (ThemeState.isDarkMode) Color(0x26FFFFFF) else Color(0x14000000)
    }

val OnPrimaryContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDayInk
        ThemeState.isLiquidGlassTheme -> Color.White
        else -> if (ThemeState.isDarkMode) Color.White else BitChordKeyColorLight
    }

val Secondary: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDayMuted
        ThemeState.isLiquidGlassTheme -> Color(0xCCFFFFFF)
        else -> if (ThemeState.isDarkMode) MyPlayerTextSecondary else MyPlayerDayTextSecondary
    }

val OnSecondary: Color
    get() = when {
        ThemeState.isCrimsonTheme -> Color.White
        ThemeState.isLiquidGlassTheme -> Color(0xFF0A140E)
        else -> if (ThemeState.isDarkMode) Color(0xFF171C26) else Color.White
    }

val SecondaryContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonGold
        ThemeState.isLiquidGlassTheme -> Color(0x52121D16)
        else -> if (ThemeState.isDarkMode) MyPlayerSurfaceHigh else MyPlayerDaySurface
    }

val OnSecondaryContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> contrastInkFor(CrimsonGold)
        ThemeState.isLiquidGlassTheme -> Color.White
        else -> if (ThemeState.isDarkMode) MyPlayerTextPrimary else MyPlayerDayTextPrimary
    }

val Tertiary: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonRoyalBlue
        ThemeState.isLiquidGlassTheme -> Color(0xFFA8F568)
        else -> if (ThemeState.isDarkMode) Color(0xFFE5E5EA) else Color(0xFF1C1C1E)
    }

val OnTertiary: Color
    get() = when {
        ThemeState.isCrimsonTheme -> contrastInkFor(CrimsonRoyalBlue)
        ThemeState.isLiquidGlassTheme -> Color(0xFF0A140E)
        else -> if (ThemeState.isDarkMode) Color.Black else Color.White
    }

val TertiaryContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> Color(0xFFD6F0ED)
        ThemeState.isLiquidGlassTheme -> Color(0x5216281C)
        else -> if (ThemeState.isDarkMode) MyPlayerSurfaceHigh else MyPlayerDaySurfaceHigh
    }

val OnTertiaryContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDayInk
        else -> Color.White
    }

val Background: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDayBg
        ThemeState.isLiquidGlassTheme -> Color.Transparent
        else -> if (ThemeState.isDarkMode) MyPlayerBlack else MyPlayerDayBackground
    }

val OnBackground: Color
    get() = when {
        ThemeState.isCrimsonTheme -> contrastInkFor(CrimsonDayBg)
        ThemeState.isLiquidGlassTheme -> Color.White
        else -> if (ThemeState.isDarkMode) MyPlayerTextPrimary else MyPlayerDayTextPrimary
    }

val Surface: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDaySurface
        ThemeState.isLiquidGlassTheme -> Color(0x660E1712)
        else -> if (ThemeState.isDarkMode) MyPlayerSurface else MyPlayerDaySurface
    }

val SurfaceVariant: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDaySurfaceLow
        ThemeState.isLiquidGlassTheme -> Color(0x5C131F18)
        else -> if (ThemeState.isDarkMode) MyPlayerSurfaceHigh else MyPlayerDaySurfaceHigh
    }

val Outline: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDayInk
        ThemeState.isLiquidGlassTheme -> Color(0x55FFFFFF)
        else -> if (ThemeState.isDarkMode) MyPlayerCardBorder else MyPlayerDayCardBorder
    }

val CardBorderOlive: Color      get() = Outline
val OutlineVariant: Color       get() = CardBorderOlive

val Error                       = Color(0xFFD32F2F)
val OnError                     = Color.White
val ErrorContainer              = Color(0xFFFFDAD6)
val OnErrorContainer            = Color(0xFF93000A)

val NeonLimePrimary: Color      get() = Primary
val OnNeonLime: Color           get() = OnPrimary
val ClayPrimary: Color          get() = Primary
val OnClayPrimary: Color        get() = OnPrimary
val ClaySecondary: Color        get() = Secondary
val ClayTertiary: Color         get() = Secondary

// ── Backgrounds & Surfaces ────────────────────────────────────────────────
val DeepOliveBackground: Color    get() = Background
val CloudBlueBackground: Color    get() = Background
val SurfaceLight: Color           get() = Surface
val SurfaceContainerLowest: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDaySurface
        ThemeState.isLiquidGlassTheme -> Color(0x400A100C)
        else -> if (ThemeState.isDarkMode) MyPlayerBlack else MyPlayerDayBackground
    }
val SurfaceContainerLow: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDaySurfaceLow
        ThemeState.isLiquidGlassTheme -> Color(0x520E1712)
        else -> if (ThemeState.isDarkMode) Color(0xFF242426) else MyPlayerDaySurface
    }
val SurfaceContainer: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDaySurface
        ThemeState.isLiquidGlassTheme -> Color(0x66121C16)
        else -> if (ThemeState.isDarkMode) MyPlayerSurface else Color(0xFFF2F2F7)
    }
val SurfaceContainerHigh: Color   get() = SurfaceVariant
val SurfaceContainerHighest: Color
    get() = if (ThemeState.isCrimsonTheme) {
        CrimsonDaySurfaceHigh
    } else {
        Outline
    }

// ── Text & Content ────────────────────────────────────────────────────────
val OnSurface: Color        get() = OnBackground
val OnSurfaceVariant: Color get() = Secondary
val TextMuted: Color        get() = Secondary

// ── Borders & Shadows ─────────────────────────────────────────────────────
val NeonLimeGlow: Color     get() = Primary

val ClayShadowOuter: Color
    get() = if (ThemeState.isCrimsonTheme) {
        CrimsonDayInk
    } else {
        if (ThemeState.isDarkMode) Color(0xFF000000).copy(alpha = 0.25f) else Color(0xFF171C26).copy(alpha = 0.06f)
    }

val ClayShadowInnerLight: Color
    get() = if (ThemeState.isCrimsonTheme) {
        Color.White
    } else {
        if (ThemeState.isDarkMode) Color(0xFFFFFFFF).copy(alpha = 0.06f) else Color(0xFFFFFFFF).copy(alpha = 0.80f)
    }

val ClayShadowInnerDark: Color
    get() = if (ThemeState.isCrimsonTheme) {
        CrimsonDayInk
    } else {
        if (ThemeState.isDarkMode) Color(0xFF000000).copy(alpha = 0.35f) else Color(0xFF171C26).copy(alpha = 0.05f)
    }

val GradientPrimarySecondary: List<Color>
    get() = if (ThemeState.isCrimsonTheme) {
        listOf(CrimsonHeroRed, CrimsonGold)
    } else {
        if (ThemeState.isDarkMode) listOf(Color.White, Color(0xFFA4AAB7)) else listOf(Color(0xFF171C26), Color(0xFF6C7689))
    }

val GradientPrimaryTertiary: List<Color>
    get() = if (ThemeState.isCrimsonTheme) {
        listOf(CrimsonEmerald, CrimsonRoyalBlue)
    } else {
        if (ThemeState.isDarkMode) listOf(Color.White, Color(0xFF6C7689)) else listOf(Color(0xFF171C26), Color(0xFFA4AAB7))
    }

val GradientBannerCard: List<Color>
    get() = if (ThemeState.isCrimsonTheme) {
        listOf(CrimsonHeroRed, CrimsonHeroRed)
    } else {
        if (ThemeState.isDarkMode) listOf(MyPlayerSurfaceHigh, MyPlayerBlack) else listOf(Color(0xFFF3F5F8), Color.White)
    }

// ── Windows Desktop Compatibility Aliases & Glass Tokens ────────────────────
val ThemeManager = ThemeState

val GlassBorderLight: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonDayInk
        ThemeState.isLiquidGlassTheme -> Color.White.copy(alpha = 0.34f)
        ThemeState.effectiveDarkMode -> Color(0xFFFFFFFF).copy(alpha = 0.12f)
        else -> Color(0xFF000000).copy(alpha = 0.08f)
    }

val GlassBorderHover: Color
    get() = when {
        ThemeState.isCrimsonTheme -> CrimsonHeroRed
        ThemeState.isLiquidGlassTheme -> ThemeState.liquidGlassBackdrop.primaryAccent.copy(alpha = 0.72f)
        ThemeState.effectiveDarkMode -> Color(0xFFFFFFFF).copy(alpha = 0.28f)
        else -> Color(0xFF000000).copy(alpha = 0.22f)
    }

val GlassAmbientOrb1: Color
    get() = when {
        ThemeState.isLiquidGlassTheme -> ThemeState.liquidGlassBackdrop.swatchColors[1].copy(alpha = 0.55f)
        ThemeState.effectiveDarkMode -> Color(0xFF283548).copy(alpha = 0.50f)
        else -> Color(0xFFE0E7FF).copy(alpha = 0.55f)
    }

val GlassAmbientOrb2: Color
    get() = when {
        ThemeState.isLiquidGlassTheme -> ThemeState.liquidGlassBackdrop.swatchColors[2].copy(alpha = 0.38f)
        ThemeState.effectiveDarkMode -> Color(0xFF1E2836).copy(alpha = 0.45f)
        else -> Color(0xFFF1F5F9).copy(alpha = 0.60f)
    }

val GlassAmbientOrb3: Color
    get() = when {
        ThemeState.isLiquidGlassTheme -> ThemeState.liquidGlassBackdrop.primaryAccent.copy(alpha = 0.30f)
        ThemeState.effectiveDarkMode -> Color(0xFF17202C).copy(alpha = 0.40f)
        else -> Color(0xFFE2E8F0).copy(alpha = 0.50f)
    }

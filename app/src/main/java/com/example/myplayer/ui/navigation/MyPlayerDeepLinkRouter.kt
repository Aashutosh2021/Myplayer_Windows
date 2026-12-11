package com.example.myplayer.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import com.example.myplayer.myplayerfx.audio.AutoSenseTargetMode
import com.example.myplayer.stems.model.StemMixPreset
import com.example.myplayer.ui.myplayer.MyPlayerAudioFxDspBridge
import com.example.myplayer.ui.myplayer.MyPlayerUiStateHolder
import com.example.myplayer.ui.myplayer.PlayerStyleMode
import com.example.myplayer.ui.theme.AppUiTheme
import com.example.myplayer.ui.theme.CrimsonColorSlot
import com.example.myplayer.ui.theme.CrimsonCustomPalette
import com.example.myplayer.ui.theme.CrimsonPalettePresets
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.parseHexColorOrNull
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder

/**
 * Windows Desktop Deep Link Router (`myplayer://...`, external YouTube URLs, and local audio files).
 */
object MyPlayerDeepLinkRouter {

    var pendingDeepLink by mutableStateOf<String?>(null)
        private set

    var pendingAudioLabSubScreen by mutableStateOf<String?>(null)
        private set

    var pendingStemPreset by mutableStateOf<StemMixPreset?>(null)
        private set

    var pendingSyncPlayRoomCode by mutableStateOf<String?>(null)
        private set

    var pendingSyncPlayAutoHost by mutableStateOf(false)
        private set

    var pendingSyncPlayTab by mutableStateOf<Int?>(null)
        private set

    var pendingLibrarySection by mutableStateOf<String?>(null)
        private set

    var pendingSearchQuery by mutableStateOf<String?>(null)
        private set

    var pendingHomeAction by mutableStateOf<String?>(null)
        private set

    var pendingTrendingMood by mutableStateOf<String?>(null)
        private set

    var pendingNowPlayingAction by mutableStateOf<String?>(null)
        private set

    var pendingLyricsScript by mutableStateOf<String?>(null)
        private set

    var pendingPlaybackAction by mutableStateOf<String?>(null)
        private set

    var pendingSettingsCategory by mutableStateOf<String?>(null)
        private set

    var pendingSettingsAction by mutableStateOf<String?>(null)
        private set

    fun dispatch(rawUrl: String?) {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return
        if (trimmed.startsWith("myplayer://", ignoreCase = true)) {
            pendingDeepLink = trimmed
        }
    }

    fun dispatchExternalPlaybackAction(action: String?) {
        val clean = action?.trim().orEmpty()
        if (clean.isNotBlank()) pendingPlaybackAction = clean
    }

    fun handleParsedIntent(parsed: ParsedExternalIntent) {
        when (parsed) {
            is ParsedExternalIntent.MyPlayerDeepLink -> dispatch(parsed.url)
            is ParsedExternalIntent.YouTubeVideo ->
                dispatch("myplayer://play?id=${URLEncoder.encode(parsed.videoId, "UTF-8")}")
            is ParsedExternalIntent.YouTubePlaylist ->
                dispatchExternalPlaybackAction("PLAY_PLAYLIST:${parsed.playlistId}")
            is ParsedExternalIntent.SearchQuery ->
                dispatchExternalPlaybackAction("PLAY_QUERY:${parsed.query}")
            is ParsedExternalIntent.LocalAudioFile ->
                dispatchExternalPlaybackAction("LOCAL_PATH:${parsed.pathOrUri}")
        }
    }

    fun consume(): String? = pendingDeepLink.also { pendingDeepLink = null }
    fun consumeAudioLabSubScreen(): String? = pendingAudioLabSubScreen.also { pendingAudioLabSubScreen = null }
    fun consumeStemPreset(): StemMixPreset? = pendingStemPreset.also { pendingStemPreset = null }
    fun consumeSyncPlayRoomCode(): String? = pendingSyncPlayRoomCode.also { pendingSyncPlayRoomCode = null }
    fun consumeSyncPlayAutoHost(): Boolean = pendingSyncPlayAutoHost.also { pendingSyncPlayAutoHost = false }
    fun consumeSyncPlayTab(): Int? = pendingSyncPlayTab.also { pendingSyncPlayTab = null }
    fun consumeLibrarySection(): String? = pendingLibrarySection.also { pendingLibrarySection = null }
    fun consumeSearchQuery(): String? = pendingSearchQuery.also { pendingSearchQuery = null }
    fun consumeHomeAction(): String? = pendingHomeAction.also { pendingHomeAction = null }
    fun consumeTrendingMood(): String? = pendingTrendingMood.also { pendingTrendingMood = null }
    fun consumeNowPlayingAction(): String? = pendingNowPlayingAction.also { pendingNowPlayingAction = null }
    fun consumeLyricsScript(): String? = pendingLyricsScript.also { pendingLyricsScript = null }
    fun consumePlaybackAction(): String? = pendingPlaybackAction.also { pendingPlaybackAction = null }
    fun consumeSettingsCategory(): String? = pendingSettingsCategory.also { pendingSettingsCategory = null }
    fun consumeSettingsAction(): String? = pendingSettingsAction.also { pendingSettingsAction = null }

    fun execute(
        rawUrl: String,
        navController: NavHostController,
        myplayerState: MyPlayerUiStateHolder,
        navigateToBottomTab: (String) -> Unit,
        onOpenStylePicker: () -> Unit,
        onOpenWhatsNew: () -> Unit = {}
    ): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            runCatching {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().browse(URI(trimmed))
                }
            }
            return true
        }
        if (!trimmed.startsWith("myplayer://", ignoreCase = true)) return false

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        val segments = (uri.rawPath ?: "").split('/').filter { it.isNotBlank() }
        val rawSeg1 = segments.getOrNull(0).orEmpty()
        val seg1 = rawSeg1.lowercase()

        val params = LinkedHashMap<String, String>()
        uri.rawQuery?.split('&')?.forEach { pair ->
            val idx = pair.indexOf('=')
            val k = java.net.URLDecoder.decode(if (idx >= 0) pair.substring(0, idx) else pair, "UTF-8")
            val v = if (idx >= 0) java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8") else ""
            if (k.isNotBlank()) params[k] = v
        }

        fun navTo(route: String) {
            navController.navigate(route) { launchSingleTop = true }
        }

        when (host) {
            "home" -> navigateToBottomTab(Screen.Home.route)
            "search" -> {
                val query = (params["q"] ?: params["query"] ?: rawSeg1).trim()
                if (query.isNotBlank()) pendingSearchQuery = query
                navigateToBottomTab(Screen.Search.route)
            }
            "library" -> {
                pendingLibrarySection = when (seg1) {
                    "liked", "favorites", "fav" -> "LIKED"
                    "downloads", "offline" -> "DOWNLOADS"
                    "local", "pc" -> "LOCAL"
                    "playlists", "playlist" -> "PLAYLISTS"
                    else -> null
                }
                navigateToBottomTab(Screen.Library.route)
            }
            "downloads", "offline" -> {
                pendingLibrarySection = "DOWNLOADS"
                navigateToBottomTab(Screen.Library.route)
            }
            "liked", "favorites" -> {
                pendingLibrarySection = "LIKED"
                navigateToBottomTab(Screen.Library.route)
            }
            "local" -> {
                pendingLibrarySection = "LOCAL"
                navigateToBottomTab(Screen.Library.route)
            }
            "playlist" -> {
                val playlistId = seg1.toLongOrNull() ?: params["id"]?.toLongOrNull()
                if (playlistId != null && playlistId > 0L) {
                    navTo("playlist_detail/$playlistId")
                } else {
                    navigateToBottomTab(Screen.Library.route)
                }
            }
            "trending", "hotlist", "explore" -> {
                val mood = (params["mood"] ?: params["genre"] ?: rawSeg1).trim()
                if (mood.isNotBlank()) pendingTrendingMood = mood
                navigateToBottomTab(Screen.Trending.route)
            }
            "nowplaying", "player" -> navTo(Screen.NowPlaying.route)
            "play" -> {
                val videoId = (params["id"] ?: params["v"] ?: rawSeg1).trim()
                val title = params["title"].orEmpty().replace("|", " ").trim()
                val artist = params["artist"].orEmpty().replace("|", " ").trim()
                if (videoId.isNotBlank()) {
                    pendingPlaybackAction = "PLAY:$videoId|$title|$artist"
                }
                navTo(Screen.NowPlaying.route)
            }
            "playpause", "toggle" -> pendingPlaybackAction = "PLAYPAUSE"
            "next", "skip" -> pendingPlaybackAction = "NEXT"
            "prev", "previous" -> pendingPlaybackAction = "PREV"
            "lyrics" -> {
                pendingLyricsScript = when (seg1) {
                    "original", "orig" -> "ORIGINAL"
                    "english", "en" -> "ENGLISH"
                    "hinglish" -> "HINGLISH"
                    "hindi", "hi" -> "HINDI"
                    "urdu", "ur" -> "URDU"
                    else -> null
                }
                pendingNowPlayingAction = "LYRICS"
                navTo(Screen.NowPlaying.route)
            }
            "queue" -> {
                pendingNowPlayingAction = "QUEUE"
                navTo(Screen.NowPlaying.route)
            }
            "sleeptimer", "timer" -> {
                pendingNowPlayingAction = "SLEEPTIMER"
                navTo(Screen.NowPlaying.route)
            }
            "quality", "signalpath" -> {
                pendingNowPlayingAction = "QUALITY"
                navTo(Screen.NowPlaying.route)
            }
            "settings" -> {
                pendingSettingsCategory = seg1.takeIf { it.isNotBlank() }
                navigateToBottomTab(Screen.Settings.route)
            }
            "stems", "stemstudio" -> {
                pendingStemPreset = when (seg1) {
                    "karaoke" -> StemMixPreset.KARAOKE
                    "vocals" -> StemMixPreset.ACAPELLA
                    "drumsbass", "rhythm", "drumless" -> StemMixPreset.DRUMLESS
                    "inst", "instrumental" -> StemMixPreset.KARAOKE
                    "bass" -> StemMixPreset.BASS_BOOST
                    else -> null
                }
                navTo(Screen.StemStudio.route)
            }
            "dualbud" -> navTo(Screen.DualBud.route)
            "syncplay" -> {
                when (seg1) {
                    "host" -> pendingSyncPlayAutoHost = true
                    "join" -> pendingSyncPlayRoomCode = params["code"]?.uppercase()
                }
                navTo(Screen.SyncPlay.route)
            }
            "audiolab" -> {
                if (seg1 in setOf("stage3d", "mixer", "eq10")) {
                    pendingAudioLabSubScreen = seg1
                }
                navTo(Screen.MyPlayerAudioLab.route)
            }
            "appearance" -> navTo(Screen.MyPlayerAppearance.route)
            "styles", "stylepicker" -> onOpenStylePicker()
            "whatsnew" -> onOpenWhatsNew()
            "theme" -> {
                when (seg1) {
                    "crimson", "poster" -> ThemeState.setUiTheme(AppUiTheme.CRIMSON_POSTER)
                    "liquid", "glass", "liquidglass" -> ThemeState.setUiTheme(AppUiTheme.LIQUID_GLASS)
                    "original", "classic" -> ThemeState.setUiTheme(AppUiTheme.ORIGINAL)
                    "dark" -> ThemeState.setDarkMode(true)
                    "light" -> ThemeState.setDarkMode(false)
                }
                params["accent"]?.let { parseHexColorOrNull(it) }?.let { color ->
                    ThemeState.setCrimsonPalette(
                        ThemeState.crimsonPalette.copy(
                            band1 = color,
                            navBarActive = color,
                            miniPlayerBg = color
                        )
                    )
                }
            }
            "fx" -> {
                if (seg1 == "auto_sense") {
                    MyPlayerAudioFxDspBridge.setAutoSense(
                        enabled = true,
                        mode = AutoSenseTargetMode.BALANCED,
                        targetLufs = -14f
                    )
                }
                navTo(Screen.MyPlayerAudioLab.route)
            }
            "playerstyle" -> {
                val style = when (seg1) {
                    "turntable", "vinyl" -> PlayerStyleMode.TURNTABLE
                    "poster" -> PlayerStyleMode.POSTER
                    "timeline" -> PlayerStyleMode.TIMELINE
                    "lyrics", "lyrics_stage" -> PlayerStyleMode.LYRICS_STAGE
                    "radial", "dome" -> PlayerStyleMode.RADIAL_MYPLAYER
                    else -> PlayerStyleMode.DEFAULT
                }
                myplayerState.updatePlayerStyle(style)
            }
        }
        return true
    }
}

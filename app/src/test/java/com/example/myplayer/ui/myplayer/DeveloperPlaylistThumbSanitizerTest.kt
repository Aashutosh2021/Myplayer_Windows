package com.example.myplayer.ui.myplayer

import coil.compose.rescueDeadAndroidArtworkUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeveloperPlaylistThumbSanitizerTest {

    @Test
    fun resolvePlayableThumbnailUrl_rewritesAndroidLocalPathsToYtimgAndPreservesHttps() {
        assertEquals(
            "https://i.ytimg.com/vi/FA_J8XwpCaQ/hqdefault.jpg",
            MyPlayerDeveloperPlaylistManager.resolvePlayableThumbnailUrl(
                "file:///data/user/0/com.myplayer.app/files/artwork/FA_J8XwpCaQ.jpg",
                "FA_J8XwpCaQ"
            )
        )
        assertEquals(
            "https://yt3.googleusercontent.com/GP9v2CnfMkE8wF3zy1An4=w120-h120-l90-rj",
            MyPlayerDeveloperPlaylistManager.resolvePlayableThumbnailUrl(
                "  https://yt3.googleusercontent.com/GP9v2CnfMkE8wF3zy1An4=w120-h120-l90-rj  ",
                "Ha4fSclVanI"
            )
        )
        assertEquals(
            "https://i.ytimg.com/vi/_KvMXcl5Ano/hqdefault.jpg",
            MyPlayerDeveloperPlaylistManager.resolvePlayableThumbnailUrl(null, "_KvMXcl5Ano")
        )
        assertEquals("", MyPlayerDeveloperPlaylistManager.resolvePlayableThumbnailUrl("", ""))
    }

    @Test
    fun rescueDeadAndroidArtworkUri_extractsYouTubeThumbForAndroidInternalPathsOnly() {
        assertEquals(
            "https://i.ytimg.com/vi/FA_J8XwpCaQ/hqdefault.jpg",
            rescueDeadAndroidArtworkUri("file:///data/user/0/com.myplayer.app/files/artwork/FA_J8XwpCaQ.jpg")
        )
        assertEquals(
            "https://i.ytimg.com/vi/_KvMXcl5Ano/hqdefault.jpg",
            rescueDeadAndroidArtworkUri("/data/data/com.myplayer.app/files/artwork/_KvMXcl5Ano.webp")
        )
        assertNull(rescueDeadAndroidArtworkUri("https://i.ytimg.com/vi/FA_J8XwpCaQ/hqdefault.jpg"))
        assertNull(rescueDeadAndroidArtworkUri("""C:\Users\gaash\.myplayer\files\artwork\FA_J8XwpCaQ.jpg"""))
    }
}

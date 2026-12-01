package com.example.myplayer.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val source: String = SOURCE_MANUAL,
    val externalId: String? = null,
    val mixItEnabled: Boolean = false,
    val mixItFallback: String = "STANDARD",
) {
    companion object {
        const val SOURCE_MANUAL = "MANUAL"
        const val SOURCE_YOUTUBE = "YOUTUBE"
        const val SOURCE_SPOTIFY = "SPOTIFY"
    }
}

fun PlaylistEntity.sourceSortPriority(): Int = when (source) {
    PlaylistEntity.SOURCE_MANUAL -> 0
    PlaylistEntity.SOURCE_YOUTUBE -> 1
    PlaylistEntity.SOURCE_SPOTIFY -> 2
    else -> 3
}

fun PlaylistEntity.sourceDisplayLabel(): String = when (source) {
    PlaylistEntity.SOURCE_YOUTUBE -> "YouTube Playlist"
    PlaylistEntity.SOURCE_SPOTIFY -> "Spotify Playlist"
    else -> "Normal Playlist"
}

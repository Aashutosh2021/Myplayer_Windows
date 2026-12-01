package com.example.myplayer.data.local.entity

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index

/**
 * One user-crafted Mix It transition between [fromSongId] and [toSongId] inside [playlistId].
 *
 * Stored by song ids rather than row positions so reordering tracks keeps transitions attached to
 * their pair and playback can look them up directly from the queue's media ids.
 */
@Immutable
@Entity(
    tableName = "playlist_transitions",
    primaryKeys = ["playlistId", "fromSongId", "toSongId"],
    indices = [
        Index(value = ["playlistId"]),
    ],
)
data class PlaylistTransitionEntity(
    val playlistId: Long,
    val fromSongId: String,
    val toSongId: String,
    val outStartMs: Long,
    val inStartMs: Long,
    val durationMs: Long = 8_000L,
    val outEffect: String = "CROSSFADE",
    val inEffect: String = "CROSSFADE",
    val outFadeStart: Float = 0.12f,
    val outFadeEnd: Float = 0.92f,
    val inFadeStart: Float = 0.08f,
    val inFadeEnd: Float = 0.85f,
    val beatMatchMode: String = "AUTO",
    val snapToBeat: Boolean = true,
    val bassSwap: Boolean = true,
    val swapFrac: Float = 0.5f,
    val beatNudgeMs: Int = 0,
    val customSpeedRatio: Float = 0f,
    val presetName: String? = null,
    val outVoiceLevel: Float = 1f,
    val outBassLevel: Float = 1f,
    val outInstrumentLevel: Float = 1f,
    val inVoiceLevel: Float = 1f,
    val inBassLevel: Float = 1f,
    val inInstrumentLevel: Float = 1f,
    val updatedAt: Long = System.currentTimeMillis(),
)

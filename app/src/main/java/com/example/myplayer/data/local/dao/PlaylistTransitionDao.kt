package com.example.myplayer.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.myplayer.data.local.entity.PlaylistTransitionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistTransitionDao {
    @Query("SELECT * FROM playlist_transitions WHERE playlistId = :playlistId")
    fun getTransitionsForPlaylist(playlistId: Long): Flow<List<PlaylistTransitionEntity>>

    @Query("SELECT * FROM playlist_transitions WHERE playlistId = :playlistId")
    suspend fun getTransitionsForPlaylistSync(playlistId: Long): List<PlaylistTransitionEntity>

    @Query(
        """
        SELECT * FROM playlist_transitions
        WHERE playlistId = :playlistId AND fromSongId = :fromSongId AND toSongId = :toSongId
        LIMIT 1
        """
    )
    suspend fun getTransitionSync(
        playlistId: Long,
        fromSongId: String,
        toSongId: String,
    ): PlaylistTransitionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transition: PlaylistTransitionEntity)

    @Query(
        """
        DELETE FROM playlist_transitions
        WHERE playlistId = :playlistId AND fromSongId = :fromSongId AND toSongId = :toSongId
        """
    )
    suspend fun deleteTransition(playlistId: Long, fromSongId: String, toSongId: String)

    @Query("DELETE FROM playlist_transitions WHERE playlistId = :playlistId")
    suspend fun deleteAllForPlaylist(playlistId: Long)
}

package com.example.myplayer.data.local.dao

import androidx.room.*
import com.example.myplayer.data.local.entity.CachedLyricsEntity

@Dao
interface CachedLyricsDao {
    @Query("SELECT * FROM cached_lyrics WHERE songId = :songId LIMIT 1")
    suspend fun getLyricsForSong(songId: String): CachedLyricsEntity?

    /**
     * Matches cached lyrics by exact songId OR by case-insensitive Track Name + Artist Name
     * so offline/downloaded songs always find their cached lyrics even if songId format differs!
     */
    @Query("""
        SELECT * FROM cached_lyrics 
        WHERE songId = :songId 
           OR (:artistName != '' AND LOWER(TRIM(trackName)) = LOWER(TRIM(:trackName)) AND LOWER(TRIM(artistName)) = LOWER(TRIM(:artistName)))
        ORDER BY 
            CASE 
                WHEN songId = :songId THEN 0 
                ELSE 1 
            END
        LIMIT 1
    """)
    suspend fun getLyricsForSongOrMetadata(
        songId: String,
        trackName: String,
        artistName: String
    ): CachedLyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLyrics(lyrics: CachedLyricsEntity)

    @Query("DELETE FROM cached_lyrics WHERE songId = :songId")
    suspend fun deleteLyricsForSong(songId: String)

    @Query("DELETE FROM cached_lyrics WHERE :artistName != '' AND LOWER(TRIM(trackName)) = LOWER(TRIM(:trackName)) AND LOWER(TRIM(artistName)) = LOWER(TRIM(:artistName))")
    suspend fun deleteLyricsByMetadata(trackName: String, artistName: String)

    @Query("SELECT * FROM cached_lyrics")
    fun getAllCachedLyricsSync(): List<CachedLyricsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertCachedLyrics(lyrics: List<CachedLyricsEntity>)
}

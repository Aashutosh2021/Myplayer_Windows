package com.example.myplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.myplayer.data.local.dao.*
import com.example.myplayer.data.local.entity.*

@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossReference::class,
        FavoriteEntity::class,
        FolderEntity::class,
        RecentHistoryEntity::class,
        DownloadedSongEntity::class,
        RecentSearchEntity::class,
        CachedLyricsEntity::class,
        CachedRecommendationEntity::class,
        PlayedSongHistoryEntity::class,
        PlaylistTransitionEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun folderDao(): FolderDao
    abstract fun recentHistoryDao(): RecentHistoryDao
    abstract fun downloadedSongDao(): DownloadedSongDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun cachedLyricsDao(): CachedLyricsDao
    abstract fun cachedRecommendationDao(): CachedRecommendationDao
    abstract fun playedSongHistoryDao(): PlayedSongHistoryDao
    abstract fun playlistTransitionDao(): PlaylistTransitionDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS downloaded_songs (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        thumbnailUrl TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        localPath TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL DEFAULT 0,
                        downloadedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS recent_searches (
                        query TEXT NOT NULL PRIMARY KEY,
                        timestamp INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS cached_lyrics (
                        songId TEXT NOT NULL PRIMARY KEY,
                        plainLyrics TEXT,
                        syncedLyrics TEXT,
                        trackName TEXT NOT NULL,
                        artistName TEXT NOT NULL,
                        cachedAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        /**
         * Phase R7 — Data Model Normalization.
         * Non-breaking additive migrations:
         * - songs.videoId: allows cross-referencing local songs with YouTube content.
         * - downloaded_songs.album: eliminates missing album metadata for downloaded tracks.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add nullable videoId to songs table (null for pure local files)
                db.execSQL("ALTER TABLE songs ADD COLUMN videoId TEXT")
                // Add album to downloaded_songs table (empty string default for existing rows)
                db.execSQL("ALTER TABLE downloaded_songs ADD COLUMN album TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS cached_recommendations (
                        videoId TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        thumbnailUrl TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        source TEXT NOT NULL,
                        seedId TEXT NOT NULL,
                        cachedAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS played_songs_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        thumbnailUrl TEXT,
                        durationMs INTEGER NOT NULL,
                        isOnline INTEGER NOT NULL,
                        playedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_played_songs_history_playedAt ON played_songs_history (playedAt)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'")
                db.execSQL("ALTER TABLE playlists ADD COLUMN externalId TEXT")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN mixItEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN mixItFallback TEXT NOT NULL DEFAULT 'STANDARD'")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS playlist_transitions (
                        playlistId INTEGER NOT NULL,
                        fromSongId TEXT NOT NULL,
                        toSongId TEXT NOT NULL,
                        outStartMs INTEGER NOT NULL,
                        inStartMs INTEGER NOT NULL,
                        durationMs INTEGER NOT NULL DEFAULT 8000,
                        outEffect TEXT NOT NULL DEFAULT 'CROSSFADE',
                        inEffect TEXT NOT NULL DEFAULT 'CROSSFADE',
                        outFadeStart REAL NOT NULL DEFAULT 0.12,
                        outFadeEnd REAL NOT NULL DEFAULT 0.92,
                        inFadeStart REAL NOT NULL DEFAULT 0.08,
                        inFadeEnd REAL NOT NULL DEFAULT 0.85,
                        beatMatchMode TEXT NOT NULL DEFAULT 'AUTO',
                        snapToBeat INTEGER NOT NULL DEFAULT 1,
                        bassSwap INTEGER NOT NULL DEFAULT 1,
                        swapFrac REAL NOT NULL DEFAULT 0.5,
                        beatNudgeMs INTEGER NOT NULL DEFAULT 0,
                        customSpeedRatio REAL NOT NULL DEFAULT 0.0,
                        presetName TEXT,
                        outVoiceLevel REAL NOT NULL DEFAULT 1.0,
                        outBassLevel REAL NOT NULL DEFAULT 1.0,
                        outInstrumentLevel REAL NOT NULL DEFAULT 1.0,
                        inVoiceLevel REAL NOT NULL DEFAULT 1.0,
                        inBassLevel REAL NOT NULL DEFAULT 1.0,
                        inInstrumentLevel REAL NOT NULL DEFAULT 1.0,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(playlistId, fromSongId, toSongId),
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_transitions_playlistId ON playlist_transitions (playlistId)")
            }
        }
    }
}

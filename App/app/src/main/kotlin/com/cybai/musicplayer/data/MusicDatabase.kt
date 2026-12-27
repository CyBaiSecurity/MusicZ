package com.cybai.musicplayer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Song::class, Playlist::class, PlaylistSongCrossRef::class, PlayEvent::class,
        Pin::class, RecentSearch::class, Lyrics::class
    ],
    version = 6,
    exportSchema = true
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playEventDao(): PlayEventDao
    abstract fun pinDao(): PinDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun lyricsDao(): LyricsDao

    companion object {
        @Volatile
        private var INSTANCE: MusicDatabase? = null

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN artist TEXT")
                db.execSQL("ALTER TABLE songs ADD COLUMN tags TEXT")
                db.execSQL("ALTER TABLE songs ADD COLUMN moods TEXT")
                db.execSQL("ALTER TABLE songs ADD COLUMN moodsEditedByUser INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE songs ADD COLUMN energy REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN tempoBpm REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN analyzedAt INTEGER")
                db.execSQL("ALTER TABLE songs ADD COLUMN isAvailable INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS play_events (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, songId INTEGER NOT NULL, " +
                        "startedAt INTEGER NOT NULL, listenedMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, " +
                        "completed INTEGER NOT NULL, skipped INTEGER NOT NULL, " +
                        "hourOfDay INTEGER NOT NULL, dayOfWeek INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_songId ON play_events (songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_startedAt ON play_events (startedAt)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN album TEXT")
                db.execSQL("ALTER TABLE songs ADD COLUMN trackNumber INTEGER")
                db.execSQL("ALTER TABLE songs ADD COLUMN artworkPath TEXT")
                db.execSQL("ALTER TABLE songs ADD COLUMN notInterested INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE songs ADD COLUMN isImported INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN lastPlayedAt INTEGER")
                db.execSQL("ALTER TABLE playlist_songs ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                // rowid grows with every row, so this is the order in which the songs were added.
                db.execSQL(
                    "UPDATE playlist_songs SET position = (SELECT COUNT(*) FROM playlist_songs AS earlier " +
                        "WHERE earlier.playlistId = playlist_songs.playlistId AND earlier.rowid < playlist_songs.rowid)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS pins (kind TEXT NOT NULL, `key` TEXT NOT NULL, pinnedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(kind, `key`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS search_history (`query` TEXT NOT NULL COLLATE NOCASE, " +
                        "searchedAt INTEGER NOT NULL, PRIMARY KEY(`query`))"
                )
                db.execSQL("CREATE TABLE IF NOT EXISTS lyrics (songId INTEGER NOT NULL, text TEXT NOT NULL, PRIMARY KEY(songId))")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN loudnessDb REAL")
            }
        }

        val MIGRATIONS = arrayOf(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)

        fun getDatabase(context: Context): MusicDatabase {
            return INSTANCE ?: synchronized(this) {
                // Checked again: two databases would not see each other's changes.
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MusicDatabase::class.java,
                    "music_database"
                )
                .addMigrations(*MIGRATIONS)
                // Only pre-release versions 1 and 2 have no upgrade path. Never widen this: it erases the library.
                .fallbackToDestructiveMigrationFrom(1, 2)
                .build()
                .also { INSTANCE = it }
            }
        }
    }
}

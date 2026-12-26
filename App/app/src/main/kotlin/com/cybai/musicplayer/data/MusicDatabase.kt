package com.cybai.musicplayer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Song::class, Playlist::class, PlaylistSongCrossRef::class, PlayEvent::class],
    version = 4,
    exportSchema = true
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playEventDao(): PlayEventDao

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

        fun getDatabase(context: Context): MusicDatabase {
            return INSTANCE ?: synchronized(this) {
                // Checked again: two databases would not see each other's changes.
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MusicDatabase::class.java,
                    "music_database"
                )
                .addMigrations(MIGRATION_3_4)
                // Only pre-release versions 1 and 2 have no upgrade path. Never widen this: it erases the library.
                .fallbackToDestructiveMigrationFrom(1, 2)
                .build()
                .also { INSTANCE = it }
            }
        }
    }
}

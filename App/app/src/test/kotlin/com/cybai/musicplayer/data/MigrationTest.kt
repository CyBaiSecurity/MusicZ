package com.cybai.musicplayer.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** The tables exactly as MusicZ 1.0 created them. Room checks the migrated result against the entities on opening. */
    private fun createVersion3() {
        context.deleteDatabase(NAME)
        val path = context.getDatabasePath(NAME).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE `songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, " +
                    "`filePath` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `sourceUrl` TEXT NOT NULL, `dateAdded` INTEGER NOT NULL, " +
                    "`playCount` INTEGER NOT NULL, `totalListenTimeMs` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, `thumbnailUrl` TEXT)"
            )
            db.execSQL("CREATE TABLE `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)")
            db.execSQL(
                "CREATE TABLE `playlist_songs` (`playlistId` INTEGER NOT NULL, `songId` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `songId`))"
            )
            db.execSQL("INSERT INTO songs VALUES (4, 'Old song', '/a.mp3', 1000, 'https://x', 5, 7, 9000, 1, NULL)")
            db.execSQL("INSERT INTO songs VALUES (3, 'Older song', '/b.mp3', 1000, 'https://y', 4, 0, 0, 0, NULL)")
            db.execSQL("INSERT INTO playlists VALUES (2, 'Road trip'), (5, 'Empty'), (6, 'Gym')")
            db.execSQL("INSERT INTO playlist_songs VALUES (2, 4), (6, 3), (2, 3), (6, 4)")
            db.version = 3
        }
    }

    @Test fun `upgrading from 1_0 keeps songs, likes, stats and playlists`() = runBlocking {
        createVersion3()
        val db = Room.databaseBuilder(context, MusicDatabase::class.java, NAME).addMigrations(*MusicDatabase.MIGRATIONS).build()
        val (song, older) = db.songDao().getAllSongs().first()
        assertEquals(Song(4, "Old song", "/a.mp3", 1000, "https://x", 5, 7, 9000, isFavorite = true), song)
        assertEquals(listOf("Road trip", "Empty", "Gym"), db.playlistDao().getAllPlaylists().first().map { it.name })
        // In the order they were added.
        assertEquals(listOf(song, older), db.playlistDao().getSongsInPlaylist(2).first())
        assertEquals(listOf(older, song), db.playlistDao().getSongsInPlaylist(6).first())
        assertTrue(db.playEventDao().eventsSinceOnce(0).isEmpty())
        assertTrue(db.pinDao().getPins().first().isEmpty())
        db.close()
    }

    @Test fun `upgrading from 2_0 keeps songs and measures their loudness again`() = runBlocking {
        createVersion3()
        // Up to version 5 with the real migrations, then filled in as 2.0 would have.
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(NAME).callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    MusicDatabase.MIGRATION_3_4.migrate(db)
                    MusicDatabase.MIGRATION_4_5.migrate(db)
                }
            }).build()
        )
        helper.writableDatabase.execSQL("UPDATE songs SET analyzedAt = 9, moods = 'RELAX', energy = 0.5 WHERE id = 4")
        // Could not be read, so it must not be tried on every start.
        helper.writableDatabase.execSQL("UPDATE songs SET analyzedAt = 9 WHERE id = 3")
        helper.close()

        val db = Room.databaseBuilder(context, MusicDatabase::class.java, NAME).addMigrations(*MusicDatabase.MIGRATIONS).build()
        val song = db.songDao().getSongById(4)!!
        assertEquals("RELAX", song.moods)
        assertEquals(7, song.playCount)
        assertEquals(listOf(4L), db.songDao().getSongsToAnalyze().map { it.id })
        db.songDao().saveAnalysis(4, 0.5f, null, -10f, "RELAX", 10)
        assertTrue(db.songDao().getSongsToAnalyze().isEmpty())
        assertEquals(listOf(SongLoudness(4, -10f)), db.songDao().getLoudness().first())
        db.close()
    }

    private companion object {
        const val NAME = "migration-test"
    }
}

package com.cybai.musicplayer.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LibraryScannerTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var db: MusicDatabase
    private var tags = FileTags(null, null, 1_000)
    private var whileReadingTags: suspend (File) -> Unit = {}

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MusicDatabase::class.java).build()
    }

    @After fun close() = db.close()

    private fun scan(dir: File = folder.root) = runBlocking {
        LibraryScanner(db) { file -> runBlocking { whileReadingTags(file) }; tags }.scan(dir)
    }

    private fun file(name: String) = File(folder.root, "$name.mp3").apply { writeText("audio") }

    private fun song(file: File, title: String = "Song") =
        Song(title = title, filePath = file.absolutePath, durationMs = 1_000, sourceUrl = "https://example.com/$title", dateAdded = 1)

    private fun visible() = runBlocking { db.songDao().getAllSongs().first() }

    /** A liked song with an artist, in a playlist and with history. */
    private suspend fun addLovedSong(file: File): Long {
        val id = db.songDao().insertSong(song(file).copy(artist = "Artist", isFavorite = true, playCount = 7))
        val playlist = db.playlistDao().insertPlaylist(Playlist(name = "Mix"))
        db.playlistDao().addSongToPlaylist(PlaylistSongCrossRef(playlist, id))
        db.playEventDao().insert(PlayEvent(0, id, 5, 1_000, 1_000, completed = true, skipped = false, hourOfDay = 1, dayOfWeek = 1))
        return id
    }

    @Test fun `a missing file hides the song and its return brings everything back`() = runBlocking {
        val file = file("a")
        val id = addLovedSong(file)
        val before = db.songDao().getSongById(id)

        file.delete()
        scan()
        assertTrue(visible().isEmpty())
        assertTrue(db.playlistDao().getSongsInPlaylist(1).first().isEmpty())
        assertEquals(listOf(id), db.songDao().getMissingSongs().first().map { it.id })

        file("a")
        scan()
        assertEquals(before, visible().single())
        assertEquals(listOf(id), db.playlistDao().getSongsInPlaylist(1).first().map { it.id })
        assertEquals(1, db.playEventDao().eventsSinceOnce(0).size)
    }

    @Test fun `an unreadable music folder deletes nothing`() = runBlocking {
        val id = addLovedSong(file("a"))
        folder.root.listFiles()!!.forEach { it.delete() }
        scan(File(folder.root, "gone"))
        assertEquals(id, db.songDao().getEverySong().single().id)
        assertEquals(1, db.playEventDao().eventsSinceOnce(0).size)
    }

    @Test fun `a download that is saved during the scan is not added twice`() = runBlocking {
        val file = file("a")
        whileReadingTags = { db.songDao().insertSong(song(it, "Downloaded")) }
        scan()
        assertEquals(listOf("Downloaded"), visible().map { it.title })
        assertEquals(file.absolutePath, visible().single().filePath)
    }

    @Test fun `a download that arrives during the scan is kept`() = runBlocking {
        file("a")
        whileReadingTags = { db.songDao().insertSong(song(file("b"), "New")) }
        scan()
        assertEquals(2, visible().size)
        whileReadingTags = {}
        scan()
        assertEquals(2, visible().size)
    }

    @Test fun `a song deleted during the scan stays deleted`() {
        file("a")
        whileReadingTags = { it.delete() }
        scan()
        assertTrue(visible().isEmpty())
    }

    @Test fun `new files get their title and artist from tags or the file name`() {
        file("Some Band - Some Song [dQw4w9WgXcQ]")
        scan()
        assertEquals("Some Song" to "Some Band", visible().single().let { it.title to it.artist })
    }
}

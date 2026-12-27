package com.cybai.musicplayer.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.util.Base64
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class LibraryScannerTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var db: MusicDatabase
    private val covers by lazy { folder.newFolder("covers") }
    private var tagReads = 0
    private var tags = FileTags(null, null, 1_000)
    private var whileReadingTags: suspend (File) -> Unit = {}

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MusicDatabase::class.java).build()
    }

    @After fun close() = db.close()

    private fun scan(dir: File = folder.root) = runBlocking {
        LibraryScanner(db, CoverStore(covers)) { file -> tagReads++; runBlocking { whileReadingTags(file) }; tags }.scan(dir)
    }

    private fun file(name: String) = File(folder.root, "$name.mp3").apply { writeText("audio") }

    private fun song(file: File, title: String = "Song") =
        Song(title = title, filePath = file.absolutePath, durationMs = 1_000, sourceUrl = "https://example.com/$title", dateAdded = 1)

    private fun visible() = runBlocking { db.songDao().getAllSongs().first() }

    /** A liked song with an artist, in a playlist and with history. */
    private suspend fun addLovedSong(file: File): Long {
        val id = db.songDao().insertSong(song(file).copy(artist = "Artist", isFavorite = true, playCount = 7))
        val playlist = db.playlistDao().insertPlaylist(Playlist(name = "Mix"))
        db.playlistDao().addSongs(playlist, listOf(id))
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
        folder.root.listFiles()!!.forEach { it.deleteRecursively() }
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

    private val picture = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==", Base64.DEFAULT
    )

    private fun onlySong() = runBlocking { db.songDao().getEverySong().single() }

    @Test fun `a new file brings its cover and album`() {
        file("a")
        tags = FileTags("Song", "Band", 1_000, "Record", picture)
        scan()
        assertEquals("Record", onlySong().album)
        assertArrayEquals(picture, File(onlySong().artworkPath!!).readBytes())
    }

    @Test fun `a song that was added before gets its cover and album, and keeps everything else`() = runBlocking {
        val id = addLovedSong(file("a"))
        val before = onlySong()
        tags = FileTags("Other title", "Other artist", 9, "Record", picture)
        scan()
        assertTrue(File(onlySong().artworkPath!!).exists())
        assertEquals(before.copy(album = "Record", artworkPath = onlySong().artworkPath), onlySong())
        assertEquals(listOf(id), db.playlistDao().getSongsInPlaylist(1).first().map { it.id })
        scan()
        assertEquals("a saved cover is not read again", 1, tagReads)
    }

    @Test fun `a lost cover comes back, and an album the user typed stays`() = runBlocking {
        db.songDao().insertSong(song(file("a")).copy(album = "Mine", artworkPath = "/gone/cover.img"))
        tags = FileTags(null, null, 1, "Record", picture)
        scan()
        assertTrue(File(onlySong().artworkPath!!).exists())
        assertEquals("Mine", onlySong().album)
    }

    @Test fun `a file without a picture is only read again after it changed`() = runBlocking {
        val file = file("a")
        db.songDao().insertSong(song(file).copy(artworkPath = "/gone/cover.img", thumbnailUrl = "https://example.com/c.jpg"))
        scan()
        scan()
        assertEquals(1, tagReads)
        assertEquals("https://example.com/c.jpg", onlySong().artwork)
        file.writeText("audio with a cover")
        tags = FileTags(null, null, 1, null, picture)
        scan()
        assertTrue(File(onlySong().artworkPath!!).exists())
    }

    @Test fun `something that is not a picture is no cover`() {
        file("a")
        tags = FileTags("Song", null, 1, null, "not a picture".toByteArray())
        scan()
        assertNull(onlySong().artworkPath)
    }

    @Test fun `songs with the same picture have their own covers`() = runBlocking {
        file("a")
        file("b")
        tags = FileTags(null, null, 1, null, picture)
        scan()
        val (a, b) = db.songDao().getEverySong()
        db.removeSong(a)
        assertFalse(File(a.artworkPath!!).exists())
        assertTrue(File(b.artworkPath!!).exists())
    }
}

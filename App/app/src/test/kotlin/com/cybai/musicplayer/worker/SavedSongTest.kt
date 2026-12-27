package com.cybai.musicplayer.worker

import android.app.Application
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cybai.musicplayer.data.CoverStore
import com.cybai.musicplayer.data.FileTags
import com.cybai.musicplayer.data.LibraryScanner
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** What happens to the library when a finished download is saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SavedSongTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val musicDir = app.getExternalFilesDir(Environment.DIRECTORY_MUSIC)!!
    private val db = Room.inMemoryDatabaseBuilder(app, MusicDatabase::class.java).build()
    private val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    @After fun close() = db.close()

    private fun file(name: String) = File(musicDir, "$name.mp3").apply { writeText("audio") }
    private fun info(title: String) = JSONObject().put("title", title).put("uploader", "Band").put("duration", 200)
    private var tags = FileTags(null, null, 1)
    private suspend fun save(url: String, file: File, info: JSONObject, cover: String? = null) = db.saveDownload(url, file, info, tags, cover)
    private suspend fun scan() = LibraryScanner(db, CoverStore(File(app.cacheDir, "covers"))) { tags }.scan(musicDir)

    @Test fun `a missing song that is added again keeps its like and playlists, even after a scan saw the new file`() = runBlocking {
        val liked = db.songDao().insertSong(Song(0, "Hello", "/gone/old.mp3", 1, url, 1, isFavorite = true, isAvailable = false))
        val playlist = db.playlistDao().insertPlaylist(Playlist(name = "Mix"))
        db.playlistDao().addSongs(playlist, listOf(liked))
        val file = file("Hello [dQw4w9WgXcQ]")
        scan()
        save(url, file, info("Hello"))
        val song = db.songDao().getEverySong().single()
        assertEquals(liked to true, song.id to song.isFavorite)
        assertTrue(song.isAvailable)
        assertEquals(listOf(liked), db.playlistDao().getSongsInPlaylist(playlist).first().map { it.id })
    }

    @Test fun `a title and artist the user corrected are kept, an automatic one is improved`() = runBlocking {
        val mine = file("raw upload name [abc]")
        val auto = file("Another raw name [def]")
        scan()
        val songs = db.songDao().getEverySong().associateBy { it.filePath }
        db.songDao().updateDetails(songs.getValue(mine.path).id, "My title", "My artist", null)
        save("https://example.com/abc", mine, info("raw upload name"))
        save("https://example.com/def", auto, info("Real name"))
        val after = db.songDao().getEverySong().associateBy { it.filePath }
        assertEquals("My title" to "My artist", after.getValue(mine.path).let { it.title to it.artist })
        assertEquals("Real name" to "Band", after.getValue(auto.path).let { it.title to it.artist })
    }

    @Test fun `different links never share a file name, one YouTube video always has the same`() {
        assertNotEquals(SongLink.fileNameTemplate("https://a.example.com/x/01.mp3"), SongLink.fileNameTemplate("https://b.example.com/y/01.mp3"))
        assertEquals("%(title).150B [%(id).60B].%(ext)s", SongLink.fileNameTemplate(url))
    }

    @Test fun `a file is only unused when no other song has it`() = runBlocking {
        val a = db.songDao().insertSong(Song(0, "A", "/same.mp3", 1, "u", 1))
        assertEquals(0, db.songDao().countOthersWithFile("/same.mp3", a))
        db.songDao().insertSong(Song(0, "B", "/same.mp3", 1, "v", 1))
        assertEquals(1, db.songDao().countOthersWithFile("/same.mp3", a))
    }

    @Test fun `YouTube Music names, album and cover are saved`() = runBlocking {
        val info = JSONObject().put("title", "Band - Hello (Official Audio)").put("track", "Hello").put("artist", "Band")
            .put("album", "Record").put("uploader", "Someone - Topic").put("release_year", 2020).put("duration", 200)
        save(url, file("Hello [dQw4w9WgXcQ]"), info, "/covers/new.img")
        val song = db.songDao().getEverySong().single()
        assertEquals(listOf("Hello", "Band", "Record", "/covers/new.img"), listOf(song.title, song.artist, song.album, song.artworkPath))
    }

    @Test fun `an artist channel without an artist field loses its Topic ending`() = runBlocking {
        save(url, file("Hello [dQw4w9WgXcQ]"), JSONObject().put("track", "Hello").put("channel", "Band - Topic"))
        assertEquals("Hello" to "Band", db.songDao().getEverySong().single().let { it.title to it.artist })
    }

    @Test fun `names a scan read from the new file do not count as the user's own`() = runBlocking {
        val file = file("Hello [dQw4w9WgXcQ]")
        tags = FileTags("Hello (Official Audio)", "Band", 1, "Record")
        scan()
        save(url, file, JSONObject().put("track", "Hello").put("artist", "Band").put("album", "Record"))
        assertEquals("Hello", db.songDao().getEverySong().single().title)
    }

    @Test fun `downloading again without a cover keeps the old one, a new cover replaces it`() = runBlocking {
        val old = File(app.cacheDir, "old.img").apply { writeText("x") }
        val file = file("Hello [dQw4w9WgXcQ]")
        save(url, file, info("Hello"), old.path)
        save(url, file, info("Hello"))
        assertEquals(old.path, db.songDao().getEverySong().single().artworkPath)
        assertTrue(old.exists())
        save(url, file, info("Hello"), "/covers/new.img")
        assertEquals("/covers/new.img", db.songDao().getEverySong().single().artworkPath)
        assertFalse(old.exists())
    }

    @Test fun `only a problem with tags or cover is tried again without them`() {
        assertTrue(Embedding.mayHaveFailed("ERROR: Postprocessing: Conversion failed!"))
        assertTrue(Embedding.mayHaveFailed("ERROR: Preprocessing: Error opening output files"))
        assertFalse(Embedding.mayHaveFailed("ERROR: [youtube] Private video"))
    }

    @Test fun `the artist inside the file is used when the site names nobody`() = runBlocking {
        tags = FileTags("Hello", "Band", 1, "Record")
        save("https://example.com/a", file("Hello [a]"), JSONObject().put("title", "Hello"))
        assertEquals("Band" to "Record", db.songDao().getEverySong().single().let { it.artist to it.album })
    }
}

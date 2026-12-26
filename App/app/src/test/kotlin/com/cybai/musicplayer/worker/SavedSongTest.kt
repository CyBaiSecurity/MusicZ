package com.cybai.musicplayer.worker

import android.app.Application
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cybai.musicplayer.data.FileTags
import com.cybai.musicplayer.data.LibraryScanner
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.PlaylistSongCrossRef
import com.cybai.musicplayer.data.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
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
    private suspend fun scan() = LibraryScanner(db) { FileTags(null, null, 1) }.scan(musicDir)

    @Test fun `a missing song that is added again keeps its like and playlists, even after a scan saw the new file`() = runBlocking {
        val liked = db.songDao().insertSong(Song(0, "Hello", "/gone/old.mp3", 1, url, 1, isFavorite = true, isAvailable = false))
        val playlist = db.playlistDao().insertPlaylist(Playlist(name = "Mix"))
        db.playlistDao().addSongToPlaylist(PlaylistSongCrossRef(playlist, liked))
        val file = file("Hello [dQw4w9WgXcQ]")
        scan()
        db.saveDownload(url, file, info("Hello"))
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
        db.songDao().updateDetails(songs.getValue(mine.path).id, "My title", "My artist")
        db.saveDownload("https://example.com/abc", mine, info("raw upload name"))
        db.saveDownload("https://example.com/def", auto, info("Real name"))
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
}

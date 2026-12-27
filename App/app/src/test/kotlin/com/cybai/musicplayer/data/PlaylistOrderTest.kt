package com.cybai.musicplayer.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaylistOrderTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MusicDatabase::class.java).build()
    private val dao = db.playlistDao()
    private var playlist = 0L

    @Before fun setUp() = runBlocking {
        (1L..5).forEach { db.songDao().insertSong(Song(it, "Song $it", "/$it.mp3", 1000, "u", it)) }
        playlist = dao.insertPlaylist(Playlist(name = "Mine"))
        dao.addSongs(playlist, listOf(3, 1, 2))
    }

    @After fun close() = db.close()

    private suspend fun shown() = dao.getSongsInPlaylist(playlist).first().map { it.id }

    @Test fun `songs stay in the order they were added, and adding one again does not move it`() = runBlocking {
        dao.addSongs(playlist, listOf(5, 3, 4))
        assertEquals(listOf(3L, 1L, 2L, 5L, 4L), shown())
    }

    @Test fun `a new order is kept, also for songs added later`() = runBlocking {
        dao.setOrder(playlist, listOf(2, 3, 1))
        dao.addSongs(playlist, listOf(4))
        assertEquals(listOf(2L, 3L, 1L, 4L), shown())
    }

    @Test fun `reordering leaves a song with a missing file where it was`() = runBlocking {
        db.songDao().setAvailable(1, false)
        assertEquals(listOf(3L, 2L), shown())
        dao.setOrder(playlist, listOf(2, 3))
        db.songDao().setAvailable(1, true)
        assertEquals(listOf(2L, 1L, 3L), shown())
    }

    @Test fun `removing a song or playlist leaves nothing behind`() = runBlocking {
        db.lyricsDao().save(Lyrics(3, "la la"))
        db.pinDao().pin(Pin(PinKind.PLAYLIST, playlist.toString(), 1))
        db.removeSong(db.songDao().getSongById(3)!!)
        assertEquals(listOf(1L, 2L), dao.getSongIds(playlist))
        assertNull(db.lyricsDao().getLyrics(3).first())

        db.removePlaylist(Playlist(playlist, "Mine"))
        assertTrue(dao.getSongIds(playlist).isEmpty() && db.pinDao().getPins().first().isEmpty())
        assertEquals(4, db.songDao().getEverySong().size)
    }

    @Test fun `searching again in another letter case keeps one entry`() = runBlocking {
        db.recentSearchDao().save(RecentSearch("Daft Punk", 1))
        db.recentSearchDao().save(RecentSearch("queen", 2))
        db.recentSearchDao().save(RecentSearch("daft punk", 3))
        assertEquals(listOf("daft punk", "queen"), db.recentSearchDao().getRecent(5).first().map { it.query })
    }
}

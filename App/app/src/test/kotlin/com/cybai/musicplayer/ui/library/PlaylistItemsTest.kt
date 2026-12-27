package com.cybai.musicplayer.ui.library

import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.PlaylistSongCrossRef
import com.cybai.musicplayer.data.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistItemsTest {
    private fun song(id: Long, cover: String? = null) = Song(id, "Song $id", "/$id.mp3", 1000, "u", id, thumbnailUrl = cover)
    private fun item(id: Long, name: String = "P$id", createdAt: Long = 0) =
        PlaylistItem(Playlist(id, name, createdAt), songCount = 0, covers = emptyList())

    private fun List<PlaylistItem>.ids() = map { it.playlist.id }

    @Test fun `recently added puts the newest first and dates old playlists by id`() {
        val items = listOf(item(1), item(2), item(3, createdAt = 500), item(4, createdAt = 900))
        assertEquals(listOf(4L, 3L, 2L, 1L), sortPlaylists(items, PlaylistSort.RECENT).ids())
    }

    @Test fun `A to Z ignores capitals and accents, and keeps equal names in a fixed order`() {
        val items = listOf(item(1, "zumba"), item(2, "Été"), item(3, "apple"), item(4, "Focus"), item(6, "Zumba 2"), item(5, "apple"))
        assertEquals(listOf(3L, 5L, 2L, 4L, 1L, 6L), sortPlaylists(items, PlaylistSort.NAME).ids())
    }

    @Test fun `each playlist gets its own songs, and an empty one stays`() {
        val entries = listOf(PlaylistSongCrossRef(1, 11), PlaylistSongCrossRef(1, 10, 1), PlaylistSongCrossRef(3, 10))
        val items = playlistItems(listOf(Playlist(1, "A"), Playlist(2, "B"), Playlist(3, "C")), entries, listOf(song(10, "x"), song(11, "y")))
        assertEquals(listOf(2, 0, 1), items.map { it.songCount })
        assertEquals(listOf(listOf(11L, 10L), emptyList(), listOf(10L)), items.map { item -> item.covers.map { it.id } })
    }

    @Test fun `covers are the first four different ones, and unknown songs are not counted`() {
        val songs = listOf(song(1, "a"), song(2, "a"), song(3), song(4, "b"), song(5, "c"), song(6, "d"), song(7, "e"))
        val entries = (1L..8L).mapIndexed { i, id -> PlaylistSongCrossRef(1, id, i) }
        val item = playlistItems(listOf(Playlist(1, "A")), entries, songs).single()
        assertEquals(7, item.songCount)
        assertEquals(listOf(1L, 4L, 5L, 6L), item.covers.map { it.id })
    }
}

package com.cybai.musicplayer.ui.library

import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.PlaylistSongCrossRef
import com.cybai.musicplayer.data.Song
import java.text.Collator

enum class PlaylistSort(val label: String) { RECENT("Recently added"), NAME("A to Z") }

/** Everything one row in the list of playlists shows. */
data class PlaylistItem(val playlist: Playlist, val songCount: Int, val covers: List<Song>)

/** [entries] must be in playlist order, so the covers are those of the first songs. */
fun playlistItems(playlists: List<Playlist>, entries: List<PlaylistSongCrossRef>, songs: List<Song>): List<PlaylistItem> {
    val songsById = songs.associateBy { it.id }
    val entriesByPlaylist = entries.groupBy { it.playlistId }
    return playlists.map { playlist ->
        val inPlaylist = entriesByPlaylist[playlist.id].orEmpty().mapNotNull { songsById[it.songId] }
        PlaylistItem(
            playlist,
            songCount = inPlaylist.size,
            covers = inPlaylist.filter { it.artwork != null }.distinctBy { it.artwork }.take(4)
        )
    }
}

fun sortPlaylists(items: List<PlaylistItem>, sort: PlaylistSort): List<PlaylistItem> = when (sort) {
    // Old playlists have no creation time, but ids only go up, so the id gives the same order.
    PlaylistSort.RECENT ->
        items.sortedWith(compareByDescending<PlaylistItem> { it.playlist.createdAt }.thenByDescending { it.playlist.id })
    PlaylistSort.NAME -> {
        // Puts "Été" next to "Ete", not after "Z".
        val collator = Collator.getInstance()
        items.sortedWith { a, b ->
            val byName = collator.compare(a.playlist.name, b.playlist.name)
            if (byName != 0) byName else a.playlist.id.compareTo(b.playlist.id)
        }
    }
}

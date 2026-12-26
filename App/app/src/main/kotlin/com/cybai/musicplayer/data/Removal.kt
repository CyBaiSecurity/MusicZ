package com.cybai.musicplayer.data

import androidx.room.withTransaction
import java.io.File

/** Deletes the song and everything stored about it. The audio file itself is left to the caller. */
suspend fun MusicDatabase.removeSong(song: Song) {
    withTransaction {
        playlistDao().deleteSongFromAllPlaylists(song.id)
        playEventDao().deleteForSong(song.id)
        lyricsDao().delete(song.id)
        songDao().deleteSong(song)
    }
    song.artworkPath?.let { File(it).delete() }
}

suspend fun MusicDatabase.removePlaylist(playlist: Playlist) = withTransaction {
    playlistDao().removeAllSongsFromPlaylist(playlist.id)
    pinDao().unpin(PinKind.PLAYLIST, playlist.id.toString())
    playlistDao().deletePlaylistRow(playlist.id)
}

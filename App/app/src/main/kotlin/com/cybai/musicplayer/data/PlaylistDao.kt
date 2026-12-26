package com.cybai.musicplayer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY id")
    fun getAllPlaylists(): Flow<List<Playlist>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun getPlaylist(playlistId: Long): Flow<Playlist?>

    @Insert
    suspend fun insertPlaylist(playlist: Playlist): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("UPDATE playlists SET lastPlayedAt = :playedAt WHERE id = :playlistId")
    suspend fun setLastPlayed(playlistId: Long, playedAt: Long)

    /** Use `MusicDatabase.removePlaylist`, which also cleans up the other tables. */
    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistRow(playlistId: Long)

    @Query("""
        SELECT songs.* FROM songs INNER JOIN playlist_songs ON songs.id = playlist_songs.songId
        WHERE playlist_songs.playlistId = :playlistId AND songs.isAvailable = 1
        ORDER BY playlist_songs.position, playlist_songs.rowid
    """)
    fun getSongsInPlaylist(playlistId: Long): Flow<List<Song>>

    /** Every playlist's visible songs in order, so a list of playlists needs only one query. */
    @Query("""
        SELECT playlist_songs.* FROM playlist_songs INNER JOIN songs ON songs.id = playlist_songs.songId
        WHERE songs.isAvailable = 1 ORDER BY playlistId, position, playlist_songs.rowid
    """)
    fun getAllPlaylistSongs(): Flow<List<PlaylistSongCrossRef>>

    /** Includes songs whose file is missing. */
    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position, rowid")
    suspend fun getSongIds(playlistId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistSongs(songs: List<PlaylistSongCrossRef>)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun lastPosition(playlistId: Long): Int

    /** Adds to the end, in the given order. Songs that are already in the playlist keep their place. */
    @Transaction
    suspend fun addSongs(playlistId: Long, songIds: List<Long>) {
        val start = lastPosition(playlistId) + 1
        insertPlaylistSongs(songIds.mapIndexed { i, songId -> PlaylistSongCrossRef(playlistId, songId, start + i) })
    }

    @Query("UPDATE playlist_songs SET position = :position WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun setPosition(playlistId: Long, songId: Long, position: Int)

    /** Saves the order shown on screen. Songs that are not shown, because their file is missing, keep their place. */
    @Transaction
    suspend fun setOrder(playlistId: Long, shownSongIds: List<Long>) {
        val stored = getSongIds(playlistId)
        val shown = shownSongIds.filter(stored.toHashSet()::contains).distinct()
        val moving = shown.toHashSet()
        val next = shown.iterator()
        stored.map { if (it in moving) next.next() else it }.forEachIndexed { i, songId -> setPosition(playlistId, songId, i) }
    }

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)

    /** Puts [to] in every playlist that has [from], at the same place. */
    @Query("INSERT OR IGNORE INTO playlist_songs (playlistId, songId, position) SELECT playlistId, :to, position FROM playlist_songs WHERE songId = :from")
    suspend fun copyPlaces(from: Long, to: Long)

    @Query("DELETE FROM playlist_songs WHERE songId = :songId")
    suspend fun deleteSongFromAllPlaylists(songId: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun removeAllSongsFromPlaylist(playlistId: Long)
}

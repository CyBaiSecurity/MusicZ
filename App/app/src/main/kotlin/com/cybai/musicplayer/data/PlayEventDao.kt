package com.cybai.musicplayer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface PlayEventDao {
    @Insert
    suspend fun insert(event: PlayEvent): Long

    /** Newest first. */
    @Query("SELECT * FROM play_events WHERE startedAt >= :since ORDER BY startedAt DESC")
    suspend fun eventsSinceOnce(since: Long): List<PlayEvent>

    @Query("DELETE FROM play_events WHERE songId = :songId")
    suspend fun deleteForSong(songId: Long)

    @Query("DELETE FROM play_events")
    suspend fun deleteAll()
}

package com.cybai.musicplayer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    fun getLyrics(songId: Long): Flow<Lyrics?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(lyrics: Lyrics)

    @Query("DELETE FROM lyrics WHERE songId = :songId")
    suspend fun delete(songId: Long)
}

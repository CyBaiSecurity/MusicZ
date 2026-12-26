package com.cybai.musicplayer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PinDao {
    /** Newest first. */
    @Query("SELECT * FROM pins ORDER BY pinnedAt DESC")
    fun getPins(): Flow<List<Pin>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pin(pin: Pin)

    @Query("DELETE FROM pins WHERE kind = :kind AND `key` = :key")
    suspend fun unpin(kind: PinKind, key: String)
}

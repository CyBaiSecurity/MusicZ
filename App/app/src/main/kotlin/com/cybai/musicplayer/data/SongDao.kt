package com.cybai.musicplayer.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    @Query("SELECT * FROM songs WHERE isAvailable = 1 ORDER BY dateAdded DESC")
    fun getAllSongs(): Flow<List<Song>>

    @Query("SELECT * FROM songs WHERE filePath = :path LIMIT 1")
    suspend fun getSongByPath(path: String): Song?

    /** Two songs can share a file, so it may only be deleted with the last of them. */
    @Query("SELECT COUNT(*) FROM songs WHERE filePath = :path AND id != :songId")
    suspend fun countOthersWithFile(path: String, songId: Long): Int

    @Query("UPDATE songs SET isAvailable = :isAvailable WHERE id = :songId")
    suspend fun setAvailable(songId: Long, isAvailable: Boolean)

    /** Songs hidden because their file is missing. */
    @Query("SELECT * FROM songs WHERE isAvailable = 0")
    fun getMissingSongs(): Flow<List<Song>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: Song): Long

    @Delete
    suspend fun deleteSong(song: Song)

    @Query("UPDATE songs SET playCount = playCount + 1 WHERE id = :songId")
    suspend fun incrementPlayCount(songId: Long)

    @Query("UPDATE songs SET totalListenTimeMs = totalListenTimeMs + :timeMs WHERE id = :songId")
    suspend fun updateListenTime(songId: Long, timeMs: Long)

    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun getSongById(id: Long): Song?

    @Query("SELECT * FROM songs WHERE isFavorite = 1 AND isAvailable = 1 ORDER BY dateAdded DESC")
    fun getFavoriteSongs(): Flow<List<Song>>

    @Query("UPDATE songs SET isFavorite = :isFavorite WHERE id = :songId")
    suspend fun updateFavoriteStatus(songId: Long, isFavorite: Boolean)

    @Query("UPDATE songs SET playCount = 0, totalListenTimeMs = 0")
    suspend fun resetAllStats()

    @Query("SELECT * FROM songs WHERE isAvailable = 1")
    suspend fun getAllSongsOnce(): List<Song>

    /** Includes songs whose file is missing. */
    @Query("SELECT * FROM songs")
    suspend fun getEverySong(): List<Song>

    /** Also songs analyzed before loudness was stored. Those have an energy; files that cannot be read have neither. */
    @Query("""
        SELECT * FROM songs WHERE isAvailable = 1
        AND (analyzedAt IS NULL OR (loudnessDb IS NULL AND energy IS NOT NULL))
    """)
    suspend fun getSongsToAnalyze(): List<Song>

    /** Leaves moods alone when the user has set them by hand. */
    @Query("""
        UPDATE songs SET energy = :energy, tempoBpm = :tempoBpm, loudnessDb = :loudnessDb, analyzedAt = :analyzedAt,
        moods = CASE WHEN moodsEditedByUser = 1 THEN moods ELSE :moods END WHERE id = :songId
    """)
    suspend fun saveAnalysis(songId: Long, energy: Float?, tempoBpm: Float?, loudnessDb: Float?, moods: String?, analyzedAt: Long)

    @Query("SELECT id, loudnessDb FROM songs WHERE loudnessDb IS NOT NULL")
    fun getLoudness(): Flow<List<SongLoudness>>

    @Query("UPDATE songs SET moods = :moods, moodsEditedByUser = 1 WHERE id = :songId")
    suspend fun setUserMoods(songId: Long, moods: String?)

    /** Clears [Song.analyzedAt] because moods depend on the title and artist too. */
    @Query("UPDATE songs SET title = :title, artist = :artist, album = :album, analyzedAt = NULL WHERE id = :songId")
    suspend fun updateDetails(songId: Long, title: String, artist: String?, album: String?)

    /** In no particular order; ids that no longer exist are left out. */
    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun getSongsByIds(ids: List<Long>): List<Song>

    /** Songs whose cover still has to be saved on the phone. */
    @Query("SELECT * FROM songs WHERE artworkPath IS NULL AND thumbnailUrl IS NOT NULL")
    suspend fun getSongsWithoutSavedArtwork(): List<Song>

    @Query("UPDATE songs SET artworkPath = :path WHERE id = :songId")
    suspend fun setArtworkPath(songId: Long, path: String?)

    /** Never replaces an album name that is already there. */
    @Query("UPDATE songs SET album = :album WHERE id = :songId AND album IS NULL")
    suspend fun addAlbum(songId: Long, album: String)

    @Query("UPDATE songs SET notInterested = :notInterested WHERE id = :songId")
    suspend fun setNotInterested(songId: Long, notInterested: Boolean)
}

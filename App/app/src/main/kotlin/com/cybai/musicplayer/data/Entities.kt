package com.cybai.musicplayer.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "songs")
data class Song(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val durationMs: Long,
    val sourceUrl: String,
    val dateAdded: Long,
    val playCount: Int = 0,
    val totalListenTimeMs: Long = 0,
    val isFavorite: Boolean = false,
    val thumbnailUrl: String? = null,
    val artist: String? = null,
    /** Free-text tags/genres from the source, comma separated. Input for mood detection. */
    val tags: String? = null,
    /** Comma separated [com.cybai.musicplayer.mood.Mood] names. Read through `song.moodSet`. */
    val moods: String? = null,
    /** True once the user picked moods by hand; automatic analysis must never overwrite them. */
    @ColumnInfo(defaultValue = "0") val moodsEditedByUser: Boolean = false,
    /** 0 (calm) to 1 (intense), measured from the audio. */
    val energy: Float? = null,
    val tempoBpm: Float? = null,
    /** When analysis last finished (also set when it failed, so it is not retried forever). */
    val analyzedAt: Long? = null,
    /** False while the audio file is missing. The song is hidden, but keeps its likes, playlists and history. */
    @ColumnInfo(defaultValue = "1") val isAvailable: Boolean = true
)

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: Long
)

/** One listen of one song. The raw signal every recommendation is computed from. */
@Entity(
    tableName = "play_events",
    indices = [Index("songId"), Index("startedAt")]
)
data class PlayEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val startedAt: Long,
    /** Time actually heard, excluding seeks and pauses. */
    val listenedMs: Long,
    val durationMs: Long,
    /** Reached the end, or heard at least 80% of it. */
    val completed: Boolean,
    /** The user moved on by choice before 30 s and before half of the song. */
    val skipped: Boolean,
    /** Local time when it started, so "what you play in the evening" survives time zone changes. */
    val hourOfDay: Int,
    val dayOfWeek: Int
)

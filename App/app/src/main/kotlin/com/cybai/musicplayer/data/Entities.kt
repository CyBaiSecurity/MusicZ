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
    @ColumnInfo(defaultValue = "1") val isAvailable: Boolean = true,
    val album: String? = null,
    /** Place on the album, from 1. */
    val trackNumber: Int? = null,
    /** Cover saved on this phone, so it shows without internet. Show covers through [artwork]. */
    val artworkPath: String? = null,
    /** The user asked not to have it recommended. It stays in the library. */
    @ColumnInfo(defaultValue = "0") val notInterested: Boolean = false,
    /** Belongs to the phone's own music, not to MusicZ: its file must never be deleted from here. */
    @ColumnInfo(defaultValue = "0") val isImported: Boolean = false,
    /** Average level in decibels, measured from the audio; 0 is the loudest possible. For [com.cybai.musicplayer.playback.EvenVolume]. */
    val loudnessDb: Float? = null
) {
    val artwork: String? get() = artworkPath ?: thumbnailUrl
}

data class SongLoudness(val id: Long, val loudnessDb: Float)

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Zero for playlists made before this was stored. */
    @ColumnInfo(defaultValue = "0") val createdAt: Long = 0,
    val lastPlayedAt: Long? = null
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: Long,
    /** Order within the playlist. Gaps are fine. */
    @ColumnInfo(defaultValue = "0") val position: Int = 0
)

enum class PinKind { PLAYLIST, ARTIST, ALBUM }

/** Something kept at the top of the Library. [key] is the playlist id, or the key from [LibraryIndex]. */
@Entity(tableName = "pins", primaryKeys = ["kind", "key"])
data class Pin(val kind: PinKind, val key: String, val pinnedAt: Long)

@Entity(tableName = "search_history")
data class RecentSearch(
    @PrimaryKey @ColumnInfo(collate = ColumnInfo.NOCASE) val query: String,
    val searchedAt: Long
)

/** Lyrics the user added: plain text, or LRC with a time on each line. */
@Entity(tableName = "lyrics")
data class Lyrics(@PrimaryKey val songId: Long, val text: String)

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

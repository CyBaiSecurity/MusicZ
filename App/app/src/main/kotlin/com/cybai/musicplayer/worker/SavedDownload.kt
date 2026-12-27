package com.cybai.musicplayer.worker

import androidx.room.withTransaction
import com.cybai.musicplayer.data.FileTags
import com.cybai.musicplayer.data.LibraryScanner
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** [Song.sourceUrl] of songs found by the library scan. */
private const val LOCAL_SOURCE = "local_sync"

/** Puts a finished download in the library, or brings back the song it belongs to. [info] comes from yt-dlp, [tags] from the file. */
suspend fun MusicDatabase.saveDownload(url: String, file: File, info: JSONObject, tags: FileTags, artworkPath: String?): Song {
    val channel = info.text("uploader") ?: info.text("channel")
    val details = SongDetails.from(
        // YouTube Music knows the plain song name; the title is what the video is called.
        rawTitle = info.text("track") ?: info.text("title") ?: file.nameWithoutExtension,
        // Some sites name nobody, while the file itself does.
        artist = info.text("artist") ?: tags.artist.takeIf { channel == null },
        channel = channel
    )
    // Some sites do not report a length.
    val durationMs = (info.optDouble("duration", 0.0) * 1000).toLong().takeIf { it > 0 } ?: tags.durationMs
    var oldCover: String? = null
    val saved = withTransaction {
        val dao = songDao()
        // The library scan may have added the finished file already. Reusing its id keeps
        // playlists and listening history attached.
        val everySong = dao.getEverySong()
        val scanned = everySong.find { it.filePath == file.absolutePath }
        // Its file went missing earlier; this download brings the song back.
        val missing = SongLink.findSaved(url, everySong.filter { !it.isAvailable })
        val existing = missing ?: scanned
        if (missing != null && scanned != null && missing.id != scanned.id) {
            playlistDao().copyPlaces(scanned.id, missing.id)
            playlistDao().deleteSongFromAllPlaylists(scanned.id)
            playEventDao().moveToSong(scanned.id, missing.id)
            dao.deleteSong(scanned)
        }
        // The user may have corrected the title and artist. Only a name taken from the file is replaced.
        val keepsNames = existing != null &&
            (existing.sourceUrl != LOCAL_SOURCE || SongDetails(existing.title, existing.artist) !in setOf(LibraryScanner.detailsFromName(file), LibraryScanner.detailsFrom(file, tags)))
        val base = existing ?: Song(
            title = details.title, filePath = file.absolutePath, durationMs = 0,
            sourceUrl = url, dateAdded = System.currentTimeMillis()
        )
        val song = base.copy(
            title = if (keepsNames) base.title else details.title,
            artist = if (keepsNames) base.artist ?: details.artist else details.artist,
            album = base.album ?: info.text("album") ?: tags.album,
            artworkPath = artworkPath ?: base.artworkPath,
            isFavorite = base.isFavorite || scanned?.isFavorite == true,
            filePath = file.absolutePath,
            isAvailable = true,
            sourceUrl = url,
            durationMs = durationMs,
            thumbnailUrl = info.text("thumbnail"),
            tags = tagsOf(info),
            analyzedAt = null
        )
        oldCover = base.artworkPath.takeIf { it != song.artworkPath }
        song.copy(id = dao.insertSong(song))
    }
    oldCover?.let { File(it).delete() }
    return saved
}

private fun tagsOf(info: JSONObject): String? =
    (listOfNotNull(info.text("genre")) + info.texts("genres") + info.texts("categories") + info.texts("tags"))
        .flatMap { it.split(',') }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .take(40)
        .joinToString(",")
        .ifEmpty { null }

internal fun JSONObject.text(key: String): String? =
    if (isNull(key)) null else optString(key).trim().ifEmpty { null }

private fun JSONObject.texts(key: String): List<String> {
    val array: JSONArray = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).map { array.optString(it) }
}

package com.cybai.musicplayer.data

import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.room.withTransaction
import com.cybai.musicplayer.worker.SongDetails
import java.io.File

data class FileTags(val title: String?, val artist: String?, val durationMs: Long)

/**
 * Matches the library with the files in the music folder. It never deletes a song: the folder can be empty for a
 * while (storage not ready, backup restored without audio), so a song without a file is only hidden.
 */
class LibraryScanner(
    private val database: MusicDatabase,
    private val readTags: (File) -> FileTags = ::readTagsFromFile
) {
    private val songDao = database.songDao()

    suspend fun scan(musicDir: File) {
        // Each file is checked after its row was read. A download moves its file in before it writes the row,
        // so a song that finishes during the scan is always seen as present.
        val known = songDao.getEverySong()
        for (song in known) {
            val exists = File(song.filePath).exists()
            if (exists != song.isAvailable) songDao.setAvailable(song.id, exists)
        }

        val knownPaths = known.mapTo(HashSet()) { it.filePath }
        val files = musicDir.listFiles { file -> file.isFile && file.extension.equals("mp3", ignoreCase = true) } ?: return
        for (file in files) {
            if (file.absolutePath in knownPaths) continue
            val song = songFrom(file, readTags(file))
            database.withTransaction {
                // Reading tags takes a while; meanwhile the song may have been saved by its download, or deleted.
                if (songDao.getSongByPath(song.filePath) == null && file.exists()) songDao.insertSong(song)
            }
        }
    }

    private fun songFrom(file: File, tags: FileTags): Song {
        val details = SongDetails.from(tags.title ?: nameOnly(file), tags.artist, null)
        return Song(
            title = details.title, artist = details.artist, filePath = file.absolutePath,
            durationMs = tags.durationMs, sourceUrl = "local_sync", dateAdded = System.currentTimeMillis()
        )
    }

    companion object {
        /** Downloads are named "Title [id].mp3". */
        private val downloadId = Regex("""\s\[[^\[\]\s]+]$""")

        private fun nameOnly(file: File) =
            file.nameWithoutExtension.replace(downloadId, "").ifBlank { file.nameWithoutExtension }

        /** What a scanned song is called when its file has no tags. */
        fun detailsFromName(file: File): SongDetails = SongDetails.from(nameOnly(file), null, null)

        private fun readTagsFromFile(file: File): FileTags {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                fun text(key: Int) = retriever.extractMetadata(key)?.trim()?.ifEmpty { null }
                FileTags(
                    text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                )
            } catch (e: RuntimeException) {
                Log.w("LibraryScanner", "Could not read ${file.name}", e)
                FileTags(null, null, 0L)
            } finally {
                retriever.release()
            }
        }
    }
}

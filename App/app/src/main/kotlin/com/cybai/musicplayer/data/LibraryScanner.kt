package com.cybai.musicplayer.data

import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.room.withTransaction
import com.cybai.musicplayer.worker.SongDetails
import java.io.File

/** What the audio file says about itself. [picture] is the cover inside it. */
class FileTags(
    val title: String?,
    val artist: String?,
    val durationMs: Long,
    val album: String? = null,
    val picture: ByteArray? = null
)

/**
 * Matches the library with the files in the music folder. It never deletes a song: the folder can be empty for a
 * while (storage not ready, backup restored without audio), so a song without a file is only hidden.
 */
class LibraryScanner(
    private val database: MusicDatabase,
    private val covers: CoverStore,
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
        val files = musicDir.listFiles(SongFiles::isSong) ?: return
        for (file in files) {
            if (file.absolutePath in knownPaths) continue
            val tags = readTags(file)
            val song = songFrom(file, tags)
            val id = database.withTransaction {
                // Reading tags takes a while; meanwhile the song may have been saved by its download, or deleted.
                if (songDao.getSongByPath(song.filePath) == null && file.exists()) songDao.insertSong(song) else null
            } ?: continue
            saveCover(file, tags)?.let { songDao.setArtworkPath(id, it) }
        }
        addMissingCovers(known)
    }

    /** For songs added before covers were saved, and covers that were lost, such as on a new phone. */
    private suspend fun addMissingCovers(known: List<Song>) {
        for (song in known) {
            if (song.artworkPath?.let { File(it).exists() } == true) continue
            val file = File(song.filePath)
            if (!file.exists()) continue
            val tags = if (covers.isKnownWithoutPicture(file)) null else readTags(file)
            val cover = tags?.let { saveCover(file, it) }
            // A lost cover is forgotten, so that the one on the internet can show.
            if (cover != song.artworkPath) songDao.setArtworkPath(song.id, cover)
            if (song.album == null) tags?.album?.let { songDao.addAlbum(song.id, it) }
        }
    }

    private fun saveCover(file: File, tags: FileTags): String? {
        val cover = tags.picture?.let { covers.save(file, it) }
        if (tags.picture == null) covers.markWithoutPicture(file)
        return cover
    }

    private fun songFrom(file: File, tags: FileTags): Song {
        val details = detailsFrom(file, tags)
        return Song(
            title = details.title, artist = details.artist, album = tags.album, filePath = file.absolutePath,
            durationMs = tags.durationMs, sourceUrl = "local_sync", dateAdded = System.currentTimeMillis()
        )
    }

    companion object {
        /** Downloads are named "Title [id].mp3". */
        private val downloadId = Regex("""\s\[[^\[\]\s]+]$""")

        private fun nameOnly(file: File) =
            file.nameWithoutExtension.replace(downloadId, "").ifBlank { file.nameWithoutExtension }

        /** What a scanned song is called. */
        fun detailsFrom(file: File, tags: FileTags): SongDetails =
            SongDetails.from(tags.title ?: nameOnly(file), tags.artist, null)

        /** What a scanned song is called when its file has no tags. */
        fun detailsFromName(file: File): SongDetails = SongDetails.from(nameOnly(file), null, null)

        fun readTagsFromFile(file: File): FileTags {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                fun text(key: Int) = retriever.extractMetadata(key)?.trim()?.ifEmpty { null }
                FileTags(
                    text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                    text(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                    retriever.embeddedPicture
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

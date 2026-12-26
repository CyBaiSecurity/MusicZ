package com.cybai.musicplayer.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.LibraryAnalysisWorker
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class DownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val database = MusicDatabase.getDatabase(applicationContext)
    private val dao = database.songDao()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString("url") ?: return@withContext failure("That link did not work.")

        SongLink.findSaved(url, dao.getAllSongsOnce())?.let {
            return@withContext Result.success(workDataOf(KEY_TITLE to it.title, KEY_ALREADY_SAVED to true))
        }

        val musicDir = applicationContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            ?: return@withContext failure("Phone storage is not available.")
        // Same volume as musicDir, so the finished file appears there in one step and the library
        // scan never picks up a half-converted song.
        val tempDir = File(applicationContext.externalCacheDir ?: applicationContext.cacheDir, "downloads/$id")

        try {
            // Without this the system may stop a long download and start it over later.
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Continuing without a notification", e)
        }

        try {
            YoutubeDL.getInstance().init(applicationContext)
            FFmpeg.getInstance().init(applicationContext)

            // Interruptible so that cancelling also stops the yt-dlp process.
            val response = runInterruptible { download(url, musicDir, tempDir) }
            val info = response.out.lineSequence().lastOrNull { it.startsWith(MARKER) }
                ?.let { JSONObject(it.removePrefix(MARKER)) }
            val file = info?.text("filepath")?.let(::File)
            if (info == null || file == null || !file.exists()) {
                Log.e(TAG, "No finished file reported: ${response.err}")
                return@withContext failure("The song could not be saved. Try again.")
            }

            val song = save(url, file, info)
            tempDir.deleteRecursively()
            LibraryAnalysisWorker.enqueue(applicationContext)
            Result.success(workDataOf(KEY_TITLE to song.title))
        } catch (e: CancellationException) {
            // The system stopped the work and will run it again with the same id. The partial file lets it resume.
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Download failed", e)
            tempDir.deleteRecursively()
            failure(friendlyError(e.message.orEmpty()))
        }
    }

    private fun download(url: String, musicDir: File, tempDir: File): YoutubeDLResponse {
        val request = YoutubeDLRequest(url).apply {
            addOption("-x")
            addOption("--audio-format", "mp3")
            addOption("--audio-quality", "0")
            addOption("--no-mtime")
            addOption("--no-playlist")
            // --no-playlist does nothing for a link to an album or set; without this all of it is saved.
            addOption("--playlist-items", "1")
            addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
            addOption("--referer", "https://www.google.com/")
            // --print turns on quiet mode, which hides progress unless asked for.
            addOption("--progress")
            addOption("--newline")
            addOption("-P", "home:${musicDir.absolutePath}")
            addOption("-P", "temp:${tempDir.absolutePath}")
            addOption("-o", "%(title).150B [%(id).60B].%(ext)s")
            addOption(
                "--print",
                "after_move:$MARKER%(.{title,artist,uploader,channel,duration,thumbnail,filepath,genre,genres,categories,tags})j"
            )
        }
        var lastProgress = -1
        return YoutubeDL.getInstance().execute(request) { progress, _, _ ->
            val percent = progress.toInt()
            if (percent > lastProgress) {
                lastProgress = percent
                setProgressAsync(workDataOf(KEY_PROGRESS to percent))
            }
        }
    }

    private suspend fun save(url: String, file: File, info: JSONObject): Song {
        val details = SongDetails.from(
            rawTitle = info.text("title") ?: file.nameWithoutExtension,
            artist = info.text("artist"),
            channel = info.text("uploader") ?: info.text("channel")
        )
        // Some sites do not report a length.
        val durationMs = (info.optDouble("duration", 0.0) * 1000).toLong().takeIf { it > 0 } ?: readDuration(file)
        return database.withTransaction {
            // The library scan may have added the finished file already. Reusing its id keeps
            // playlists and listening history attached.
            val everySong = dao.getEverySong()
            val existing = everySong.find { it.filePath == file.absolutePath }
                // Its file went missing earlier; this download brings the song back.
                ?: SongLink.findSaved(url, everySong.filter { !it.isAvailable })
            val isKnownSong = existing != null && existing.sourceUrl != LOCAL_SOURCE
            val base = existing ?: Song(
                title = details.title, filePath = file.absolutePath, durationMs = 0,
                sourceUrl = url, dateAdded = System.currentTimeMillis()
            )
            val song = base.copy(
                // The user may have corrected these.
                title = if (isKnownSong) base.title else details.title,
                artist = if (isKnownSong) base.artist ?: details.artist else details.artist,
                filePath = file.absolutePath,
                isAvailable = true,
                sourceUrl = url,
                durationMs = durationMs,
                thumbnailUrl = info.text("thumbnail"),
                tags = tagsOf(info),
                analyzedAt = null
            )
            dao.insertSong(song)
            song
        }
    }

    private fun readDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not read the length of ${file.name}", e)
            0L
        } finally {
            retriever.release()
        }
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

    override suspend fun getForegroundInfo(): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Adding music", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Adding a song")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun failure(message: String) = Result.failure(workDataOf(KEY_ERROR to message))

    private fun friendlyError(details: String): String {
        fun has(vararg parts: String) = parts.any { details.contains(it, ignoreCase = true) }
        return when {
            has("No space left") -> "Your phone is out of storage. Free up some space and try again."
            has("Unsupported URL", "is not a valid URL") -> "This link is not supported."
            has("not a bot", "HTTP Error 429") -> "The site is blocking requests right now. Try again later."
            has("confirm your age", "age-restricted") -> "This song is age-restricted and can't be added."
            has("Private video", "members-only", "Sign in", "login required") -> "This song is private or needs an account."
            has("in your country", "geo restrict", "geo-restrict") -> "This song is not available in your country."
            has("Video unavailable", "has been removed", "HTTP Error 404") -> "This song is no longer available."
            has("getaddrinfo", "Failed to resolve", "Unable to download webpage", "timed out", "Connection reset", "Network is unreachable") ->
                "The connection dropped. Check your internet and try again."
            else -> "The song could not be added. Try again in a moment."
        }
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).trim().ifEmpty { null }

    private fun JSONObject.texts(key: String): List<String> {
        val array: JSONArray = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { array.optString(it) }
    }

    companion object {
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        const val KEY_TITLE = "title"
        const val KEY_ALREADY_SAVED = "already_saved"

        /** [Song.sourceUrl] of songs found by the library scan. */
        private const val LOCAL_SOURCE = "local_sync"
        private const val TAG = "DownloadWorker"
        private const val MARKER = "MUSICZ_JSON "
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 4201
    }
}

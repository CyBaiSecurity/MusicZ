package com.cybai.musicplayer.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.cybai.musicplayer.data.CoverStore
import com.cybai.musicplayer.data.LibraryScanner
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.mood.LibraryAnalysisWorker
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL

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

            val response = downloadWithTags(url, musicDir, tempDir)
            val info = response.out.lineSequence().lastOrNull { it.startsWith(MARKER) }
                ?.let { JSONObject(it.removePrefix(MARKER)) }
            val file = info?.text("filepath")?.let(::File)
            if (info == null || file == null || !file.exists()) {
                Log.e(TAG, "No finished file reported: ${response.err}")
                return@withContext failure("The song could not be saved. Try again.")
            }

            val tags = LibraryScanner.readTagsFromFile(file)
            val picture = tags.picture ?: info.text("thumbnail")?.let { runInterruptible { fetchPicture(it) } }
            val cover = picture?.let { CoverStore.of(applicationContext).save(file, it) }
            val song = database.saveDownload(url, file, info, tags, cover)
            if (!Id3Names.write(file, song.title, song.artist, song.album)) Log.w(TAG, "Kept the names yt-dlp wrote in ${file.name}")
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

    /** For files without a cover inside. A song is fine without one, so this never fails the download. */
    private fun fetchPicture(address: String): ByteArray? = try {
        URL(address).openConnection().run {
            connectTimeout = 10_000
            readTimeout = 10_000
            getInputStream().use { it.readBytes() }
        }
    } catch (e: IOException) {
        Log.w(TAG, "No cover from $address", e)
        null
    }

    private suspend fun downloadWithTags(url: String, musicDir: File, tempDir: File): YoutubeDLResponse {
        for (embedding in Embedding.attempts.dropLast(1)) {
            try {
                return download(url, musicDir, tempDir, embedding)
            } catch (e: YoutubeDLException) {
                if (!Embedding.mayHaveFailed(e.message.orEmpty())) throw e
                Log.w(TAG, "Trying again with less inside the file", e)
            }
        }
        return download(url, musicDir, tempDir, Embedding.attempts.last())
    }

    private suspend fun download(
        url: String, musicDir: File, tempDir: File, embedding: List<Pair<String, String?>>
    ): YoutubeDLResponse {
        // A conversion that was cut off leaves an .mp3 that yt-dlp would take for a finished one.
        tempDir.walk().filter { it.extension == "mp3" }.forEach { it.delete() }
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
            addOption("-o", SongLink.fileNameTemplate(url))
            addOption(
                "--print",
                "after_move:$MARKER%(.{title,track,artist,album,release_year,uploader,channel,duration,thumbnail,filepath,genre,genres,categories,tags})j"
            )
            embedding.forEach { (option, value) -> if (value == null) addOption(option) else addOption(option, value) }
        }
        var lastProgress = -1
        // Interruptible so that cancelling also stops the yt-dlp process.
        return runInterruptible {
            YoutubeDL.getInstance().execute(request) { progress, _, _ ->
                val percent = progress.toInt()
                if (percent > lastProgress) {
                    lastProgress = percent
                    setProgressAsync(workDataOf(KEY_PROGRESS to percent))
                }
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        NotificationManagerCompat.from(applicationContext).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW).setName("Adding music").build()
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

    companion object {
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        const val KEY_TITLE = "title"
        const val KEY_ALREADY_SAVED = "already_saved"

        private const val TAG = "DownloadWorker"
        private const val MARKER = "MUSICZ_JSON "
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 4201
    }
}

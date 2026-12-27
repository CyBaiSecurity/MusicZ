package com.cybai.musicplayer.mood

import android.content.Context
import android.os.Process
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.data.SongDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Fills in energy, tempo and moods for songs that have none. Each song is saved on its own, so when the system
 * stops the work the next run continues where this one ended.
 */
class LibraryAnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        try {
            val songDao = MusicDatabase.getDatabase(applicationContext).songDao()
            for (song in songDao.getSongsToAnalyze()) analyze(songDao, song)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Library analysis stopped", e)
            Result.failure()
        }
    }

    private suspend fun analyze(songDao: SongDao, song: Song) {
        try {
            val features = runInterruptible { atBackgroundPriority { AudioAnalyzer.analyze(song.filePath) } }
            val moods = MoodClassifier.classify(song.title, song.artist, song.tags, features)
            songDao.saveAnalysis(
                song.id, features?.energy, features?.tempoBpm, features?.loudnessDb, Mood.format(moods), System.currentTimeMillis()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not analyze song ${song.id}", e)
            songDao.saveAnalysis(song.id, null, null, null, null, System.currentTimeMillis())
        }
    }

    /** Keeps scrolling and playback smooth. The thread is shared, so its priority is put back. */
    private inline fun <T> atBackgroundPriority(block: () -> T): T {
        val thread = Process.myTid()
        val before = Process.getThreadPriority(thread)
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try {
            return block()
        } finally {
            Process.setThreadPriority(before)
        }
    }

    companion object {
        private const val TAG = "LibraryAnalysis"

        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "library_analysis",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<LibraryAnalysisWorker>()
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build()
            )
        }
    }
}

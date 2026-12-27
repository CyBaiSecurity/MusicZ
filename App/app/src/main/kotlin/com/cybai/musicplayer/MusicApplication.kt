package com.cybai.musicplayer

import android.app.Application
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Unpacks large files the first time, so never on the main thread. DownloadWorker waits for the same init.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                YoutubeDL.getInstance().init(this@MusicApplication)
                FFmpeg.getInstance().init(this@MusicApplication)
                YoutubeDL.getInstance().updateYoutubeDL(this@MusicApplication)
            } catch (e: Exception) {
                Log.e("MusicApplication", "Could not prepare or update yt-dlp", e)
            }
        }
    }
}

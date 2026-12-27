package com.cybai.musicplayer.playback

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Choices from the Settings page that the player follows at once. The page and the player share one instance. */
class PlaybackSettings private constructor(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _evenVolume = MutableStateFlow(preferences.getBoolean(KEY_EVEN_VOLUME, true))
    val evenVolume = _evenVolume.asStateFlow()

    fun setEvenVolume(on: Boolean) {
        _evenVolume.value = on
        preferences.edit().putBoolean(KEY_EVEN_VOLUME, on).apply()
    }

    companion object {
        private const val KEY_EVEN_VOLUME = "even_volume"

        @Volatile
        private var instance: PlaybackSettings? = null

        fun get(context: Context): PlaybackSettings = instance ?: synchronized(this) {
            instance ?: PlaybackSettings(context.applicationContext).also { instance = it }
        }
    }
}

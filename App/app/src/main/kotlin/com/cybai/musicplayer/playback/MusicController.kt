package com.cybai.musicplayer.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.recommend.RadioTuning
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The UI's view of [PlaybackService]. All state comes from the player, so it is right after a reconnect too. */
class MusicController(context: Context) {
    private val appContext = context.applicationContext

    private val _currentSongId = MutableStateFlow<Long?>(null)
    val currentSongId = _currentSongId.asStateFlow()

    /** Stays true through the short buffering between songs, so the button does not flicker. */
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _shuffleModeEnabled = MutableStateFlow(false)
    val shuffleModeEnabled = _shuffleModeEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode = _repeatMode.asStateFlow()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong = _currentSong.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration = _duration.asStateFlow()

    /** In play order, also while shuffled. */
    private val _queue = MutableStateFlow<List<MediaItem>>(emptyList())
    val queue = _queue.asStateFlow()

    /** Header for the player, such as "Relax mix". Null when nothing was chosen yet. */
    private val _queueTitle = MutableStateFlow<String?>(null)
    val queueTitle = _queueTitle.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex = _currentIndex.asStateFlow()

    /** Wall-clock end of the sleep timer, or null when off. */
    private val _sleepTimerEndsAt = MutableStateFlow<Long?>(null)
    val sleepTimerEndsAt = _sleepTimerEndsAt.asStateFlow()

    private val _tuning = MutableStateFlow(RadioTuning.ALL)
    /** What autoplay leans towards. Back to all with every newly started queue. */
    val tuning = _tuning.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = ArrayDeque<(MediaController) -> Unit>()
    private var positionJob: Job? = null
    private var released = false

    init {
        connect()
        scope.launch {
            _currentSongId.collectLatest { id ->
                _currentSong.value = id?.let { MusicDatabase.getDatabase(appContext).songDao().getSongById(it) }
            }
        }
    }

    // region Connection

    private fun connect() {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).setListener(SessionListener()).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture === future) {
                try {
                    onConnected(future.get())
                } catch (e: Exception) {
                    Log.e(TAG, "Could not connect to the player", e)
                    controllerFuture = null
                    pending.clear()
                }
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    @OptIn(UnstableApi::class)
    private fun onConnected(c: MediaController) {
        controller = c
        c.addListener(PlayerListener())
        updateQueue(c)
        updateState(c)
        updateExtras(c.sessionExtras)
        while (pending.isNotEmpty()) pending.removeFirst()(c)
    }

    /** Runs [action] now, or as soon as the player is connected. Reconnects if the service was stopped. */
    private fun withController(action: (MediaController) -> Unit) {
        if (released) return
        val c = controller
        if (c != null) {
            action(c)
            return
        }
        pending.addLast(action)
        if (controllerFuture == null) connect()
    }

    private inner class SessionListener : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) = updateExtras(extras)

        override fun onDisconnected(controller: MediaController) {
            if (this@MusicController.controller !== controller) return
            this@MusicController.controller = null
            controllerFuture = null
            positionJob?.cancel()
            _isPlaying.value = false
            _currentSongId.value = null
            _queue.value = emptyList()
            _queueTitle.value = null
            _currentIndex.value = 0
            _currentPosition.value = 0
            _duration.value = 0
            _sleepTimerEndsAt.value = null
            _tuning.value = RadioTuning.ALL
            // A new service starts with both off.
            _shuffleModeEnabled.value = false
            _repeatMode.value = Player.REPEAT_MODE_OFF
        }
    }

    fun release() {
        released = true
        pending.clear()
        scope.cancel()
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    // endregion
    // region State

    private inner class PlayerListener : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) updateQueue(player)
            updateState(player)
        }
    }

    private fun updateQueue(p: Player) {
        _queue.value = List(p.mediaItemCount) { p.getMediaItemAt(it) }
    }

    private fun updateState(p: Player) {
        _currentSongId.value = p.currentMediaItem?.mediaId?.toLongOrNull()
        _currentIndex.value = p.currentMediaItemIndex
        _shuffleModeEnabled.value = p.shuffleModeEnabled
        _repeatMode.value = p.repeatMode
        _queueTitle.value = p.playlistMetadata.title?.toString()
        _isPlaying.value = p.playWhenReady &&
            (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING) &&
            p.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        updatePosition(p)
        if (!_isPlaying.value) {
            positionJob?.cancel()
        } else if (positionJob?.isActive != true) {
            positionJob = scope.launch {
                while (isActive) {
                    delay(500)
                    updatePosition(p)
                }
            }
        }
    }

    private fun updatePosition(p: Player) {
        _currentPosition.value = p.currentPosition
        _duration.value = p.duration.takeIf { it > 0 } ?: p.currentMediaItem?.libraryDurationMs ?: 0L
    }

    private fun updateExtras(extras: Bundle) {
        _tuning.value = PlaybackService.tuningFrom(extras)
        _sleepTimerEndsAt.value = extras.getLong(PlaybackService.EXTRA_SLEEP_ENDS_AT).takeIf { it > 0 }
    }

    // endregion
    // region Starting music

    fun playSongs(songs: List<Song>, startIndex: Int = 0, title: String, shuffle: Boolean = false) =
        start(songs, startIndex, title, shuffle)

    /** Plays [song] and then [next]. A song that is already playing just carries on. */
    fun playRadio(song: Song, next: List<Song>) = withController { c ->
        val title = "${song.title} radio"
        if (c.currentMediaItem?.mediaId == song.id.toString()) {
            c.shuffleModeEnabled = false
            resetTuning(c)
            c.replaceQueueAroundCurrent(next.map { it.toMediaItem(radio = true) })
            c.playlistMetadata = MediaMetadata.Builder().setTitle(title).build()
            play(c)
        } else {
            start(listOf(song) + next, 0, title, radio = true)
        }
    }

    private fun start(songs: List<Song>, startIndex: Int, title: String?, shuffle: Boolean = false, radio: Boolean = false) {
        if (songs.isEmpty()) return
        // The first song of a radio is the one the user picked.
        val items = songs.mapIndexed { i, song -> song.toMediaItem(radio = radio && i > 0) }
        val index = if (shuffle) songs.indices.random() else startIndex.coerceIn(songs.indices)
        withController { c ->
            c.shuffleModeEnabled = false
            resetTuning(c)
            c.setMediaItems(items, index, 0L)
            c.playlistMetadata = MediaMetadata.Builder().setTitle(title).build()
            // Turned on after the songs are in, so the service remembers their normal order.
            if (shuffle) c.shuffleModeEnabled = true
            c.prepare()
            c.play()
        }
    }

    /** Swaps the songs autoplay or a radio lined up for new ones that lean towards [tuning]. */
    fun setTuning(tuning: RadioTuning) = withController { sendTuning(it, tuning, refill = true) }

    private fun resetTuning(c: MediaController) {
        if (_tuning.value != RadioTuning.ALL) sendTuning(c, RadioTuning.ALL, refill = false)
    }

    private fun sendTuning(c: MediaController, tuning: RadioTuning, refill: Boolean) {
        val args = Bundle().apply {
            putString(PlaybackService.EXTRA_TUNING, tuning.name)
            putBoolean(PlaybackService.EXTRA_REFILL, refill)
        }
        c.sendCustomCommand(PlaybackService.TUNING_COMMAND, args)
    }

    // endregion
    // region Queue

    fun playNext(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) start(listOf(song), 0, null) else c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }

    /** Adds after everything the user chose, but before songs the app put at the end. */
    fun addToQueue(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) {
            start(listOf(song), 0, null)
        } else {
            var index = c.mediaItemCount
            while (index - 1 > c.currentMediaItemIndex && c.getMediaItemAt(index - 1).isSuggestion) index--
            c.addMediaItem(index, song.toMediaItem())
        }
    }

    fun moveQueueItem(from: Int, to: Int) = withController { c ->
        val indices = 0 until c.mediaItemCount
        if (from in indices && to in indices && from != to) c.moveMediaItem(from, to)
    }

    fun removeQueueItem(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    /** Undo for [removeQueueItem]. */
    fun insertQueueItem(index: Int, item: MediaItem) = withController { c ->
        c.addMediaItem(index.coerceIn(0, c.mediaItemCount), item)
    }

    fun removeSongEverywhere(songId: Long) = withController { c ->
        val id = songId.toString()
        // The playing entry goes last, so playback moves on only once and never onto the same song.
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (i != c.currentMediaItemIndex && c.getMediaItemAt(i).mediaId == id) c.removeMediaItem(i)
        }
        if (c.currentMediaItem?.mediaId == id) c.removeMediaItem(c.currentMediaItemIndex)
    }

    fun skipToQueueItem(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            play(c)
        }
    }

    // endregion
    // region Transport

    fun togglePlayPause() = withController { c -> if (_isPlaying.value) c.pause() else play(c) }

    fun pause() = withController { it.pause() }

    fun resume() = withController(::play)

    private fun play(c: MediaController) {
        when (c.playbackState) {
            Player.STATE_IDLE -> c.prepare()
            Player.STATE_ENDED -> c.seekToDefaultPosition()
        }
        c.play()
    }

    /** Past the last song this goes back to the first, so the button always does something. */
    fun skipToNext() = withController { c ->
        if (c.hasNextMediaItem()) c.seekToNextMediaItem() else if (c.mediaItemCount > 0) c.seekToDefaultPosition(0)
        prepareIfStopped(c)
    }

    /** Restarts the song when more than 3 s in, else goes to the one before. */
    fun skipToPrevious() = withController { c ->
        c.seekToPrevious()
        prepareIfStopped(c)
    }

    private fun prepareIfStopped(c: MediaController) {
        if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0) c.prepare()
    }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun toggleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Null turns the timer off. */
    fun setSleepTimer(durationMs: Long?) = withController { c ->
        c.sendCustomCommand(
            PlaybackService.SLEEP_TIMER_COMMAND,
            Bundle().apply { putLong(PlaybackService.EXTRA_SLEEP_DURATION, durationMs ?: 0L) }
        )
    }

    // endregion

    private companion object {
        const val TAG = "MusicController"
    }
}

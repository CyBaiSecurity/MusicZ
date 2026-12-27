package com.cybai.musicplayer.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.cybai.musicplayer.MainActivity
import com.cybai.musicplayer.R
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.recommend.RadioTuning
import com.cybai.musicplayer.recommend.RecommendationRepository
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Outlives the service, so the last listen is still written while the service is being destroyed. */
private val databaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** One at a time and in order, also when a new service starts while the old one is still saving. */
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
private val queueFileDispatcher = Dispatchers.IO.limitedParallelism(1)

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val database by lazy { MusicDatabase.getDatabase(this) }
    private val recommendations by lazy { RecommendationRepository(this) }

    private var listen: Listen? = null
    private var playCounted = false
    private var playingSince: Long? = null
    private var tickJob: Job? = null

    private var failuresInARow = 0
    private var autoplayJob: Job? = null
    private var tuning = RadioTuning.ALL
    /** Songs started since the player opened, oldest first, each one once. */
    private val heard = LinkedHashSet<Long>()
    /** Empty while not shuffled. */
    private var orderBeforeShuffle: List<Long?> = emptyList()

    private val queueFile by lazy { QueueFile(filesDir) }
    /** False until this player has had songs. Before that, its empty queue must not replace the saved one. */
    private var ownsSavedQueue = false
    private lateinit var restoreJob: Job
    private var startedByButton = false

    private var sleepJob: Job? = null
    private var sleepDeadline = 0L
    /** Wall-clock, zero when off. */
    private var sleepEndsAt = 0L

    /** Two things set the volume; [applyVolume] multiplies them. */
    private var sleepFade = 1f
    private var evenVolume = true
    private var loudness: Map<Long, Float> = emptyMap()

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            // Retrying a local file that cannot be read only adds seconds of silence before the next song.
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0)))
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        // Shuffle moves the items themselves, so the queue on screen is always the order that plays.
        player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(0))
        player.addListener(PlayerListener())

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(SessionCallback())
            .build()
        restoreJob = serviceScope.launch { restoreQueue() }
        serviceScope.launch {
            PlaybackSettings.get(this@PlaybackService).evenVolume.collect {
                evenVolume = it
                applyVolume()
            }
        }
        serviceScope.launch {
            database.songDao().getLoudness().distinctUntilChanged().collect { songs ->
                loudness = songs.associate { it.id to it.loudnessDb }
                applyVolume()
            }
        }
    }

    private inner class PlayerListener : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAYLIST_METADATA_CHANGED
                )
            ) saveQueue()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                // The clock behind delay() stops in deep sleep, so a timer that ran out while paused may still be pending.
                if (sleepJob?.isActive == true && SystemClock.elapsedRealtime() >= sleepDeadline) setSleepTimer(0)
                playingSince = SystemClock.elapsedRealtime()
                if (listen == null) beginListen()
                startTicking()
            } else {
                tickJob?.cancel()
                addHeardTime()
                playingSince = null
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            applyVolume()
            val auto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            finishListen(reachedEnd = auto, movedOnByChoice = !auto)
            // Also songs skipped while they were still loading.
            if (player.playWhenReady) rememberHeard(mediaItem)
            if (player.isPlaying) {
                playingSince = SystemClock.elapsedRealtime()
                beginListen()
            } else {
                playingSince = null
            }
            extendQueueIfEnding()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) finishListen(reachedEnd = true, movedOnByChoice = false)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            // Repeating the queue means the songs the user chose, not the ones autoplay added.
            if (repeatMode == Player.REPEAT_MODE_ALL) serviceScope.launch { removeAutoplaySongs() } else extendQueueIfEnding()
        }

        // The queue may only be changed after this callback: the session still has to handle the current event.
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            serviceScope.launch { applyShuffleMode() }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Could not play ${player.currentMediaItem?.mediaId}", error)
            finishListen(reachedEnd = false, movedOnByChoice = false)
            serviceScope.launch { if (player.playerError != null) skipBrokenSong() }
        }
    }

    // region Listening history

    private fun beginListen() {
        val item = player.currentMediaItem
        val songId = item?.mediaId?.toLongOrNull()
        listen = songId?.let { Listen(it, System.currentTimeMillis(), player.duration.takeIf { ms -> ms > 0 } ?: item.libraryDurationMs) }
        playCounted = false
        rememberHeard(item)
    }

    private fun rememberHeard(item: MediaItem?) {
        val songId = item?.mediaId?.toLongOrNull() ?: return
        heard.remove(songId)
        heard.add(songId)
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            var ticks = 0
            while (isActive) {
                delay(TICK_MS)
                if (++ticks % TICKS_PER_SAVE == 0) saveQueue()
                val duration = player.duration
                if (duration > 0) listen?.durationMs = duration
                addHeardTime()
                // Covers songs removed from the end of the queue after this one started.
                if (duration > 0 && duration - player.currentPosition < NEAR_END_MS) extendQueueIfEnding()
            }
        }
    }

    /** Heard time is clock time while sound plays, so seeks and pauses never count. */
    private fun addHeardTime() {
        val current = listen ?: return
        val since = playingSince ?: return
        val now = SystemClock.elapsedRealtime()
        val heard = now - since
        playingSince = now
        if (heard <= 0) return
        current.heardMs += heard
        val countPlay = !playCounted && current.countsAsPlay
        if (countPlay) playCounted = true
        val dao = database.songDao()
        databaseScope.launch {
            dao.updateListenTime(current.songId, heard)
            if (countPlay) dao.incrementPlayCount(current.songId)
        }
    }

    private fun finishListen(reachedEnd: Boolean, movedOnByChoice: Boolean) {
        addHeardTime()
        val finished = listen ?: return
        listen = null
        if (finished.isLongEnough) failuresInARow = 0
        val event = finished.toEvent(reachedEnd, movedOnByChoice) ?: return
        val db = database
        databaseScope.launch {
            // Deleting a song ends its listen; do not bring its history back.
            if (db.songDao().getSongById(event.songId) != null) db.playEventDao().insert(event)
        }
    }

    // endregion
    // region Queue

    private fun skipBrokenSong() {
        failuresInARow++
        val triedAll = player.repeatMode != Player.REPEAT_MODE_OFF && failuresInARow >= player.mediaItemCount
        when {
            triedAll -> player.pause()
            player.hasNextMediaItem() -> {
                player.seekToNextMediaItem()
                player.prepare()
            }
            player.repeatMode == Player.REPEAT_MODE_OFF -> extendQueueIfEnding(afterError = true)
            else -> player.pause()
        }
    }

    private fun isOnLastItem() = player.repeatMode == Player.REPEAT_MODE_OFF &&
        player.mediaItemCount > 0 && player.currentMediaItemIndex == player.mediaItemCount - 1

    private fun removeAutoplaySongs() {
        autoplayJob?.cancel()
        for (i in player.mediaItemCount - 1 downTo player.currentMediaItemIndex + 1) {
            if (player.getMediaItemAt(i).addedByAutoplay) player.removeMediaItem(i)
        }
    }

    /** Autoplay. After [afterError] the player is stopped and waits here for something it can play. */
    private fun extendQueueIfEnding(afterError: Boolean = false) {
        if (!isOnLastItem()) return
        val current = player.currentMediaItem ?: return
        val endedBefore = player.playbackState == Player.STATE_ENDED
        autoplayJob?.cancel()
        // Newest first: when the current song has just been deleted, the one before it sets the direction.
        val played = (player.currentMediaItemIndex downTo 0).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        autoplayJob = serviceScope.launch {
            val song = played.firstNotNullOfOrNull { database.songDao().getSongById(it) }
            val picks = song?.let { pickAutoplaySongs(it, queuedIds()) }.orEmpty()

            // The user may have changed the queue in the meantime.
            if (!isOnLastItem() || player.currentMediaItem?.queueId != current.queueId) return@launch
            val items = picks.map { it.toMediaItem(autoplay = true) }
            if (items.isEmpty()) {
                if (afterError) player.pause()
                return@launch
            }
            player.addMediaItems(items)
            val endedWhileWaiting = !endedBefore && player.playbackState == Player.STATE_ENDED
            if (afterError || endedWhileWaiting) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    /** Songs not heard yet, then ones not heard lately, so a small library plays on. */
    private suspend fun pickAutoplaySongs(song: Song, queue: List<Long?>, count: Int = AUTOPLAY_COUNT): List<Song> {
        val current = player.currentMediaItemIndex
        val exclude = AutoplayExclusions.heardOrComing(queue, current, heard)
        val fresh = recommendations.radio(song, exclude, count, tuning)
        if (fresh.size >= count) return fresh
        val librarySize = database.songDao().getAllSongsOnce().count { !it.notInterested }
        // Every song failed in a row: going round again would never end.
        if (failuresInARow >= librarySize) return fresh
        val tooRecent = AutoplayExclusions.tooRecent(queue.getOrNull(current), heard, librarySize)
        val coming = queue.drop(current).filterNotNull()
        return fresh + recommendations.radio(song, tooRecent + coming + fresh.map { it.id }, count - fresh.size, tuning)
    }

    private fun queuedIds() = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId.toLongOrNull() }

    /** With [refill], songs the app had lined up are swapped for new picks. The user's own choices stay. */
    private fun setTuning(newTuning: RadioTuning, refill: Boolean) {
        tuning = newTuning
        publishExtras()
        val current = player.currentMediaItem ?: return
        if (!refill || player.repeatMode == Player.REPEAT_MODE_ALL) return
        autoplayJob?.cancel()
        autoplayJob = serviceScope.launch {
            val song = current.mediaId.toLongOrNull()?.let { database.songDao().getSongById(it) } ?: return@launch
            val staying = queuedIds().filterIndexed { i, _ -> i <= player.currentMediaItemIndex || !player.getMediaItemAt(i).isSuggestion }
            val playing = { player.currentMediaItem?.mediaId }
            val items = pickAutoplaySongs(song, staying, RETUNE_COUNT).map { it.toMediaItem(autoplay = true) }.filter { it.mediaId != playing() }
            if (items.isEmpty()) return@launch
            val old = player.mediaItemCount
            // Added first, so the player never finds itself on the last song.
            player.addMediaItems(items)
            for (i in old - 1 downTo player.currentMediaItemIndex + 1) {
                if (player.getMediaItemAt(i).isSuggestion) player.removeMediaItem(i)
            }
        }
    }

    private fun applyShuffleMode() {
        val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }
        if (items.isEmpty()) return
        val ids = items.map { it.queueId }
        // False for a queue that replaced the shuffled one.
        val isShuffled = ids.toHashSet().let { now -> orderBeforeShuffle.any { it != null && it in now } }
        if (player.shuffleModeEnabled == isShuffled) return
        val current = player.currentMediaItemIndex
        val order: List<Int>
        if (isShuffled) {
            order = QueueOrder.restored(ids, items.map { it.addedByAutoplay }, current, orderBeforeShuffle)
            orderBeforeShuffle = emptyList()
        } else {
            order = QueueOrder.shuffled(items.size, current)
            orderBeforeShuffle = ids
        }
        // Everything but the playing item is swapped out around it, so the sound never stops.
        val position = order.indexOf(current)
        player.removeMediaItems(current + 1, items.size)
        player.removeMediaItems(0, current)
        player.addMediaItems(order.drop(position + 1).map(items::get))
        player.addMediaItems(0, order.take(position).map(items::get))
        extendQueueIfEnding()
    }

    // endregion
    // region Queue kept after a restart

    private fun saveQueue() {
        if (player.mediaItemCount > 0) ownsSavedQueue = true
        if (!ownsSavedQueue) return
        val queue = SavedQueue(
            songs = List(player.mediaItemCount) {
                val item = player.getMediaItemAt(it)
                // Zero is never a song in the library, so items from other apps are left out when the queue comes back.
                SavedQueue.Entry(item.mediaId.toLongOrNull() ?: 0L, item.addedByAutoplay, item.addedByRadio)
            },
            currentIndex = player.currentMediaItemIndex,
            positionMs = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition.coerceAtLeast(0L),
            title = player.playlistMetadata.title?.toString(),
            repeatMode = player.repeatMode
        )
        val file = queueFile
        databaseScope.launch(queueFileDispatcher) {
            try {
                file.write(queue)
            } catch (e: IOException) {
                Log.w(TAG, "Could not save the queue", e)
            }
        }
    }

    /** Leaves the player unprepared: no sound and no notification until the user presses play. */
    private suspend fun restoreQueue() {
        val file = queueFile
        val saved = withContext(queueFileDispatcher) { file.read() } ?: return
        val songs = saved.songs.map { it.songId }.distinct().chunked(MAX_IDS_PER_QUERY)
            .flatMap { database.songDao().getSongsByIds(it) }
            .filter { it.isAvailable }
            .associateBy { it.id }
        val queue = saved.keepOnly(songs.keys)
        // The user may have started something in the meantime.
        if (queue.songs.isEmpty() || ownsSavedQueue || player.mediaItemCount > 0) return
        if (player.repeatMode == Player.REPEAT_MODE_OFF) player.repeatMode = queue.repeatMode
        player.playlistMetadata = MediaMetadata.Builder().setTitle(queue.title).build()
        player.setMediaItems(
            queue.songs.map { songs.getValue(it.songId).toMediaItem(it.autoplay, it.radio) }, queue.currentIndex, queue.positionMs
        )
    }

    /** Android ends the app when a service started by a button never shows a notification, even with nothing to play. */
    private fun answerButtonWithoutMusic() {
        if (!startedByButton) return
        startedByButton = false
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(NOTHING_TO_PLAY_CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.app_name)).build()
        )
        val notification = NotificationCompat.Builder(this, NOTHING_TO_PLAY_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.app_name))
            .build()
        try {
            startForeground(NOTHING_TO_PLAY_ID, notification)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: IllegalStateException) {
            // Android refuses this in the background unless a button has just started the service.
            Log.w(TAG, "Could not answer the play button", e)
        }
    }

    // endregion
    // region Volume and sleep timer

    private fun applyVolume() {
        val songId = player.currentMediaItem?.mediaId?.toLongOrNull()
        player.volume = sleepFade * if (evenVolume) EvenVolume.volumeFor(loudness[songId]) else 1f
    }

    private fun fadeTo(fade: Float) {
        sleepFade = fade
        applyVolume()
    }

    private fun setSleepTimer(durationMs: Long) {
        sleepJob?.cancel()
        fadeTo(1f)
        if (durationMs <= 0) {
            publishSleepTimer(0)
            return
        }
        sleepDeadline = SystemClock.elapsedRealtime() + durationMs
        publishSleepTimer(System.currentTimeMillis() + durationMs)
        sleepJob = serviceScope.launch {
            while (true) {
                val left = sleepDeadline - SystemClock.elapsedRealtime()
                if (left <= 0) break
                if (left <= FADE_MS) {
                    fadeTo(left.toFloat() / FADE_MS)
                    delay(100)
                } else {
                    delay((left - FADE_MS).coerceAtMost(10_000))
                }
            }
            player.pause()
            fadeTo(1f)
            publishSleepTimer(0)
        }
    }

    private fun publishSleepTimer(endsAt: Long) {
        sleepEndsAt = endsAt
        publishExtras()
    }

    private fun publishExtras() {
        mediaSession?.setSessionExtras(Bundle().apply {
            putLong(EXTRA_SLEEP_ENDS_AT, sleepEndsAt)
            putString(EXTRA_TUNING, tuning.name)
        })
    }

    // endregion

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val default = super.onConnect(session, controller)
            if (controller.packageName != packageName) return default
            return MediaSession.ConnectionResult.accept(
                default.availableSessionCommands.buildUpon().add(SLEEP_TIMER_COMMAND).add(TUNING_COMMAND).build(),
                default.availablePlayerCommands
            )
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand) {
                SLEEP_TIMER_COMMAND -> setSleepTimer(args.getLong(EXTRA_SLEEP_DURATION))
                TUNING_COMMAND -> setTuning(tuningFrom(args), args.getBoolean(EXTRA_REFILL))
                else -> return super.onCustomCommand(session, controller, customCommand, args)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            val playable = mediaItems.mapNotNull { item ->
                val uri = item.requestMetadata.mediaUri
                if (item.localConfiguration != null) item else uri?.let { item.buildUpon().setUri(it).build() }
            }
            // Refused, not empty: an empty list would clear the queue. A voice search carries only words, for example.
            return if (playable.isEmpty() && mediaItems.isNotEmpty()) Futures.immediateFailedFuture(UnsupportedOperationException())
            else Futures.immediateFuture(playable)
        }

        /** Play was pressed on a headset or an old notification while the player was empty. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                restoreJob.join()
                if (player.mediaItemCount == 0) {
                    answerButtonWithoutMusic()
                    result.setException(UnsupportedOperationException("No saved queue"))
                } else {
                    val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }
                    result.set(
                        MediaSession.MediaItemsWithStartPosition(items, player.currentMediaItemIndex, player.currentPosition)
                    )
                }
            }
            return result
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) startedByButton = true
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val active = player.playWhenReady && player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
        if (!active) stopSelf()
    }

    override fun onDestroy() {
        finishListen(reachedEnd = false, movedOnByChoice = false)
        saveQueue()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackService"
        private const val TICK_MS = 5_000L
        private const val TICKS_PER_SAVE = 3
        private const val NEAR_END_MS = 20_000L
        private const val FADE_MS = 4_000L
        private const val AUTOPLAY_COUNT = 10
        private const val RETUNE_COUNT = 20
        /** Older Android versions allow 999 values in one query. */
        private const val MAX_IDS_PER_QUERY = 900
        private const val NOTHING_TO_PLAY_CHANNEL = "nothing_to_play"
        private const val NOTHING_TO_PLAY_ID = 7301

        val SLEEP_TIMER_COMMAND = SessionCommand("com.cybai.musicplayer.SLEEP_TIMER", Bundle.EMPTY)
        /** Command argument. Zero turns the timer off. */
        const val EXTRA_SLEEP_DURATION = "durationMs"
        /** Session extra: wall-clock end, or zero when off. */
        const val EXTRA_SLEEP_ENDS_AT = "sleepEndsAt"

        val TUNING_COMMAND = SessionCommand("com.cybai.musicplayer.TUNING", Bundle.EMPTY)
        /** Command argument and session extra: the name of a [RadioTuning]. */
        const val EXTRA_TUNING = "tuning"
        const val EXTRA_REFILL = "refill"

        fun tuningFrom(bundle: Bundle): RadioTuning =
            RadioTuning.entries.find { it.name == bundle.getString(EXTRA_TUNING) } ?: RadioTuning.ALL
    }
}

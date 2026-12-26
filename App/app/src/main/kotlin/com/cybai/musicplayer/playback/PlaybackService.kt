package com.cybai.musicplayer.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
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
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.recommend.RecommendationRepository
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Outlives the service, so the last listen is still written while the service is being destroyed. */
private val databaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
    /** Songs that were started since the service began, oldest first. */
    private val heardSongs = LinkedHashSet<Long>()
    private var autoplayJob: Job? = null
    /** Empty while not shuffled. */
    private var orderBeforeShuffle: List<Long?> = emptyList()

    private var sleepJob: Job? = null
    private var sleepDeadline = 0L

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
    }

    private inner class PlayerListener : Player.Listener {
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
            val auto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            finishListen(reachedEnd = auto, movedOnByChoice = !auto)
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
        if (songId != null) {
            heardSongs.remove(songId)
            heardSongs.add(songId)
        }
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(TICK_MS)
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

    /** The playing song and those still to come. Songs above it may never have been played. */
    private fun upcomingSongIds() = (player.currentMediaItemIndex until player.mediaItemCount)
        .mapNotNullTo(HashSet()) { player.getMediaItemAt(it).mediaId.toLongOrNull() }

    private suspend fun autoplayPicks(song: Song, upcoming: Set<Long>, heard: List<Long>): List<Song> {
        val fresh = recommendations.radio(song, upcoming + heard, AUTOPLAY_COUNT)
        if (fresh.isNotEmpty()) return fresh
        // Everything was played already. Start again, but not with what was heard last.
        val all = recommendations.radio(song, upcoming, 100)
        val recent = heard.takeLast(all.size / 2).toHashSet()
        return all.filter { it.id !in recent }.take(AUTOPLAY_COUNT)
    }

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
            val picks = song?.let { autoplayPicks(it, upcomingSongIds(), heardSongs.toList()) }.orEmpty()

            // The user may have changed the queue in the meantime.
            if (!isOnLastItem() || player.currentMediaItem?.queueId != current.queueId) return@launch
            val queued = upcomingSongIds()
            val items = picks.filter { it.id !in queued }.map { it.toMediaItem(autoplay = true) }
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
    // region Sleep timer

    private fun setSleepTimer(durationMs: Long) {
        sleepJob?.cancel()
        player.volume = 1f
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
                    player.volume = left.toFloat() / FADE_MS
                    delay(100)
                } else {
                    delay((left - FADE_MS).coerceAtMost(10_000))
                }
            }
            player.pause()
            player.volume = 1f
            publishSleepTimer(0)
        }
    }

    private fun publishSleepTimer(endsAt: Long) {
        mediaSession?.setSessionExtras(Bundle().apply { putLong(EXTRA_SLEEP_ENDS_AT, endsAt) })
    }

    // endregion

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val default = super.onConnect(session, controller)
            if (controller.packageName != packageName) return default
            return MediaSession.ConnectionResult.accept(
                default.availableSessionCommands.buildUpon().add(SLEEP_TIMER_COMMAND).build(),
                default.availablePlayerCommands
            )
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand != SLEEP_TIMER_COMMAND) return super.onCustomCommand(session, controller, customCommand, args)
            setSleepTimer(args.getLong(EXTRA_SLEEP_DURATION))
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            // Other apps can send requests without a file, such as a voice search. Playing those would crash.
            mediaItems.mapNotNull { item ->
                val uri = item.requestMetadata.mediaUri
                if (item.localConfiguration != null) item else uri?.let { item.buildUpon().setUri(it).build() }
            }
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val active = player.playWhenReady && player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
        if (!active) stopSelf()
    }

    override fun onDestroy() {
        finishListen(reachedEnd = false, movedOnByChoice = false)
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackService"
        private const val TICK_MS = 5_000L
        private const val NEAR_END_MS = 20_000L
        private const val FADE_MS = 4_000L
        private const val AUTOPLAY_COUNT = 10

        val SLEEP_TIMER_COMMAND = SessionCommand("com.cybai.musicplayer.SLEEP_TIMER", Bundle.EMPTY)
        /** Command argument. Zero turns the timer off. */
        const val EXTRA_SLEEP_DURATION = "durationMs"
        /** Session extra: wall-clock end, or zero when off. */
        const val EXTRA_SLEEP_ENDS_AT = "sleepEndsAt"
    }
}

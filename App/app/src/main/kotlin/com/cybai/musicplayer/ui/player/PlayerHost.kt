package com.cybai.musicplayer.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel

/** Whether the full player is open. Shared by the mini player, the full player and the app shell. */
@Stable
class PlayerState(open: Boolean = false) {
    private var isOpen by mutableStateOf(open)
    private var pagesReady by mutableStateOf(false)

    /** Off for a player that was already open before the screen was rotated. */
    internal var animate by mutableStateOf(!open)
        private set

    /** The playing song, or null when the queue is empty. */
    var song by mutableStateOf<Song?>(null)
        private set

    /** Like [song], but keeps the last one while the player animates away. */
    var lastSong by mutableStateOf<Song?>(null)
        private set

    /** Whether the queue covers the player, so messages can stay clear of its buttons. */
    var isUpNextShown by mutableStateOf(false)
        internal set

    val isShown: Boolean get() = isOpen && song != null && pagesReady

    fun open() { isOpen = true }

    fun close() { isOpen = false }

    fun show(current: Song?) {
        song = current
        if (current != null) lastSong = current
    }

    /**
     * Compose gives Back to the handler added last. After a rotation that would be the page behind the player,
     * so the player waits until the pages are in place, and then appears without sliding in again.
     */
    suspend fun onPagesReady() {
        pagesReady = true
        withFrameNanos {}
        animate = true
    }

    companion object {
        val Saver = Saver<PlayerState, Boolean>(save = { it.isOpen }, restore = { PlayerState(it) })
    }
}

@Composable
fun rememberPlayerState(song: Song?): PlayerState {
    val state = rememberSaveable(saver = PlayerState.Saver) { PlayerState() }
    state.show(song)
    LaunchedEffect(song == null) { if (song == null) state.close() }
    return state
}

/** The full player, drawn over the pages and the bottom bar. */
@Composable
fun PlayerHost(player: PlayerState, viewModel: MainViewModel, actions: AppActions) {
    AnimatedVisibility(
        visible = player.isShown,
        enter = if (player.animate) slideInVertically(tween(320)) { it } else EnterTransition.None,
        exit = slideOutVertically(tween(260)) { it }
    ) {
        BackHandler(onBack = player::close)
        player.lastSong?.let { FullPlayerScreen(it, viewModel, actions, onDismiss = player::close, onUpNextShown = { shown -> player.isUpNextShown = shown }) }
    }
}

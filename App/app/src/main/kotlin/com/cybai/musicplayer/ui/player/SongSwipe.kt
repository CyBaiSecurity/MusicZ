package com.cybai.musicplayer.ui.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.media3.common.Player
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.MainViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private class SwipeOffset(initial: Float) {
    var value by mutableFloatStateOf(initial)
    var settling: Job? = null

    suspend fun settleTo(target: Float, velocity: Float = 0f) =
        animate(value, target, velocity, spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> value = v }
}

private class ShownSong(var id: Long, var index: Int, var swiped: Boolean = false)

private data class Neighbour(val side: Int, val index: Int, val song: Song)

/**
 * Shows [content] for the current song with the queue neighbours just outside the edges. A sideways
 * drag moves them with the finger and changes the song on release. Other song changes slide too.
 */
@Composable
internal fun SwipeableSong(
    song: Song,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    content: @Composable (Song) -> Unit
) {
    val controller = viewModel.musicController
    val queue by controller.queue.collectAsState()
    val reportedIndex by controller.currentIndex.collectAsState()
    val repeatMode by controller.repeatMode.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val songsById = remember(allSongs) { allSongs.associateBy { it.id.toString() } }

    val mediaIds = remember(queue) { queue.map { it.mediaId } }
    val index = currentQueueIndex(mediaIds, reportedIndex, song.id.toString())
    val neighbours = remember(mediaIds, index, repeatMode, songsById) {
        listOf(-1, 1).mapNotNull { side ->
            if (index < 0 || mediaIds.size < 2) return@mapNotNull null
            // The player's "next" goes back to the first song at the end of the queue.
            val wraps = side > 0 || repeatMode == Player.REPEAT_MODE_ALL
            val target = if (wraps) (index + side).mod(mediaIds.size) else index + side
            mediaIds.getOrNull(target)?.let(songsById::get)?.let { Neighbour(side, target, it) }
        }
    }

    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(0f) }
    val shown = remember { ShownSong(song.id, index) }
    // A new offset per song puts the arriving song in place in the same frame it becomes current.
    val offset = remember(song.id, index) {
        val step = index - shown.index
        SwipeOffset(if (shown.id != song.id && !shown.swiped && abs(step) == 1) step * width else 0f)
    }
    SideEffect {
        if (shown.id != song.id || shown.index != index) {
            shown.id = song.id
            shown.index = index
            shown.swiped = false
        }
    }
    LaunchedEffect(offset) {
        if (offset.value != 0f) offset.settling = launch { offset.settleTo(0f) }
    }

    fun release(velocity: Float) {
        val flung = abs(velocity) > FLING_VELOCITY
        val towards = if (flung) velocity.sign else offset.value.sign
        val target = neighbours.find { it.side == -towards.toInt() }
        // A fling back towards the middle cancels.
        val far = if (flung) offset.value * velocity > 0 else abs(offset.value) > width * 0.35f
        offset.settling = scope.launch {
            if (target != null && far) {
                animate(offset.value, towards * width, animationSpec = tween(160)) { v, _ -> offset.value = v }
                shown.swiped = true
                // "Previous" restarts a song that is past its first seconds, so go to the position itself.
                if (target.side > 0) controller.skipToNext() else controller.skipToQueueItem(target.index)
                // Still here means the player did not change song.
                delay(700)
                shown.swiped = false
                offset.settleTo(0f)
            } else {
                offset.settleTo(0f, velocity)
            }
        }
    }

    val drag = rememberDraggableState { delta ->
        val next = offset.value + delta
        val blocked = neighbours.none { it.side == -next.sign.toInt() }
        offset.value = (offset.value + if (blocked) delta * 0.25f else delta).coerceIn(-width, width)
    }
    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { width = it.width.toFloat() }
            .draggable(
                drag, Orientation.Horizontal,
                onDragStarted = { offset.settling?.cancel() },
                onDragStopped = { release(it) }
            ),
        contentAlignment = Alignment.Center
    ) {
        val slots = neighbours.map { it.side to it.song } + (0 to song)
        val seen = HashMap<Long, Int>()
        // Keyed by song so a neighbour keeps its loaded image when it becomes the current one.
        slots.sortedBy { it.first }.forEach { (side, slotSong) ->
            val copy = seen.merge(slotSong.id, 1, Int::plus)
            key(slotSong.id, copy) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationX = offset.value + side * width }
                        .then(if (side == 0) Modifier else Modifier.clearAndSetSemantics {}),
                    contentAlignment = Alignment.Center
                ) { content(slotSong) }
            }
        }
    }
}

private const val FLING_VELOCITY = 900f

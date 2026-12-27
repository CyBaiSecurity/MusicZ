package com.cybai.musicplayer.ui.player

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.playback.MusicController
import com.cybai.musicplayer.playback.isSuggestion
import com.cybai.musicplayer.playback.queueId
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.components.SongRow
import com.cybai.musicplayer.ui.components.songSubtitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The list on screen. It runs ahead of the player while a row is dragged; the player gets one move on
 * release, and [sync] then brings both together again.
 */
private class QueueListState(
    private val controller: MusicController,
    val list: LazyListState,
    private val scope: CoroutineScope,
    private val view: View
) {
    private var lastKey = 0L
    /** Last order known to match the player. */
    var synced by mutableStateOf(reconcileQueue(emptyList(), liveIds()) { lastKey++ })
        private set
    var entries by mutableStateOf(synced)
        private set
    var draggedKey by mutableStateOf<Long?>(null)
        private set
    var awaitingMove = false
    private var dragTop by mutableFloatStateOf(0f)
    private var settlingKey by mutableStateOf<Long?>(null)
    private var settlingOffset by mutableFloatStateOf(0f)

    private fun liveIds() = controller.queue.value.map { it.mediaId }
    private fun itemFor(key: Long): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.find { it.key == key }
    private fun playerMatches() = liveIds() == synced.map { it.mediaId }

    fun sync() {
        synced = reconcileQueue(entries, liveIds()) { lastKey++ }
        entries = synced
    }

    fun translationFor(key: Long): Float = when (key) {
        draggedKey -> itemFor(key)?.let { dragTop - it.offset } ?: 0f
        settlingKey -> settlingOffset
        else -> 0f
    }

    fun isLifted(key: Long) = key == draggedKey || key == settlingKey

    fun startDrag(key: Long) {
        if (draggedKey != null) return
        val item = itemFor(key) ?: return
        settlingKey = null
        dragTop = item.offset.toFloat()
        draggedKey = key
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun dragBy(delta: Float) {
        if (draggedKey == null) return
        dragTop += delta
        reorderUnderFinger()
    }

    fun reorderUnderFinger() {
        val key = draggedKey ?: return
        val dragged = itemFor(key) ?: return
        val middle = dragTop + dragged.size / 2f
        val target = list.layoutInfo.visibleItemsInfo
            .find { it.key != key && middle >= it.offset && middle < it.offset + it.size } ?: return
        val from = entries.indexOfFirst { it.key == key }
        val to = entries.indexOfFirst { it.key == target.key }
        if (from < 0 || to < 0) return
        // The list anchors on its first row by key, so moving that row would scroll the list along.
        val first = list.firstVisibleItemIndex
        if (from == first || to == first) {
            val firstOffset = list.firstVisibleItemScrollOffset
            scope.launch { list.scrollToItem(first, firstOffset) }
        }
        entries = entries.moved(from, to)
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Pixels to scroll per frame while the dragged row hangs over an edge. */
    fun edgeScroll(maxStep: Float): Float {
        val dragged = draggedKey?.let(::itemFor) ?: return 0f
        val info = list.layoutInfo
        val above = info.viewportStartOffset - dragTop
        val below = dragTop + dragged.size - (info.viewportEndOffset - info.afterContentPadding)
        return when {
            above > 0 -> -(above / dragged.size).coerceAtMost(1f) * maxStep
            below > 0 -> (below / dragged.size).coerceAtMost(1f) * maxStep
            else -> 0f
        }
    }

    fun endDrag() {
        val key = draggedKey ?: return
        settlingOffset = translationFor(key)
        settlingKey = key
        draggedKey = null
        awaitingMove = true
        scope.launch {
            animate(settlingOffset, 0f, animationSpec = tween(180)) { value, _ ->
                if (settlingKey == key) settlingOffset = value
            }
            if (settlingKey == key) settlingKey = null
        }
        // If the queue changed during the drag, these positions mean something else now.
        if (!playerMatches()) return
        commitMove(synced.indexOfFirst { it.key == key }, entries.indexOfFirst { it.key == key })
    }

    fun moveBy(key: Long, step: Int): Boolean {
        val from = entries.indexOfFirst { it.key == key }
        val to = from + step
        if (from < 0 || to !in entries.indices || !playerMatches()) return false
        entries = entries.moved(from, to)
        commitMove(from, to)
        return true
    }

    private fun commitMove(from: Int, to: Int) {
        if (from < 0 || to < 0 || from == to) return
        synced = entries
        controller.moveQueueItem(from, to)
    }

    /** Returns what puts it back, or null when it was already gone. */
    fun remove(key: Long): (() -> Unit)? {
        if (!playerMatches()) sync()
        val index = synced.indexOfFirst { it.key == key }
        val item = controller.queue.value.getOrNull(index) ?: return null
        val others = controller.queue.value.mapNotNullTo(HashSet()) { it.queueId } - setOfNotNull(item.queueId)
        synced = synced.filterNot { it.key == key }
        entries = entries.filterNot { it.key == key }
        controller.removeQueueItem(index)
        return {
            // Not into another queue that was started in the meantime.
            val now = controller.queue.value
            val isSameQueue = if (others.isEmpty()) now.isEmpty() else now.any { it.queueId in others }
            if (isSameQueue) controller.insertQueueItem(index, item)
        }
    }

    fun play(key: Long) {
        if (!playerMatches()) sync()
        val index = synced.indexOfFirst { it.key == key }
        if (index >= 0) controller.skipToQueueItem(index)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QueueList(song: Song, background: Color, viewModel: MainViewModel, actions: AppActions) {
    val controller = viewModel.musicController
    val queue by controller.queue.collectAsState()
    val reportedIndex by controller.currentIndex.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val songsById = remember(allSongs) { allSongs.associateBy { it.id.toString() } }

    val listState = rememberLazyListState(
        currentQueueIndex(queue.map { it.mediaId }, reportedIndex, song.id.toString()).coerceAtLeast(0)
    )
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val state = remember { QueueListState(controller, listState, scope, view) }

    val dragging = state.draggedKey != null
    LaunchedEffect(queue, dragging) {
        if (dragging) return@LaunchedEffect
        if (state.awaitingMove) {
            // Do not flash the old order while the player applies the move; a queue update restarts this.
            state.awaitingMove = false
            delay(300)
        }
        state.sync()
    }
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        val maxStep = 14 * view.resources.displayMetrics.density
        while (true) {
            withFrameNanos {}
            val step = state.edgeScroll(maxStep)
            // Not scrollBy: that would be cancelled by the scrollToItem in reorderUnderFinger.
            if (step != 0f && listState.dispatchRawDelta(step) != 0f) state.reorderUnderFinger()
        }
    }

    val currentKey = remember(state.synced, reportedIndex, song.id) {
        val index = currentQueueIndex(state.synced.map { it.mediaId }, reportedIndex, song.id.toString())
        state.synced.getOrNull(index)?.key
    }
    val suggestions = remember(queue) { queue.filter { it.isSuggestion }.mapTo(HashSet()) { it.mediaId } }
    // The entry that opens the run of songs the app added at the end, after the current one.
    val firstSuggestedKey = remember(state.synced, currentKey, suggestions) {
        val upcoming = state.synced.drop(state.synced.indexOfFirst { it.key == currentKey } + 1)
        upcoming.takeLastWhile { it.mediaId in suggestions }.firstOrNull()?.key
    }
    val connections by produceState(emptyMap<Long, String>(), song.id) { value = viewModel.connections(song) }
    val titles = remember(queue) { queue.associate { it.mediaId to it.mediaMetadata.title?.toString().orEmpty() } }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = WindowInsets.navigationBars.asPaddingValues()
    ) {
        items(state.entries, key = { it.key }) { entry ->
            val lifted = state.isLifted(entry.key)
            val rowSong = songsById[entry.mediaId]
                ?: Song(title = titles[entry.mediaId].orEmpty(), filePath = "", durationMs = 0, sourceUrl = "", dateAdded = 0)
            val remove = {
                val undo = state.remove(entry.key)
                if (undo != null) actions.showMessage("Removed from queue", "Undo", undo)
            }
            val why = if (entry.mediaId in suggestions) connections[rowSong.id] else null
            Column(if (lifted) Modifier.zIndex(1f) else Modifier.animateItemPlacement()) {
                if (entry.key == firstSuggestedKey) {
                    Text(
                        "Autoplay • similar songs you own",
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.bodySmall, color = mutedOn(MaterialTheme.colorScheme.onSurface)
                    )
                }
                QueueRow(
                    rowSong,
                    supportingText = why?.let { listOfNotNull(rowSong.artist?.takeIf(String::isNotBlank), it).joinToString(" • ") }
                        ?: songSubtitle(rowSong),
                    isCurrent = entry.key == currentKey,
                    lifted = lifted,
                    background = background,
                    state = state,
                    entryKey = entry.key,
                    onRemove = remove,
                    onMenu = { actions.showMenu(rowSong) },
                    modifier = Modifier.graphicsLayer {
                        translationY = state.translationFor(entry.key)
                        shadowElevation = if (lifted) 8.dp.toPx() else 0f
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueRow(
    song: Song,
    supportingText: String,
    isCurrent: Boolean,
    lifted: Boolean,
    background: Color,
    state: QueueListState,
    entryKey: Long,
    onRemove: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { it * 0.4f })
    val currentOnRemove by rememberUpdatedState(onRemove)
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue != SwipeToDismissBoxValue.Settled) currentOnRemove()
    }
    SwipeToDismissBox(
        state = swipe,
        modifier = modifier,
        backgroundContent = {
            val direction = swipe.dismissDirection
            if (direction != SwipeToDismissBoxValue.Settled) {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                    contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    ) {
        // Solid, so that the red behind a swiped row shows only beside it.
        val highlight = if (lifted) 0.16f else if (isCurrent) 0.08f else 0f
        val rowColor = MaterialTheme.colorScheme.onSurface.copy(alpha = highlight).compositeOver(background)
        Row(Modifier.background(rowColor), verticalAlignment = Alignment.CenterVertically) {
            SongRow(
                song, onClick = { state.play(entryKey) }, onMenu = onMenu,
                modifier = Modifier.weight(1f), isCurrent = isCurrent, supportingText = supportingText, showMenuButton = false
            )
            DragHandle(song.title, state, entryKey, onRemove)
        }
    }
}

@Composable
private fun DragHandle(title: String, state: QueueListState, entryKey: Long, onRemove: () -> Unit) {
    // The row can only leave mid-drag if its song was removed elsewhere.
    DisposableEffect(entryKey) { onDispose { if (state.draggedKey == entryKey) state.endDrag() } }
    Box(
        Modifier
            .padding(end = 4.dp)
            .size(48.dp)
            .semantics {
                contentDescription = "Reorder $title"
                customActions = listOf(
                    CustomAccessibilityAction("Move up") { state.moveBy(entryKey, -1) },
                    CustomAccessibilityAction("Move down") { state.moveBy(entryKey, 1) },
                    CustomAccessibilityAction("Remove from queue") { onRemove(); true }
                )
            }
            .pointerInput(entryKey) {
                detectDragGestures(
                    onDragStart = { state.startDrag(entryKey) },
                    onDragEnd = state::endDrag,
                    onDragCancel = state::endDrag
                ) { change, amount ->
                    change.consume()
                    state.dragBy(amount.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

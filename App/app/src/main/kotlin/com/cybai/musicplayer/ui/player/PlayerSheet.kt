package com.cybai.musicplayer.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Downward drag that closes something, shared by the player and its sheets. */
internal class DismissDrag(private val scope: kotlinx.coroutines.CoroutineScope, private val onDismiss: () -> Unit) {
    var offset by mutableFloatStateOf(0f)
        private set
    var height by mutableFloatStateOf(0f)
    private var settling: Job? = null

    fun start() { settling?.cancel() }

    /** Returns how much of [delta] was used. */
    fun dragBy(delta: Float): Float {
        val before = offset
        offset = (offset + delta).coerceAtLeast(0f)
        return offset - before
    }

    fun release(velocity: Float) {
        if (offset == 0f) return
        val dismiss = velocity > 1200f || (velocity > -300f && offset > height * 0.22f)
        settling = scope.launch {
            if (dismiss) {
                onDismiss()
                // The exit animation continues from here. This only runs on if it was reopened meanwhile.
                delay(400)
            }
            animate(offset, 0f, animationSpec = tween(220)) { value, _ -> offset = value }
        }
    }

    val nestedScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (offset == 0f || available.y >= 0f) return Offset.Zero
            start()
            return Offset(0f, dragBy(available.y))
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.Drag || available.y <= 0f) return Offset.Zero
            start()
            return Offset(0f, dragBy(available.y))
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (offset == 0f) return Velocity.Zero
            release(available.y)
            return available
        }
    }
}

@Composable
internal fun rememberDismissDrag(onDismiss: () -> Unit): DismissDrag {
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    return remember { DismissDrag(scope) { dismiss() } }
}

/** Drag down to close. [onSwipeUp] runs after a drag the other way. */
@Composable
internal fun Modifier.dismissHandle(drag: DismissDrag, onSwipeUp: (() -> Unit)? = null): Modifier {
    val swipeUpDistance = with(LocalDensity.current) { 48.dp.toPx() }
    val pulled = remember { floatArrayOf(0f) }
    return draggable(
        rememberDraggableState { delta ->
            val unused = delta - drag.dragBy(delta)
            pulled[0] = if (delta > 0f) 0f else pulled[0] + unused
        },
        Orientation.Vertical,
        onDragStarted = {
            pulled[0] = 0f
            drag.start()
        },
        onDragStopped = { velocity ->
            if (onSwipeUp != null && pulled[0] < -swipeUpDistance) onSwipeUp() else drag.release(velocity)
        }
    )
}

/**
 * Bottom sheet drawn inside the player. A Material sheet opens its own window, which would cover the
 * app's snackbar messages.
 */
@Composable
internal fun PlayerSheet(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                    .clearAndSetSemantics {}
            )
        }
        AnimatedVisibility(
            visible,
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
            enter = slideInVertically(tween(300)) { it },
            exit = slideOutVertically(tween(220)) { it }
        ) {
            BackHandler(enabled = visible, onBack = onDismiss)
            val drag = rememberDismissDrag(onDismiss)
            Surface(
                Modifier.widthIn(max = 640.dp).fillMaxWidth()
                    .onSizeChanged { drag.height = it.height.toFloat() }
                    .graphicsLayer { translationY = drag.offset }
                    .nestedScroll(drag.nestedScroll)
                    .semantics { paneTitle = title },
                shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    Column(Modifier.fillMaxWidth().dismissHandle(drag)) {
                        Box(
                            Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp)
                                .size(width = 36.dp, height = 4.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outline)
                        )
                        Row(
                            Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                                if (subtitle != null) {
                                    Text(
                                        subtitle, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close $title") }
                        }
                    }
                    content()
                }
            }
        }
    }
}

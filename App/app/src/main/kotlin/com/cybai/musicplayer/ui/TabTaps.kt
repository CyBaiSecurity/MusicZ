package com.cybai.musicplayer.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableSharedFlow

/** Emits when the user taps the tab whose first page is already on screen. */
val LocalTabTaps = staticCompositionLocalOf { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

@Composable
fun ScrollToTopOnTabTap(list: LazyListState) = OnTabTap { list.animateScrollToItem(0) }

@Composable
fun OnTabTap(action: suspend () -> Unit) {
    val taps = LocalTabTaps.current
    val latest by rememberUpdatedState(action)
    LaunchedEffect(taps) { taps.collect { latest() } }
}

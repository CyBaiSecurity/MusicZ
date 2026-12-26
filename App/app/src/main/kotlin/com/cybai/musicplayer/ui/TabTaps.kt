package com.cybai.musicplayer.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableSharedFlow

/** Emits when the user taps the tab whose first page is already on screen. */
val LocalTabTaps = staticCompositionLocalOf { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

@Composable
fun ScrollToTopOnTabTap(list: LazyListState) {
    val taps = LocalTabTaps.current
    LaunchedEffect(taps, list) { taps.collect { list.animateScrollToItem(0) } }
}

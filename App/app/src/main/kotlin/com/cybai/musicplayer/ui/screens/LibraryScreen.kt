package com.cybai.musicplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel as screenViewModel
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.ScrollToTopOnTabTap
import com.cybai.musicplayer.ui.library.LibraryFilter
import com.cybai.musicplayer.ui.library.LibraryViewModel
import com.cybai.musicplayer.ui.library.PlaylistList
import com.cybai.musicplayer.ui.library.SongList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(viewModel: MainViewModel, actions: AppActions) {
    val library: LibraryViewModel = screenViewModel()
    val filter by library.filter.collectAsState()
    val sort by library.sort.collectAsState()
    val playlists by library.playlists.collectAsState()
    // Kept here so that each list stays where it was when the other one is shown.
    val playlistState = rememberLazyListState()
    val songState = rememberLazyListState()
    ScrollToTopOnTabTap(if (filter == LibraryFilter.PLAYLISTS) playlistState else songState)
    // The title makes room while scrolling, which matters on short screens. The filters stay.
    val titleScroll = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Column(Modifier.fillMaxSize().nestedScroll(titleScroll.nestedScrollConnection)) {
        TopAppBar(
            title = { Text("Library", modifier = Modifier.semantics { heading() }) },
            actions = {
                IconButton(onClick = actions::openStats) { Icon(Icons.Default.BarChart, contentDescription = "Listening stats") }
                IconButton(onClick = actions::openAddMusic) { Icon(Icons.Default.Add, contentDescription = "Add music") }
                IconButton(onClick = actions::openSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.background
            ),
            scrollBehavior = titleScroll
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryFilter.entries.forEach { option ->
                FilterChip(
                    selected = option == filter,
                    onClick = {
                        library.setFilter(option)
                        titleScroll.state.heightOffset = 0f
                    },
                    label = { Text(option.label) }
                )
            }
        }
        when (filter) {
            LibraryFilter.PLAYLISTS -> playlists?.let {
                PlaylistList(it, sort, library::setSort, viewModel, actions, playlistState, Modifier.weight(1f))
            }
            LibraryFilter.SONGS -> SongList(viewModel, actions, Modifier.weight(1f), songState)
        }
    }
}

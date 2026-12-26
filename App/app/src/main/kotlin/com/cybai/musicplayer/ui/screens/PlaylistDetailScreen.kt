package com.cybai.musicplayer.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.Routes
import com.cybai.musicplayer.ui.components.ArtworkCollage
import com.cybai.musicplayer.ui.components.EmptyMessage
import com.cybai.musicplayer.ui.components.PlayShuffleButtons
import com.cybai.musicplayer.ui.components.SongRow
import com.cybai.musicplayer.ui.components.songCountLabel
import com.cybai.musicplayer.ui.components.totalTimeLabel
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    viewModel: MainViewModel,
    actions: AppActions,
    playlistId: Long,
    playlistName: String
) {
    val isLikedSongs = playlistId == Routes.LIKED_SONGS_ID
    val songsFlow: Flow<List<Song>> = remember(playlistId) {
        if (isLikedSongs) viewModel.favoriteSongs else viewModel.getSongsInPlaylist(playlistId)
    }
    // Null until the first result, so the empty state does not flash while loading.
    val loaded by songsFlow.collectAsState(initial = null)
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    val listState = rememberLazyListState()
    val headerScrolledAway by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { if (headerScrolledAway) Text(playlistName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = actions::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            }
        )
        loaded?.let { songs ->
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "header", contentType = "header") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ArtworkCollage(
                            songs, Modifier.size(184.dp), MaterialTheme.shapes.medium, iconSize = 64.dp,
                            emptyIcon = if (isLikedSongs) Icons.Default.Favorite else Icons.AutoMirrored.Filled.QueueMusic
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            playlistName, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() }
                        )
                        if (songs.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${songCountLabel(songs.size)} • ${totalTimeLabel(songs)}",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(16.dp))
                            PlayShuffleButtons(
                                playLabel = "Play",
                                onPlay = { viewModel.musicController.playSongs(songs, title = playlistName) },
                                onShuffle = { viewModel.musicController.playSongs(songs, title = playlistName, shuffle = true) }
                            )
                        }
                    }
                }
                if (songs.isEmpty()) {
                    item(key = "empty") {
                        if (isLikedSongs) {
                            EmptyMessage(Icons.Default.FavoriteBorder, "No liked songs yet", "Tap the heart on a song to keep it here.")
                        } else {
                            EmptyMessage(
                                Icons.AutoMirrored.Filled.QueueMusic, "This playlist is empty",
                                "Open the menu next to any song and choose Add to playlist."
                            )
                        }
                    }
                }
                itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> "song" }) { index, song ->
                    SongRow(
                        song,
                        onClick = { viewModel.musicController.playSongs(songs, index, playlistName) },
                        onMenu = { actions.showMenu(song, playlistId.takeIf { !isLikedSongs }) },
                        isCurrent = song.id == currentSongId
                    )
                }
            }
        }
    }
}

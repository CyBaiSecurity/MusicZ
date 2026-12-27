package com.cybai.musicplayer.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.components.SongArtwork

@Composable
fun MiniPlayer(
    song: Song,
    viewModel: MainViewModel,
    player: PlayerState
) {
    val controller = viewModel.musicController
    val isPlaying by controller.isPlaying.collectAsState()
    val openDistance = with(LocalDensity.current) { 32.dp.toPx() }
    var dragged by remember { mutableFloatStateOf(0f) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .draggable(
                rememberDraggableState { dragged += it }, Orientation.Vertical,
                onDragStarted = { dragged = 0f },
                onDragStopped = { velocity -> if (dragged < -openDistance || (dragged < 0f && velocity < -900f)) player.open() }
            )
            .clickable(onClickLabel = "Open player", onClick = player::open),
        color = playerColors(song.artwork).bar,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column {
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .heightIn(min = 64.dp)
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SwipeableSong(song, viewModel, Modifier.weight(1f)) { shown ->
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SongArtwork(shown, Modifier.size(44.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                shown.title, style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            shown.artist?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it, style = MaterialTheme.typography.bodySmall,
                                    color = mutedOn(MaterialTheme.colorScheme.onSurface),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                IconToggleButton(
                    checked = song.isFavorite, onCheckedChange = { viewModel.toggleFavorite(song) },
                    colors = IconButtonDefaults.iconToggleButtonColors(checkedContentColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Like")
                }
                IconButton(onClick = controller::togglePlayPause) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play", modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = controller::skipToNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next song", modifier = Modifier.size(28.dp))
                }
            }
            ProgressLine(song, viewModel)
        }
    }
}

/** Reads the position only while drawing, so playback does not recompose the bar. */
@Composable
private fun ProgressLine(song: Song, viewModel: MainViewModel) {
    val position = viewModel.musicController.currentPosition.collectAsState()
    val duration = viewModel.musicController.duration.collectAsState()
    val fill = MaterialTheme.colorScheme.onSurface
    val track = fill.copy(alpha = 0.15f)
    Box(
        Modifier.fillMaxWidth().height(2.dp).drawBehind {
            val total = duration.value.takeIf { it > 0 } ?: song.durationMs
            drawRect(track)
            if (total > 0) drawRect(fill, size = Size(size.width * (position.value.toFloat() / total).coerceIn(0f, 1f), size.height))
        }
    )
}

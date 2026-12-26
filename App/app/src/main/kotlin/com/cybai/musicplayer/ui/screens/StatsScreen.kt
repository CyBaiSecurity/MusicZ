package com.cybai.musicplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.components.SongArtwork

private const val TOP_SONGS = 10

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(viewModel: MainViewModel, actions: AppActions) {
    // One source for every number, and already loaded by the app shell, so nothing flashes empty.
    val allSongs by viewModel.allSongs.collectAsState()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    val played = remember(allSongs) { allSongs.filter { it.playCount > 0 }.sortedByDescending { it.playCount } }
    val topSongs = remember(played) { played.take(TOP_SONGS) }
    val totalTimeMs = remember(allSongs) { allSongs.sumOf { it.totalListenTimeMs } }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Your stats") },
                navigationIcon = {
                    IconButton(onClick = actions::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (played.isNotEmpty() || totalTimeMs > 0L) {
                        IconButton(onClick = { showResetDialog = true }) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset stats")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
            ) {
                item(key = "summary") { Summary(totalTimeMs, songsPlayed = played.size, plays = played.sumOf { it.playCount }) }
                if (topSongs.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "Play some music and your top songs will show up here.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp)
                        )
                    }
                } else {
                    item(key = "top_title") {
                        Text(
                            "Top songs",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 8.dp).semantics { heading() }
                        )
                    }
                    itemsIndexed(topSongs, key = { _, song -> song.id }) { index, song ->
                        TopSongRow(
                            rank = index + 1,
                            song = song,
                            share = song.playCount.toFloat() / topSongs.first().playCount,
                            isCurrent = song.id == currentSongId,
                            onClick = { viewModel.musicController.playSongs(topSongs, index, "Your top songs") }
                        )
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset stats?") },
            text = {
                Text(
                    "This clears your play counts, your listening time, and the listening history that your " +
                        "recommendations learn from. You can't undo it. Your songs, likes and playlists stay."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.resetStats()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { showResetDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Summary(totalTimeMs: Long, songsPlayed: Int, plays: Int) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Column(Modifier.padding(20.dp).semantics(mergeDescendants = true) {}) {
                Text("Listening time", style = MaterialTheme.typography.labelLarge)
                Text(formatTime(totalTimeMs), style = MaterialTheme.typography.headlineMedium)
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Songs played", songsPlayed, Modifier.weight(1f).fillMaxHeight())
            StatTile("Total plays", plays, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun StatTile(label: String, value: Int, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(20.dp).semantics(mergeDescendants = true) {}) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value.toString(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun TopSongRow(rank: Int, song: Song, share: Float, isCurrent: Boolean, onClick: () -> Unit) {
    val titleColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val plays = if (song.playCount == 1) "1 play" else "${song.playCount} plays"
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(onClickLabel = "Play", onClick = onClick)
            .semantics { if (isCurrent) stateDescription = "Current song" }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            rank.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.widthIn(min = 28.dp)
        )
        SongArtwork(song, Modifier.padding(start = 8.dp).size(52.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleSmall, color = titleColor,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(plays, song.artist?.takeIf { it.isNotBlank() }).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Box(
                Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp)
                    .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(MaterialTheme.colorScheme.primary, CircleShape))
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val totalMinutes = ms / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        ms in 1 until 60_000 -> "Under 1m"
        else -> "${minutes}m"
    }
}

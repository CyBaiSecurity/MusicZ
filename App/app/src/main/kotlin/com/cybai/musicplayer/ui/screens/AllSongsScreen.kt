package com.cybai.musicplayer.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.ScrollToTopOnTabTap
import com.cybai.musicplayer.ui.components.EmptyMessage
import com.cybai.musicplayer.ui.components.PlayShuffleButtons
import com.cybai.musicplayer.ui.components.SongRow
import com.cybai.musicplayer.ui.components.songCountLabel
import kotlinx.coroutines.launch

@Composable
fun AllSongsScreen(
    viewModel: MainViewModel,
    onShowMenu: (Song) -> Unit,
    onAddMusic: () -> Unit
) {
    val library by viewModel.allSongs.collectAsState()
    val libraryLoaded by viewModel.libraryLoaded.collectAsState()
    val missing by viewModel.missingSongs.collectAsState()
    val songs by viewModel.sortedSongs.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    // The field owns its text; reading it back through a flow can make the cursor jump while typing.
    var query by remember { mutableStateOf(viewModel.searchQuery.value) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun search(text: String) {
        query = text
        viewModel.setSearchQuery(text)
        scope.launch { listState.scrollToItem(0) }
    }

    BackHandler(enabled = query.isNotEmpty()) { search("") }
    ScrollToTopOnTabTap(listState)

    // The title and search field scroll too, or a phone on its side would have no room left for songs.
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "title") {
            Text(
                "Songs", style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp).semantics { heading() }
            )
        }
        if (missing.isNotEmpty()) {
            item(key = "missing") { MissingSongsNotice(missing.size, onRemove = viewModel::removeMissingSongs) }
        }
        if (library.isEmpty()) {
            if (libraryLoaded) item(key = "empty") {
                EmptyMessage(
                    Icons.Default.LibraryMusic, "No songs yet", "Songs you add are saved on this phone and play offline.",
                    actionLabel = "Add music", onAction = onAddMusic
                )
            }
        } else {
            item(key = "search") { SearchField(query, onChange = ::search) }
        }
        if (library.isNotEmpty() && songs.isEmpty() && query.isNotBlank()) {
            item(key = "no_results") {
                EmptyMessage(
                    Icons.Default.SearchOff, "No results", "Nothing matches \"${query.trim()}\". Try another title or artist.",
                    actionLabel = "Clear search", onAction = { search("") }
                )
            }
        } else if (library.isNotEmpty()) {
            item(key = "header", contentType = "header") {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            songCountLabel(songs.size), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                        )
                        SortMenu(sortOrder, onSelect = {
                            viewModel.setSortOrder(it)
                            scope.launch { listState.scrollToItem(0) }
                        })
                    }
                    PlayShuffleButtons(
                        playLabel = "Play all",
                        onPlay = { viewModel.musicController.playSongs(songs, title = "Your songs") },
                        onShuffle = { viewModel.musicController.playSongs(songs, title = "Your songs", shuffle = true) }
                    )
                }
            }
            items(songs, key = { it.id }, contentType = { "song" }) { song ->
                SongRow(
                    song,
                    onClick = { viewModel.playSong(song) },
                    onMenu = { onShowMenu(song) },
                    isCurrent = song.id == currentSongId
                )
            }
        }
    }
}

/** Missing files may come back, for example with a memory card, so removing the songs is left to the user. */
@Composable
private fun MissingSongsNotice(count: Int, onRemove: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${songCountLabel(count)} hidden: files not found",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { confirming = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Remove missing songs?") },
            text = { Text("Their likes, playlist places and listening history will be deleted. If the files may come back, keep them.") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onRemove()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep") } }
        )
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Search title or artist") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, contentDescription = "Clear search") } }
        } else null,
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    )
}

@Composable
private fun SortMenu(current: MainViewModel.SortOrder, onSelect: (MainViewModel.SortOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort by", modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(current.label)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MainViewModel.SortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(order.label) },
                    onClick = {
                        open = false
                        onSelect(order)
                    },
                    trailingIcon = if (order == current) {
                        { Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                    } else null,
                    modifier = Modifier.semantics { if (order == current) stateDescription = "Selected" }
                )
            }
        }
    }
}

package com.cybai.musicplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.components.EmptyMessage
import com.cybai.musicplayer.ui.components.PlayShuffleButtons
import com.cybai.musicplayer.ui.components.SongRow
import com.cybai.musicplayer.ui.components.songCountLabel
import kotlinx.coroutines.launch

/** Every song, with search, sorting and play buttons. [title] scrolls with the list, so short screens still show songs. */
@Composable
fun SongList(
    viewModel: MainViewModel,
    actions: AppActions,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    title: (@Composable () -> Unit)? = null
) {
    val library by viewModel.allSongs.collectAsState()
    val libraryLoaded by viewModel.libraryLoaded.collectAsState()
    val missing by viewModel.missingSongs.collectAsState()
    val songs by viewModel.sortedSongs.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    // The field owns its text; reading it back through a flow can make the cursor jump while typing.
    var query by remember { mutableStateOf(viewModel.searchQuery.value) }
    val scope = rememberCoroutineScope()

    fun search(text: String) {
        query = text
        viewModel.setSearchQuery(text)
        val fieldIndex = (if (title != null) 1 else 0) + (if (missing.isNotEmpty()) 1 else 0)
        // New results start below the field. While it is on screen, they already do.
        if (listState.firstVisibleItemIndex > fieldIndex) scope.launch { listState.scrollToItem(fieldIndex) }
    }

    BackHandler(enabled = query.isNotEmpty()) { search("") }

    // One list for every state: the search field keeps its place, and so its focus, when the results change.
    LazyColumn(modifier.fillMaxWidth().imePadding(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        if (title != null) item(key = "title", contentType = "title") { title() }
        if (missing.isNotEmpty()) {
            item(key = "missing", contentType = "missing") {
                MissingSongsNotice(missing.size, onRemove = viewModel::removeMissingSongs)
            }
        }
        if (library.isEmpty()) {
            if (libraryLoaded) {
                item(key = "empty", contentType = "message") {
                    EmptyMessage(
                        Icons.Default.LibraryMusic, "No songs yet", "Songs you add are saved on this phone and play offline.",
                        actionLabel = "Add music", onAction = actions::openAddMusic
                    )
                }
            }
        } else {
            item(key = "search", contentType = "search") { SearchField(query, onChange = ::search) }
            if (songs.isNotEmpty()) {
                item(key = "header", contentType = "header") {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                songCountLabel(songs.size), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                            )
                            SortMenu(
                                MainViewModel.SortOrder.entries, sortOrder,
                                label = { it.label }, onSelect = viewModel::setSortOrder
                            )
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
                        onMenu = { actions.showMenu(song) },
                        isCurrent = song.id == currentSongId
                    )
                }
            } else if (query.isNotBlank()) {
                item(key = "no_results", contentType = "message") {
                    EmptyMessage(
                        Icons.Default.SearchOff, "No results",
                        "Nothing matches \"${query.trim()}\". Try another title or artist.",
                        actionLabel = "Clear search", onAction = { search("") }
                    )
                }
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

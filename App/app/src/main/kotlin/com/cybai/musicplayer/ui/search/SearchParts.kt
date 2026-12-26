package com.cybai.musicplayer.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Artist
import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import com.cybai.musicplayer.ui.components.ArtworkCollage
import com.cybai.musicplayer.ui.components.EmptyMessage
import com.cybai.musicplayer.ui.components.PlayShuffleButtons
import com.cybai.musicplayer.ui.components.SongRow
import com.cybai.musicplayer.ui.components.songCountLabel

private const val TOP_SONGS = 5

@Composable
fun SearchField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text("Search songs, artists, playlists", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (value.text.isNotEmpty()) {
            { IconButton(onClick = { onChange(TextFieldValue()) }) { Icon(Icons.Default.Close, contentDescription = "Clear search") } }
        } else null,
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = modifier.fillMaxWidth()
    )
}

/** What the tab shows while nothing is typed. */
@Composable
fun SearchLanding(
    recent: List<String>,
    moods: List<Mood>,
    state: LazyGridState,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenMood: (Mood) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 144.dp),
        modifier = Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (recent.isNotEmpty()) {
            item(key = "recent", span = { GridItemSpan(maxLineSpan) }, contentType = "header") { SectionTitle("Recent searches") }
            items(recent.size, key = { "recent:${recent[it]}" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "recent" }) {
                RecentRow(recent[it], onClick = { onSearch(recent[it]) }, onRemove = { onRemove(recent[it]) })
            }
        }
        if (moods.isNotEmpty()) {
            item(key = "moods", span = { GridItemSpan(maxLineSpan) }, contentType = "header") { SectionTitle("Moods") }
            items(moods.size, key = { "mood:${moods[it].name}" }, contentType = { "mood" }) {
                MoodTile(moods[it].label, onClick = { onOpenMood(moods[it]) })
            }
        }
    }
}

@Composable
private fun RecentRow(text: String, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp)
        )
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.Close, contentDescription = "Remove $text from recent searches",
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MoodTile(label: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(bottom = 12.dp).fillMaxWidth().heightIn(min = 56.dp).height(IntrinsicSize.Min)
            .clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
fun SearchResultList(
    results: SearchResults,
    state: LazyListState,
    currentSongId: Long?,
    onPlay: (List<Song>, Int) -> Unit,
    onMenu: (Song) -> Unit,
    onShowAll: () -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit
) {
    val topSongs = results.songs.take(TOP_SONGS)
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
        if (topSongs.isNotEmpty()) {
            item(key = "songs", contentType = "header") { SectionTitle("Songs", Modifier.padding(horizontal = 16.dp)) }
            itemsIndexed(topSongs, key = { _, song -> "song:${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                SongRow(song, onClick = { onPlay(topSongs, index) }, onMenu = { onMenu(song) }, isCurrent = song.id == currentSongId)
            }
            if (results.songs.size > TOP_SONGS) {
                item(key = "all", contentType = "all") {
                    TextButton(onClick = onShowAll, modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) {
                        Text("Show all ${songCountLabel(results.songs.size)}")
                    }
                }
            }
        }
        if (results.artists.isNotEmpty()) {
            item(key = "artists", contentType = "header") { SectionTitle("Artists", Modifier.padding(horizontal = 16.dp)) }
            items(results.artists, key = { "artist:${it.key}" }, contentType = { "group" }) { artist ->
                GroupRow(artist.name, songCountLabel(artist.songs.size), onClick = { onOpenArtist(artist) }) {
                    ArtworkCollage(artist.songs, Modifier.size(52.dp), CircleShape, emptyIcon = Icons.Default.MusicNote)
                }
            }
        }
        if (results.playlists.isNotEmpty()) {
            item(key = "playlists", contentType = "header") { SectionTitle("Playlists", Modifier.padding(horizontal = 16.dp)) }
            items(results.playlists, key = { "playlist:${it.id}" }, contentType = { "group" }) { playlist ->
                GroupRow(playlist.name, "Playlist", onClick = { onOpenPlaylist(playlist) }) {
                    ArtworkCollage(emptyList(), Modifier.size(52.dp), emptyIcon = Icons.AutoMirrored.Filled.QueueMusic)
                }
            }
        }
    }
}

@Composable
private fun GroupRow(title: String, subtitle: String, onClick: () -> Unit, artwork: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        artwork()
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }
    )
}

/** The songs of one artist, one mood or one search. [songs] is null while loading. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchSongsPage(
    title: String,
    songs: List<Song>?,
    currentSongId: Long?,
    onBack: () -> Unit,
    onPlay: (songs: List<Song>, index: Int, shuffle: Boolean) -> Unit,
    onMenu: (Song) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            }
        )
        if (songs != null) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (songs.isEmpty()) {
                    item(key = "empty") { EmptyMessage(Icons.Default.MusicNote, "No songs here", "Go back to find something else.") }
                } else {
                    item(key = "header", contentType = "header") {
                        PlayShuffleButtons(
                            playLabel = "Play",
                            onPlay = { onPlay(songs, 0, false) },
                            onShuffle = { onPlay(songs, 0, true) },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                        )
                    }
                }
                itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> "song" }) { index, song ->
                    SongRow(
                        song, onClick = { onPlay(songs, index, false) }, onMenu = { onMenu(song) },
                        isCurrent = song.id == currentSongId
                    )
                }
            }
        }
    }
}

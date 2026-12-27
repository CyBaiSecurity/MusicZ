package com.cybai.musicplayer.ui.components

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import com.cybai.musicplayer.mood.moodSet
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import kotlinx.coroutines.launch

private enum class MenuPage { ACTIONS, PLAYLISTS, NEW_PLAYLIST, MOODS, EDIT, DELETE }

/**
 * Bottom sheet for one song plus the dialogs it opens.
 * [startAtPlaylists] opens straight at "Add to playlist".
 * [playlistId] is set when opened from a real playlist, to offer "Remove from this playlist".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(
    song: Song,
    playlistId: Long?,
    startAtPlaylists: Boolean,
    viewModel: MainViewModel,
    actions: AppActions,
    onDismiss: () -> Unit
) {
    var page by rememberSaveable(song.id) { mutableStateOf(if (startAtPlaylists) MenuPage.PLAYLISTS else MenuPage.ACTIONS) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Taps still arrive while the sheet slides away; only the first one may count.
    var closing by remember(song.id) { mutableStateOf(false) }
    fun act(message: String?, action: () -> Unit) {
        if (closing) return
        closing = true
        action()
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            message?.let { actions.showMessage(it) }
        }
    }

    // The dialogs replace the sheet, so there is nothing left to animate away.
    fun finish(message: String) {
        onDismiss()
        actions.showMessage(message)
    }

    when (page) {
        MenuPage.NEW_PLAYLIST -> PlaylistNameDialog(
            title = "New playlist",
            confirmLabel = "Create",
            onConfirm = { name ->
                viewModel.createPlaylistWithSong(name, song.id)
                finish("Added to $name")
            },
            onDismiss = onDismiss
        )

        MenuPage.EDIT -> EditDetailsDialog(
            song,
            onSave = { title, artist ->
                viewModel.updateDetails(song, title, artist)
                finish("Details saved")
            },
            onDismiss = onDismiss
        )

        MenuPage.DELETE -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Delete song?") },
            text = { Text("\"${song.title}\" will be deleted from this phone and from your playlists. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSong(song)
                        finish("Song deleted")
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
        )

        MenuPage.ACTIONS, MenuPage.PLAYLISTS, MenuPage.MOODS -> ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            when (page) {
                MenuPage.PLAYLISTS -> PlaylistPicker(
                    song, viewModel,
                    onBack = { page = MenuPage.ACTIONS },
                    onNew = { page = MenuPage.NEW_PLAYLIST },
                    onPick = { playlist, alreadyAdded ->
                        act(if (alreadyAdded) "Already in ${playlist.name}" else "Added to ${playlist.name}") {
                            if (!alreadyAdded) viewModel.addSongToPlaylist(song.id, playlist.id)
                        }
                    }
                )

                MenuPage.MOODS -> MoodEditor(
                    song,
                    onBack = { page = MenuPage.ACTIONS },
                    onSave = { moods -> act("Moods saved") { viewModel.setMoods(song, moods) } }
                )

                else -> SongActions(song, playlistId, viewModel, onPage = { page = it }, onAct = ::act)
            }
        }
    }
}

@Composable
private fun SongActions(
    song: Song,
    playlistId: Long?,
    viewModel: MainViewModel,
    onPage: (MenuPage) -> Unit,
    onAct: (message: String?, action: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongArtwork(song, Modifier.size(56.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                songSubtitle(song), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = {
            onAct(if (song.isFavorite) "Removed from liked songs" else "Added to liked songs") { viewModel.toggleFavorite(song) }
        }) {
            Icon(
                if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (song.isFavorite) "Remove from liked songs" else "Like",
                tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    ScrollingSheetColumn {
        MenuAction(Icons.Default.Radio, "Start radio") {
            onAct("Playing ${song.title} radio") { viewModel.startRadio(song) }
        }
        MenuAction(Icons.AutoMirrored.Filled.PlaylistPlay, "Play next") {
            onAct("Playing next") { viewModel.playNext(song) }
        }
        MenuAction(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") {
            onAct("Added to queue") { viewModel.musicController.addToQueue(song) }
        }
        MenuAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { onPage(MenuPage.PLAYLISTS) }
        if (playlistId != null) {
            MenuAction(Icons.Outlined.RemoveCircleOutline, "Remove from this playlist") {
                onAct("Removed from playlist") { viewModel.removeSongFromPlaylist(song.id, playlistId) }
            }
        }
        MenuAction(Icons.Outlined.Mood, "Moods", song.moodSet.sorted().joinToString { it.label }.ifEmpty { null }) {
            onPage(MenuPage.MOODS)
        }
        MenuAction(Icons.Outlined.Edit, "Edit title and artist") { onPage(MenuPage.EDIT) }
        // Songs found by the file scan have no link, so there is nothing to share.
        if (song.sourceUrl.startsWith("http")) {
            MenuAction(Icons.Outlined.Share, "Share link") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, song.title)
                    .putExtra(Intent.EXTRA_TEXT, song.sourceUrl)
                // The system share sheet is its own confirmation.
                onAct(null) { context.startActivity(Intent.createChooser(send, null)) }
            }
        }
        MenuAction(Icons.Outlined.Delete, "Delete from phone", color = MaterialTheme.colorScheme.error) { onPage(MenuPage.DELETE) }
    }
}

@Composable
private fun PlaylistPicker(
    song: Song,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onNew: () -> Unit,
    onPick: (Playlist, alreadyAdded: Boolean) -> Unit
) {
    val playlists by viewModel.playlists.collectAsState()
    SheetTitle("Add to playlist", onBack)
    ScrollingSheetColumn {
        MenuAction(Icons.Default.Add, "New playlist", onClick = onNew)
        playlists.forEach { playlist ->
            key(playlist.id) {
                val songs by remember { viewModel.getSongsInPlaylist(playlist.id) }.collectAsState(initial = null)
                val alreadyAdded = songs?.any { it.id == song.id } == true
                MenuAction(
                    if (alreadyAdded) Icons.Default.Check else Icons.AutoMirrored.Filled.QueueMusic,
                    playlist.name,
                    supporting = if (alreadyAdded) "Already added" else songs?.let { songCountLabel(it.size) }
                ) { onPick(playlist, alreadyAdded) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun MoodEditor(song: Song, onBack: () -> Unit, onSave: (Set<Mood>) -> Unit) {
    // Kept as text because a set of enums cannot be saved.
    var selectedNames by rememberSaveable(song.id) { mutableStateOf(song.moods) }
    val selected = Mood.parse(selectedNames)
    SheetTitle("Moods", onBack)
    ScrollingSheetColumn {
        Text(
            "Pick every mood that fits. Your choice is kept and used for your mixes.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Mood.entries.forEach { mood ->
                val isSelected = mood in selected
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedNames = Mood.format(if (isSelected) selected - mood else selected + mood) },
                    label = { Text(mood.label) },
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null
                )
            }
        }
        Button(
            onClick = { onSave(selected) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 48.dp)
        ) { Text("Save") }
    }
}

@Composable
private fun EditDetailsDialog(song: Song, onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(song.title) }
    var artist by rememberSaveable { mutableStateOf(song.artist.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit details") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("Title") },
                    isError = title.isBlank(),
                    supportingText = if (title.isBlank()) { { Text("Enter a title") } } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artist, onValueChange = { artist = it },
                    label = { Text("Artist") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, artist) }, enabled = title.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ScrollingSheetColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 8.dp),
        content = content
    )
}

@Composable
private fun SheetTitle(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to song menu") }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).semantics { heading() })
    }
}

@Composable
private fun MenuAction(
    icon: ImageVector,
    label: String,
    supporting: String? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Column(Modifier.padding(start = 20.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

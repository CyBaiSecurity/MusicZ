package com.cybai.musicplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.Routes
import com.cybai.musicplayer.ui.components.ArtworkCollage
import com.cybai.musicplayer.ui.components.EmptyMessage
import com.cybai.musicplayer.ui.components.PlaylistNameDialog
import com.cybai.musicplayer.ui.components.songCountLabel

/** Liked songs, then the user's playlists. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistList(
    playlists: LibraryPlaylists,
    sort: PlaylistSort,
    onSort: (PlaylistSort) -> Unit,
    viewModel: MainViewModel,
    actions: AppActions,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }

    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        // The empty state has its own create button.
        if (playlists.items.isNotEmpty()) {
            item(key = "controls") {
                FlowRow(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SortMenu(PlaylistSort.entries, sort, label = { it.label }, onSelect = onSort)
                    FilledTonalButton(onClick = { creating = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("New playlist")
                    }
                }
            }
        }
        item(key = "liked") {
            LibraryRow(
                title = "Liked songs",
                supporting = songCountLabel(playlists.likedCount),
                onClick = { actions.openPlaylist(Routes.LIKED_SONGS_ID, "Liked songs") },
                leading = {
                    IconTile(Icons.Default.Favorite, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                }
            )
        }
        if (playlists.items.isEmpty()) {
            item(key = "empty") {
                EmptyMessage(
                    Icons.AutoMirrored.Filled.QueueMusic, "No playlists yet", "Group songs for any moment.",
                    actionLabel = "New playlist", onAction = { creating = true }
                )
            }
        }
        items(playlists.items, key = { it.playlist.id }, contentType = { "playlist" }) { item ->
            PlaylistRow(
                item,
                onOpen = { actions.openPlaylist(item.playlist.id, item.playlist.name) },
                onRename = { renamingId = item.playlist.id },
                onDelete = { deletingId = item.playlist.id }
            )
        }
    }

    if (creating) {
        PlaylistNameDialog(
            "New playlist", "Create",
            onConfirm = { viewModel.createPlaylist(it); creating = false },
            onDismiss = { creating = false }
        )
    }
    playlists.items.find { it.playlist.id == renamingId }?.playlist?.let { playlist ->
        PlaylistNameDialog(
            "Rename playlist", "Rename",
            onConfirm = { viewModel.renamePlaylist(playlist, it); renamingId = null },
            onDismiss = { renamingId = null },
            initialName = playlist.name
        )
    }
    playlists.items.find { it.playlist.id == deletingId }?.playlist?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("Delete playlist?") },
            text = { Text("\"${playlist.name}\" will be deleted. Its songs stay in your library.") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.deletePlaylist(playlist); deletingId = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PlaylistRow(
    item: PlaylistItem,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    LibraryRow(
        title = item.playlist.name,
        supporting = songCountLabel(item.songCount),
        onClick = onOpen,
        leading = { ArtworkCollage(item.covers, Modifier.size(56.dp)) },
        trailing = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Default.MoreVert, contentDescription = "More options for ${item.playlist.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    )
}

@Composable
private fun LibraryRow(
    title: String,
    supporting: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun IconTile(icon: ImageVector, background: Color, tint: Color) {
    Box(Modifier.size(56.dp).clip(MaterialTheme.shapes.small).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint)
    }
}

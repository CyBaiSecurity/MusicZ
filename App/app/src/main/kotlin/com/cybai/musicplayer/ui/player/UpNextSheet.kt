package com.cybai.musicplayer.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.recommend.HomeSection
import com.cybai.musicplayer.recommend.RadioTuning
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.components.ChoiceChip
import com.cybai.musicplayer.ui.components.PillButton
import com.cybai.musicplayer.ui.components.PlaylistNameDialog
import com.cybai.musicplayer.ui.components.SongArtwork
import com.cybai.musicplayer.ui.screens.HomeSectionView

internal enum class UpNextTab(val label: String) { UP_NEXT("Up next"), RELATED("Related") }

/** The page that slides over the player, with the queue and related songs. [tab] is null while it is closed. */
@Composable
internal fun UpNextSheet(
    tab: UpNextTab?,
    onTab: (UpNextTab) -> Unit,
    onDismiss: () -> Unit,
    song: Song,
    colors: PlayerColors,
    viewModel: MainViewModel,
    actions: AppActions
) {
    // Stays on the last tab while the page slides away.
    var shownTab by remember { mutableStateOf(UpNextTab.UP_NEXT) }
    if (tab != null) shownTab = tab

    AnimatedVisibility(tab != null, enter = slideInVertically(tween(300)) { it }, exit = slideOutVertically(tween(220)) { it }) {
        BackHandler(enabled = tab != null, onBack = onDismiss)
        val drag = rememberDismissDrag(onDismiss)
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .onSizeChanged { drag.height = it.height.toFloat() }
                .graphicsLayer { translationY = drag.offset }
                .background(colors.bottom)
                .pointerInput(Unit) {}
                .nestedScroll(drag.nestedScroll)
                .semantics { paneTitle = shownTab.label }
                .windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
        ) {
            val short = maxHeight < 480.dp
            Column(Modifier.fillMaxSize()) {
                if (!short) NowPlayingRow(song, viewModel, onDismiss, Modifier.dismissHandle(drag))
                Surface(
                    Modifier.fillMaxSize(), color = colors.sheet, contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                ) {
                    Column {
                        Tabs(shownTab, onTab, Modifier.dismissHandle(drag))
                        when (shownTab) {
                            UpNextTab.UP_NEXT -> {
                                QueueHeader(viewModel, actions)
                                TuningChips(viewModel, actions)
                                QueueList(song, colors.sheet, viewModel, actions)
                            }
                            UpNextTab.RELATED -> key(song.id) { RelatedList(song, viewModel, actions) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingRow(song: Song, viewModel: MainViewModel, onOpenPlayer: () -> Unit, modifier: Modifier) {
    val controller = viewModel.musicController
    val isPlaying by controller.isPlaying.collectAsState()
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(
        modifier.fillMaxWidth().clickable(onClickLabel = "Back to player", onClick = onOpenPlayer)
            .heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongArtwork(song, Modifier.size(44.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.title, style = MaterialTheme.typography.titleSmall, color = onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            song.artist?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, style = MaterialTheme.typography.bodySmall, color = mutedOn(onSurface),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = controller::togglePlayPause) {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play", modifier = Modifier.size(28.dp), tint = onSurface
            )
        }
        IconButton(onClick = controller::skipToNext) {
            Icon(Icons.Default.SkipNext, contentDescription = "Next song", modifier = Modifier.size(28.dp), tint = onSurface)
        }
    }
}

@Composable
private fun Tabs(selected: UpNextTab, onSelect: (UpNextTab) -> Unit, modifier: Modifier) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(modifier.fillMaxWidth().padding(top = 4.dp)) {
        UpNextTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(isSelected, role = Role.Tab, onClick = { onSelect(tab) }),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    tab.label.uppercase(), style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) onSurface else mutedOn(onSurface)
                )
                if (isSelected) Box(Modifier.align(Alignment.BottomCenter).size(width = 72.dp, height = 2.dp).background(onSurface))
            }
        }
    }
}

@Composable
private fun QueueHeader(viewModel: MainViewModel, actions: AppActions) {
    val title by viewModel.musicController.queueTitle.collectAsState()
    var naming by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            if (title != null) {
                Text(
                    "Playing from", style = MaterialTheme.typography.bodySmall,
                    color = mutedOn(MaterialTheme.colorScheme.onSurface)
                )
            }
            Text(title ?: "Your queue", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PillButton("Save as playlist", onClick = { naming = true })
    }
    if (naming) {
        PlaylistNameDialog(
            "Save as playlist", "Save",
            onConfirm = { name ->
                naming = false
                val ids = viewModel.musicController.queue.value.mapNotNull { it.mediaId.toLongOrNull() }
                viewModel.createPlaylistWithSongs(name, ids)
                actions.showMessage("Saved to $name")
            },
            onDismiss = { naming = false },
            initialName = title.orEmpty()
        )
    }
}

@Composable
private fun TuningChips(viewModel: MainViewModel, actions: AppActions) {
    val controller = viewModel.musicController
    val tuning by controller.tuning.collectAsState()
    val repeatMode by controller.repeatMode.collectAsState()
    // A repeated queue never gets autoplay songs, so there would be nothing to tune.
    if (repeatMode == Player.REPEAT_MODE_ALL) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(RadioTuning.entries, key = { it.name }) { choice ->
            ChoiceChip(choice.label, selected = choice == tuning, onClick = {
                if (choice != tuning) {
                    controller.setTuning(choice)
                    actions.showMessage(
                        when (choice) {
                            RadioTuning.ALL -> "Autoplay picks from everything"
                            RadioTuning.SIMILAR -> "Autoplay stays close to this song"
                            RadioTuning.CALMER -> "Autoplay picks calmer songs"
                            RadioTuning.UPBEAT -> "Autoplay picks more upbeat songs"
                        }
                    )
                }
            })
        }
    }
}

@Composable
private fun RelatedList(song: Song, viewModel: MainViewModel, actions: AppActions) {
    val sections by produceState<List<HomeSection>?>(null) { value = viewModel.related(song) }
    val shown = sections ?: return
    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
        if (shown.isEmpty()) {
            item {
                Text(
                    "Add more songs and the ones that go with this will show here.",
                    Modifier.padding(horizontal = 32.dp, vertical = 48.dp),
                    style = MaterialTheme.typography.bodyMedium, color = mutedOn(MaterialTheme.colorScheme.onSurface)
                )
            }
        }
        items(shown, key = { it.id }) { section ->
            HomeSectionView(
                section, currentSongId = song.id,
                onPlay = { index -> viewModel.musicController.playSongs(section.songs, index, section.title) },
                onShowMenu = { actions.showMenu(it) }
            )
        }
    }
}

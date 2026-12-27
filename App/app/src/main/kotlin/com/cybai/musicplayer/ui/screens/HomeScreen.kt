package com.cybai.musicplayer.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.mood.Mood
import com.cybai.musicplayer.recommend.HomeSection
import com.cybai.musicplayer.recommend.SectionStyle
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.ScrollToTopOnTabTap
import com.cybai.musicplayer.ui.components.ChoiceChip
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private data class HomeContent(val sections: List<HomeSection>?, val mood: Mood?)

private const val CHIPS_INDEX = 1

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    actions: AppActions
) {
    val sections by viewModel.homeSections.collectAsState()
    val mood by viewModel.selectedMood.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    ScrollToTopOnTabTap(listState)
    val fade = remember { Animatable(1f) }
    var fadeJob by remember { mutableStateOf<Job?>(null) }
    // While set, the old content stays up and fades out as the new picks are computed.
    var held by remember { mutableStateOf<HomeContent?>(null) }
    // Bumped with every new set of picks, so its rows start at their first page.
    var generation by rememberSaveable { mutableIntStateOf(0) }

    val content = held ?: HomeContent(sections, mood)
    val libraryEmpty = content.sections?.isEmpty() == true && (content.mood == null || allSongs.isEmpty())

    fun changePicks(change: () -> Unit) {
        held = content
        val before = viewModel.homeSections.value
        change()
        fadeJob?.cancel()
        fadeJob = scope.launch {
            fade.animateTo(0f, tween(110))
            // The flow stays silent when the new picks equal the old ones, hence the timeout.
            withTimeoutOrNull(400) { viewModel.homeSections.first { it !== before } }
            held = null
            generation++
            if (listState.firstVisibleItemIndex >= CHIPS_INDEX) listState.scrollToItem(CHIPS_INDEX)
            fade.animateTo(1f, tween(220))
        }
    }

    val queueTitle by viewModel.musicController.queueTitle.collectAsState()
    val isPlaying by viewModel.musicController.isPlaying.collectAsState()
    val chipsStuck by remember { derivedStateOf { listState.firstVisibleItemIndex >= CHIPS_INDEX } }
    val glow = MaterialTheme.colorScheme.primaryContainer
    LazyColumn(
        state = listState, contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
            .drawBehind {
                // Gone by the time the chips stick to the top, where they need a plain background.
                val header = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.takeIf { it.index == 0 } ?: return@drawBehind
                val left = 1f - (listState.firstVisibleItemScrollOffset.toFloat() / header.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                val height = 260.dp.toPx()
                drawRect(
                    Brush.verticalGradient(listOf(glow.copy(alpha = left), glow.copy(alpha = 0f)), endY = height),
                    size = Size(size.width, height)
                )
            }
            .statusBarsPadding()
    ) {
        item(key = "header") {
            HomeHeader(
                onRefresh = if (content.sections.isNullOrEmpty()) null else ({ changePicks(viewModel::refreshHome) }),
                onOpenStats = actions::openStats, onAddMusic = actions::openAddMusic
            )
        }
        if (!libraryEmpty) {
            stickyHeader(key = "moods") {
                MoodChips(selected = mood, solid = chipsStuck, onSelect = { changePicks { viewModel.selectMood(it) } })
            }
        }
        val shown = content.sections
        when {
            shown == null -> item(key = "loading") { HomeSkeleton() }
            libraryEmpty -> item(key = "empty") {
                Message(
                    Icons.Default.LibraryMusic,
                    title = "Your music starts here",
                    body = "Add a few songs and Home will fill with picks based on what you play.",
                    action = "Add music", onAction = actions::openAddMusic
                )
            }
            shown.isEmpty() -> item(key = "no_mood_songs") {
                Message(
                    Icons.Default.Mood,
                    title = "Nothing in ${content.mood?.label.orEmpty()} yet",
                    body = "You can choose the moods for any song. Long press it, or tap its three dots, to open its menu.",
                    action = "Clear mood", onAction = { changePicks { viewModel.selectMood(null) } },
                    modifier = Modifier.graphicsLayer { alpha = fade.value }
                )
            }
            else -> items(shown, key = { "section_${it.id}" }, contentType = { it.style }) { section ->
                key(generation) {
                    HomeSectionView(
                        section = section,
                        currentSongId = currentSongId,
                        onPlay = { index ->
                            if (section.style == SectionStyle.MIX && queueTitle == section.title) viewModel.musicController.togglePlayPause()
                            else viewModel.musicController.playSongs(section.songs, index, section.title)
                        },
                        isPlaying = isPlaying && queueTitle == section.title,
                        onShowMenu = actions::showMenu,
                        modifier = Modifier.graphicsLayer { alpha = fade.value }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(onRefresh: (() -> Unit)?, onOpenStats: () -> Unit, onAddMusic: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            buildAnnotatedString {
                append("Music")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("Z") }
            },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (onRefresh != null) {
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, contentDescription = "Refresh picks") }
        }
        IconButton(onClick = onOpenStats) { Icon(Icons.Default.BarChart, contentDescription = "Listening stats") }
        IconButton(onClick = onAddMusic) { Icon(Icons.Default.Add, contentDescription = "Add music") }
    }
}

@Composable
private fun MoodChips(selected: Mood?, solid: Boolean, onSelect: (Mood) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(selected) {
        val index = selected?.ordinal ?: return@LaunchedEffect
        val info = state.layoutInfo
        val chip = info.visibleItemsInfo.find { it.index == index }
        if (chip == null) {
            state.animateScrollToItem(index)
        } else {
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            state.animateScrollBy((chip.offset + chip.size / 2 - viewportCenter).toFloat())
        }
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().background(if (solid) MaterialTheme.colorScheme.background else Color.Transparent),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(Mood.entries, key = { it.name }) { mood ->
            ChoiceChip(mood.label, selected = mood == selected, onClick = { onSelect(mood) })
        }
    }
}

@Composable
private fun Message(
    icon: ImageVector, title: String, body: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            title,
            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp)
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp).widthIn(max = 360.dp)
        )
        Button(onClick = onAction) { Text(action) }
    }
}

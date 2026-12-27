package com.cybai.musicplayer.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPositionInLayout
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.recommend.HomeSection
import com.cybai.musicplayer.recommend.SectionStyle
import com.cybai.musicplayer.ui.components.PillButton
import com.cybai.musicplayer.ui.components.SongArtwork
import com.cybai.musicplayer.ui.components.SongRow
import com.cybai.musicplayer.ui.components.songSubtitle

private const val GRID_COLUMNS = 3
private const val GRID_ROWS = 3
private const val GRID_SIZE = GRID_COLUMNS * GRID_ROWS
private const val PICKS_PER_PAGE = 4
private val GridMaxWidth = 420.dp
private val PicksMaxWidth = 420.dp
private val CardWidth = 150.dp
private val GridGap = 8.dp

@Composable
internal fun HomeSectionView(
    section: HomeSection,
    currentSongId: Long?,
    onPlay: (Int) -> Unit,
    onShowMenu: (Song) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false
) {
    if (section.style == SectionStyle.MIX) {
        MixCard(section, isPlaying, onPlay = { onPlay(0) }, modifier)
        return
    }
    Column(modifier.fillMaxWidth().padding(top = 16.dp)) {
        SectionHeader(section, onPlayAll = { onPlay(0) })
        when (section.style) {
            SectionStyle.MIX -> Unit
            SectionStyle.SPEED_DIAL -> SpeedDial(section, currentSongId, onPlay, onShowMenu)
            SectionStyle.QUICK_PICKS -> QuickPicks(section, currentSongId, onPlay, onShowMenu)
            SectionStyle.CARDS -> Cards(section, currentSongId, onPlay, onShowMenu)
        }
    }
}

@Composable
private fun SectionHeader(section: HomeSection, onPlayAll: () -> Unit) {
    val label = if (section.id.startsWith("mood_")) "Play mix" else "Play all"
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                section.title,
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            section.subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Speed dial is for picking one song, so it does without.
        if (section.style != SectionStyle.SPEED_DIAL) PillButton(label, onPlayAll, description = "$label: ${section.title}")
    }
}

/** One tap for music that suits the time of day. [isPlaying] is set while this mix is what sounds. */
@Composable
private fun MixCard(section: HomeSection, isPlaying: Boolean, onPlay: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(colors.onSurface.copy(alpha = 0.08f))
            .clickable(role = Role.Button, onClickLabel = if (isPlaying) "Pause" else "Play", onClick = onPlay)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongArtwork(section.songs.first(), Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(section.title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
            section.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
        Box(Modifier.padding(end = 4.dp).size(40.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null, tint = colors.onPrimary)
        }
    }
}

/** As wide as fits up to [max], leaving [peek] so the edge of the next page shows there is more. */
@OptIn(ExperimentalFoundationApi::class)
private data class PeekingPageSize(val max: Dp, val peek: Dp) : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int): Int =
        minOf(availableSpace - peek.roundToPx(), max.roundToPx()).coerceAtLeast(1)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpeedDial(section: HomeSection, currentSongId: Long?, onPlay: (Int) -> Unit, onShowMenu: (Song) -> Unit) {
    val pages = remember(section.songs) { section.songs.chunked(GRID_SIZE) }
    val rows = (pages.first().size + GRID_COLUMNS - 1) / GRID_COLUMNS
    HorizontalPager(
        state = rememberPagerState { pages.size },
        pageSize = PeekingPageSize(GridMaxWidth, peek = if (pages.size > 1) 24.dp else 0.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        pageSpacing = GridGap,
        verticalAlignment = Alignment.Top
    ) { page ->
        val songs = pages.getOrNull(page).orEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(GridGap)) {
            repeat(rows) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(GridGap)) {
                    repeat(GRID_COLUMNS) { column ->
                        val index = row * GRID_COLUMNS + column
                        val cell = Modifier.weight(1f).aspectRatio(1f)
                        val song = songs.getOrNull(index)
                        // Empty cells keep a short last page as tall as the others.
                        if (song == null) Spacer(cell)
                        else SongTile(
                            song, isCurrent = song.id == currentSongId,
                            onClick = { onPlay(page * GRID_SIZE + index) }, onMenu = { onShowMenu(song) }, modifier = cell
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongTile(song: Song, isCurrent: Boolean, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier) {
    val shape = MaterialTheme.shapes.medium
    val scrim = MaterialTheme.colorScheme.scrim
    Box(
        modifier
            .clip(shape)
            .combinedClickable(onLongClickLabel = "More options", onLongClick = onMenu, onClick = onClick)
            .nowPlaying(isCurrent)
    ) {
        SongArtwork(song, Modifier.fillMaxSize(), shape = shape, iconSize = 32.dp)
        Text(
            song.title,
            style = MaterialTheme.typography.labelMedium,
            // The scrim is dark in both themes, so the text on it is always white.
            color = Color.White,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent, 0.35f to scrim.copy(alpha = 0.6f), 1f to scrim.copy(alpha = 0.85f)
                    )
                )
                .padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 8.dp)
        )
        if (isCurrent) NowPlayingMark(Modifier.matchParentSize())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickPicks(section: HomeSection, currentSongId: Long?, onPlay: (Int) -> Unit, onShowMenu: (Song) -> Unit) {
    val pages = remember(section.songs) { section.songs.chunked(PICKS_PER_PAGE) }
    // Rows grow with the font size, so a short last page takes its height from a measured row.
    var rowHeight by rememberSaveable { mutableIntStateOf(0) }
    val pageHeight = with(LocalDensity.current) { (rowHeight * pages.first().size).toDp() }
    HorizontalPager(
        state = rememberPagerState { pages.size },
        pageSize = PeekingPageSize(PicksMaxWidth, peek = if (pages.size > 1) 40.dp else 0.dp),
        verticalAlignment = Alignment.Top
    ) { page ->
        Column(Modifier.fillMaxWidth().heightIn(min = pageHeight)) {
            pages.getOrNull(page).orEmpty().forEachIndexed { index, song ->
                val isCurrent = song.id == currentSongId
                SongRow(
                    song,
                    onClick = { onPlay(page * PICKS_PER_PAGE + index) },
                    onMenu = { onShowMenu(song) },
                    modifier = Modifier.onSizeChanged { rowHeight = it.height }.nowPlaying(isCurrent),
                    isCurrent = isCurrent,
                    supportingText = section.reasons[song.id] ?: songSubtitle(song)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Cards(section: HomeSection, currentSongId: Long?, onPlay: (Int) -> Unit, onShowMenu: (Song) -> Unit) {
    val state = rememberLazyListState()
    val snapToStart = remember(state) { SnapLayoutInfoProvider(state, SnapPositionInLayout { _, _, _, _, _ -> 0 }) }
    // The same line count on every card keeps the row from changing height while it scrolls.
    val supportingLines = if (section.reasons.isEmpty()) 1 else 2
    LazyRow(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(snapToStart),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(section.songs, key = { _, song -> song.id }) { index, song ->
            val isCurrent = song.id == currentSongId
            Column(
                Modifier
                    .width(CardWidth)
                    .clip(MaterialTheme.shapes.medium)
                    .combinedClickable(
                        onLongClickLabel = "More options", onLongClick = { onShowMenu(song) }, onClick = { onPlay(index) }
                    )
                    .nowPlaying(isCurrent)
                    .padding(bottom = 6.dp)
            ) {
                Box(Modifier.size(CardWidth)) {
                    SongArtwork(song, Modifier.fillMaxSize(), shape = MaterialTheme.shapes.medium, iconSize = 40.dp)
                    if (isCurrent) NowPlayingMark(Modifier.matchParentSize())
                }
                Text(
                    song.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp)
                )
                Text(
                    section.reasons[song.id] ?: songSubtitle(song),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minLines = supportingLines, maxLines = supportingLines, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}

private fun Modifier.nowPlaying(isCurrent: Boolean) =
    if (isCurrent) semantics { stateDescription = "Current song" } else this

@Composable
private fun NowPlayingMark(modifier: Modifier) {
    Box(modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium).padding(8.dp)) {
        Icon(
            Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .padding(4.dp)
                .size(16.dp)
        )
    }
}

/** Mirrors the sizes of a grid section followed by a list section, so real content lands in place. */
@Composable
internal fun HomeSkeleton() {
    val pulse = rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0.45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse"
    )
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = pulse.value }
            .semantics { contentDescription = "Loading your picks" }
    ) {
        SkeletonHeader()
        Column(
            Modifier.padding(start = 16.dp, end = 40.dp).widthIn(max = GridMaxWidth),
            verticalArrangement = Arrangement.spacedBy(GridGap)
        ) {
            repeat(GRID_ROWS) {
                Row(horizontalArrangement = Arrangement.spacedBy(GridGap)) {
                    repeat(GRID_COLUMNS) { Placeholder(Modifier.weight(1f).aspectRatio(1f)) }
                }
            }
        }
        SkeletonHeader()
        repeat(PICKS_PER_PAGE) {
            Row(Modifier.height(64.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Placeholder(Modifier.size(52.dp))
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Placeholder(Modifier.size(width = 180.dp, height = 14.dp))
                    Placeholder(Modifier.size(width = 120.dp, height = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun SkeletonHeader() {
    // 48dp is the height the Play all button gives a real section header.
    Box(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp).height(48.dp), contentAlignment = Alignment.CenterStart) {
        Placeholder(Modifier.size(width = 150.dp, height = 22.dp))
    }
}

@Composable
private fun Placeholder(modifier: Modifier) {
    Box(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

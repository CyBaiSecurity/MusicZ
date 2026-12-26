package com.cybai.musicplayer.ui.player

import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.view.HapticFeedbackConstants
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.media3.common.Player
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.playback.MusicController
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.components.SongArtwork
import com.cybai.musicplayer.ui.components.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class OpenSheet { NONE, QUEUE, SLEEP_TIMER }

@Composable
internal fun FullPlayerScreen(
    song: Song,
    viewModel: MainViewModel,
    actions: AppActions,
    onDismiss: () -> Unit
) {
    val onShowMenu: (Song) -> Unit = { actions.showMenu(it) }
    val showMessage: (String) -> Unit = { actions.showMessage(it) }
    var sheet by rememberSaveable { mutableStateOf(OpenSheet.NONE) }
    val closeSheet = { sheet = OpenSheet.NONE }
    val drag = rememberDismissDrag(onDismiss)
    val surface = MaterialTheme.colorScheme.surface
    val tint = animateColorAsState(artworkTint(song.artwork), tween(600), label = "player tint")

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { drag.height = it.height.toFloat() }
                .graphicsLayer { translationY = drag.offset }
                .drawBehind {
                    drawRect(surface)
                    drawRect(Brush.verticalGradient(0f to tint.value, 0.8f to surface))
                }
                // Taps on empty areas must not reach the screen underneath.
                .pointerInput(Unit) {}
                .dismissHandle(drag)
                .then(if (sheet == OpenSheet.NONE) Modifier else Modifier.clearAndSetSemantics {})
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                PlayerLayout(
                    song, viewModel, onDismiss, onShowMenu, showMessage,
                    onOpenQueue = { sheet = OpenSheet.QUEUE },
                    onOpenSleepTimer = { sheet = OpenSheet.SLEEP_TIMER }
                )
            }
        }
        QueueSheet(sheet == OpenSheet.QUEUE, song, viewModel, closeSheet, onShowMenu, showMessage)
        SleepTimerSheet(sheet == OpenSheet.SLEEP_TIMER, viewModel.musicController, closeSheet, showMessage)
    }
}

@Composable
private fun PlayerLayout(
    song: Song,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onShowMenu: (Song) -> Unit,
    showMessage: (String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    val controller = viewModel.musicController
    val topBar = @Composable { PlayerTopBar(controller, onDismiss, onMenu = { onShowMenu(song) }) }
    val details = @Composable { compact: Boolean ->
        TitleRow(song, onToggleLike = { viewModel.toggleFavorite(song) })
        SeekBar(song, controller)
        TransportControls(controller, compact)
        ActionsRow(song, viewModel, onOpenSleepTimer, onOpenQueue, showMessage)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPane = maxWidth > maxHeight && maxWidth >= 480.dp
        val sectionGap = if (maxHeight > 700.dp) 12.dp else 2.dp
        if (twoPane) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song, viewModel, Modifier.weight(0.42f).fillMaxHeight(), margin = 20.dp)
                ScrollIfNeeded(Modifier.weight(0.58f).padding(end = 12.dp)) {
                    topBar()
                    details(true)
                }
            }
        } else if (maxHeight < 440.dp) {
            // Split screen: the controls matter more than the picture.
            ScrollIfNeeded(Modifier.padding(horizontal = 12.dp)) {
                topBar()
                details(true)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.padding(horizontal = 12.dp)) { topBar() }
                Artwork(song, viewModel, Modifier.weight(1f).fillMaxWidth(), margin = 24.dp)
                Column(
                    Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(sectionGap)
                ) { details(false) }
            }
        }
    }
}

@Composable
private fun ScrollIfNeeded(modifier: Modifier, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    // Enabled only when there is something to scroll, or it would swallow the drag that closes the player.
    Column(
        modifier.fillMaxHeight().verticalScroll(scroll, enabled = scroll.maxValue > 0),
        verticalArrangement = Arrangement.Center
    ) { content() }
}

@Composable
private fun PlayerTopBar(controller: MusicController, onDismiss: () -> Unit, onMenu: () -> Unit) {
    val queueTitle by controller.queueTitle.collectAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onDismiss) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close player") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (queueTitle == null) "Now playing" else "Playing from",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            queueTitle?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
    }
}

@Composable
private fun Artwork(song: Song, viewModel: MainViewModel, modifier: Modifier, margin: Dp) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth - margin * 2, maxHeight - 24.dp).coerceIn(0.dp, 480.dp)
        SwipeableSong(song, viewModel, Modifier.fillMaxSize()) { shown ->
            SongArtwork(shown, Modifier.size(side), MaterialTheme.shapes.large, iconSize = side / 3)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TitleRow(song: Song, onToggleLike: () -> Unit) {
    // Marquee ignores the system animation scale, so with animations off the title wraps instead.
    val animations = remember { ValueAnimator.areAnimatorsEnabled() }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                modifier = if (animations) Modifier.basicMarquee() else Modifier,
                style = MaterialTheme.typography.titleLarge,
                maxLines = if (animations) 1 else 2, overflow = TextOverflow.Ellipsis
            )
            song.artist?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        LikeButton(song.isFavorite, onToggleLike)
    }
}

@Composable
private fun LikeButton(liked: Boolean, onToggle: () -> Unit) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    IconToggleButton(
        checked = liked,
        onCheckedChange = {
            onToggle()
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            scope.launch {
                scale.snapTo(0.7f)
                scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
            }
        },
        modifier = Modifier.semantics { stateDescription = if (liked) "Liked" else "Not liked" }
    ) {
        Icon(
            if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = "Like",
            modifier = Modifier.size(28.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
            tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SeekBar(song: Song, controller: MusicController) {
    val position by controller.currentPosition.collectAsState()
    val playerDuration by controller.duration.collectAsState()
    val duration = playerDuration.takeIf { it > 0 } ?: song.durationMs

    // Set while dragging, and after release until the player reports the new position.
    var preview by remember(song.id) { mutableStateOf<Long?>(null) }
    var dragging by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(preview, dragging, position) {
        val target = preview ?: return@LaunchedEffect
        if (!dragging && abs(position - target) < 1500) preview = null
    }
    LaunchedEffect(preview, dragging) {
        if (preview != null && !dragging) {
            delay(2000)
            preview = null
        }
    }
    // Slider drops its drag when this lambda changes, and position updates recompose us mid-drag.
    val finishSeek = remember(song.id) {
        {
            preview?.let(controller::seekTo)
            dragging = false
        }
    }
    val shown = (preview ?: position).coerceIn(0, duration.coerceAtLeast(0))

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            // Takes vertical drags that start here, so a slanted seek never closes the player.
            .draggable(rememberDraggableState {}, Orientation.Vertical)
    ) {
        Slider(
            value = if (duration > 0) shown.toFloat() / duration else 0f,
            onValueChange = {
                dragging = true
                preview = (it * duration).toLong()
            },
            onValueChangeFinished = finishSeek,
            enabled = duration > 0,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
            modifier = Modifier.semantics {
                contentDescription = "Song position"
                stateDescription = "${formatDuration(shown)} of ${formatDuration(duration)}"
            }
        )
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            Text(
                formatDuration(shown), style = style,
                color = if (dragging) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(formatDuration(duration), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TransportControls(controller: MusicController, compact: Boolean) {
    val isPlaying by controller.isPlaying.collectAsState()
    val shuffle by controller.shuffleModeEnabled.collectAsState()
    val repeatMode by controller.repeatMode.collectAsState()
    val skipSize = if (compact) 48.dp else 56.dp

    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        IconToggleButton(
            checked = shuffle, onCheckedChange = { controller.toggleShuffle() },
            modifier = Modifier.semantics { stateDescription = if (shuffle) "On" else "Off" }
        ) { ModeIcon(Icons.Default.Shuffle, "Shuffle", shuffle) }

        IconButton(onClick = controller::skipToPrevious, modifier = Modifier.size(skipSize)) {
            Icon(Icons.Default.SkipPrevious, contentDescription = "Previous song", modifier = Modifier.size(36.dp))
        }
        FilledIconButton(
            onClick = controller::togglePlayPause, shape = CircleShape,
            modifier = Modifier.size(if (compact) 60.dp else 72.dp)
                .semantics { contentDescription = if (isPlaying) "Pause" else "Play" }
        ) {
            Crossfade(isPlaying, animationSpec = tween(150), label = "play or pause") { playing ->
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, Modifier.size(36.dp))
            }
        }
        IconButton(onClick = controller::skipToNext, modifier = Modifier.size(skipSize)) {
            Icon(Icons.Default.SkipNext, contentDescription = "Next song", modifier = Modifier.size(36.dp))
        }
        IconButton(
            onClick = controller::toggleRepeat,
            modifier = Modifier.semantics {
                stateDescription = when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> "This song"
                    Player.REPEAT_MODE_ALL -> "Whole queue"
                    else -> "Off"
                }
            }
        ) {
            ModeIcon(
                if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                "Repeat", repeatMode != Player.REPEAT_MODE_OFF
            )
        }
    }
}

/** The dot marks "on" without relying on colour alone. */
@Composable
private fun ModeIcon(icon: ImageVector, description: String, on: Boolean) {
    val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = description, tint = color)
        if (on) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(4.dp).clip(CircleShape).background(color))
    }
}

@Composable
private fun ActionsRow(
    song: Song,
    viewModel: MainViewModel,
    onOpenSleepTimer: () -> Unit,
    onOpenQueue: () -> Unit,
    showMessage: (String) -> Unit
) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth()) {
        val cell = Modifier.weight(1f)
        SleepTimerAction(viewModel.musicController, onOpenSleepTimer, cell)
        PlayerAction(Icons.Default.Radio, "Start radio", cell, onClick = {
            viewModel.startRadio(song)
            showMessage("Radio started")
        })
        PlayerAction(Icons.Default.Share, "Share", cell, onClick = {
            if (!shareSong(context, song)) showMessage("No app to share with")
        })
        PlayerAction(Icons.AutoMirrored.Filled.QueueMusic, "Queue", cell, onClick = onOpenQueue)
    }
}

/** Separate so that the countdown recomposes only itself. */
@Composable
private fun SleepTimerAction(controller: MusicController, onClick: () -> Unit, modifier: Modifier) {
    val left = sleepTimeLeft(controller)
    PlayerAction(
        Icons.Default.Bedtime, left ?: "Sleep timer", modifier, onClick,
        active = left != null, description = left?.let { "Sleep timer, $it left" }
    )
}

@Composable
private fun PlayerAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit,
    active: Boolean = false,
    description: String? = null
) {
    val color: Color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })
            .heightIn(min = 52.dp)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = color,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = if (description == null) Modifier else Modifier.clearAndSetSemantics {}
        )
    }
}

/** False when the phone has nothing that can share text. */
private fun shareSong(context: Context, song: Song): Boolean {
    val link = song.sourceUrl.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, song.title)
        .putExtra(Intent.EXTRA_TEXT, listOfNotNull(song.title, link).joinToString("\n"))
    return try {
        context.startActivity(Intent.createChooser(send, null))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

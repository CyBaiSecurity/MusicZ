package com.cybai.musicplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.components.SongMenu
import com.cybai.musicplayer.ui.player.FullPlayerScreen
import com.cybai.musicplayer.ui.player.MiniPlayer
import com.cybai.musicplayer.ui.screens.AllSongsScreen
import com.cybai.musicplayer.ui.screens.DownloadScreen
import com.cybai.musicplayer.ui.screens.HomeScreen
import com.cybai.musicplayer.ui.screens.PlaylistDetailScreen
import com.cybai.musicplayer.ui.screens.PlaylistsScreen
import com.cybai.musicplayer.ui.screens.StatsScreen
import kotlinx.coroutines.launch

@Composable
fun MainScaffold(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val currentSong = remember(currentSongId, allSongs) { allSongs.find { it.id == currentSongId } }

    // Keeps the last song on screen while the player animates away.
    var lastSong by remember { mutableStateOf<Song?>(null) }
    if (currentSong != null) lastSong = currentSong

    var playerOpen by rememberSaveable { mutableStateOf(false) }
    // Compose gives Back to the handler added last. After a rotation that would be the page behind the player,
    // so the player waits until the pages are in place, and then appears without sliding in again.
    var pagesReady by remember { mutableStateOf(false) }
    var animatePlayer by remember { mutableStateOf(!playerOpen) }
    val playerVisible = playerOpen && currentSong != null && pagesReady
    LaunchedEffect(currentSong == null) { if (currentSong == null) playerOpen = false }

    var menuSongId by rememberSaveable { mutableStateOf<Long?>(null) }
    var menuPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    val showMenu: (Song, Long?) -> Unit = { song, playlistId ->
        menuSongId = song.id
        menuPlaylistId = playlistId
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            // Screen readers must not reach the pages behind the player.
            modifier = if (playerVisible) Modifier.clearAndSetSemantics {} else Modifier,
            snackbarHost = { if (!playerVisible) SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    AnimatedVisibility(currentSong != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        lastSong?.let { MiniPlayer(it, viewModel, onOpen = { playerOpen = true }) }
                    }
                    BottomTabs(navController)
                }
            }
        ) { padding ->
            LaunchedEffect(Unit) {
                pagesReady = true
                withFrameNanos {}
                animatePlayer = true
            }
            NavHost(
                navController = navController,
                startDestination = Tab.HOME.route,
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                enterTransition = { fadeIn(tween(180)) },
                exitTransition = { fadeOut(tween(120)) }
            ) {
                composable(Tab.HOME.route) {
                    HomeScreen(
                        viewModel,
                        onShowMenu = { showMenu(it, null) },
                        onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                        onAddMusic = { navController.openTab(Tab.ADD) }
                    )
                }
                composable(Tab.SONGS.route) {
                    AllSongsScreen(
                        viewModel,
                        onShowMenu = { showMenu(it, null) },
                        onAddMusic = { navController.openTab(Tab.ADD) }
                    )
                }
                composable(Tab.LIBRARY.route) {
                    PlaylistsScreen(
                        viewModel,
                        onOpenPlaylist = { id, name -> navController.navigate(Routes.playlist(id, name)) { launchSingleTop = true } },
                        onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } }
                    )
                }
                composable(Tab.ADD.route) { DownloadScreen(viewModel) }
                composable(Routes.STATS) { StatsScreen(viewModel, onBack = { navController.popBackStack() }) }
                composable(
                    Routes.PLAYLIST,
                    arguments = listOf(
                        navArgument("playlistId") { type = NavType.LongType },
                        navArgument("playlistName") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { entry ->
                    val id = entry.arguments?.getLong("playlistId") ?: Routes.LIKED_SONGS_ID
                    PlaylistDetailScreen(
                        viewModel,
                        playlistId = id,
                        playlistName = entry.arguments?.getString("playlistName").orEmpty(),
                        onBack = { navController.popBackStack() },
                        onShowMenu = { showMenu(it, id.takeIf { id != Routes.LIKED_SONGS_ID }) }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = playerVisible,
            enter = if (animatePlayer) slideInVertically(tween(320)) { it } else EnterTransition.None,
            exit = slideOutVertically(tween(260)) { it }
        ) {
            BackHandler { playerOpen = false }
            lastSong?.let { song ->
                FullPlayerScreen(
                    song, viewModel,
                    onDismiss = { playerOpen = false },
                    onShowMenu = { showMenu(it, null) },
                    showMessage = showMessage
                )
            }
        }

        // Looked up live, so the sheet shows edits at once and closes if the song is deleted.
        val menuSong = allSongs.find { it.id == menuSongId }
        if (menuSong != null) {
            SongMenu(menuSong, menuPlaylistId, viewModel, onDismiss = { menuSongId = null }, showMessage = showMessage)
        }

        // At the top, clear of the playback controls.
        if (playerVisible) SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp))
    }
}

@Composable
private fun BottomTabs(navController: NavHostController) {
    val tabTaps = LocalTabTaps.current
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { tab ->
            val selected = route == tab.route || (tab == Tab.LIBRARY && route == Routes.PLAYLIST)
            NavigationBarItem(
                selected = selected,
                onClick = { if (!navController.openTab(tab)) tabTaps.tryEmit(Unit) },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { Text(tab.title) }
            )
        }
    }
}

/** False when the first page of [tab] is already on screen. */
private fun NavHostController.openTab(tab: Tab): Boolean {
    // Home is always at the bottom of the stack, with at most one other tab above it.
    val openTab = Tab.entries.firstOrNull { it != Tab.HOME && isOnStack(it.route) } ?: Tab.HOME
    return when (tab) {
        // From a page inside the tab, back to its first page.
        openTab -> popBackStack(tab.route, inclusive = false)
        Tab.HOME -> popBackStack(Tab.HOME.route, inclusive = false, saveState = true)
        else -> {
            navigate(tab.route) {
                popUpTo(graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            true
        }
    }
}

private fun NavHostController.isOnStack(route: String) = try {
    getBackStackEntry(route)
    true
} catch (e: IllegalArgumentException) {
    false
}

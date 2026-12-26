package com.cybai.musicplayer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import com.cybai.musicplayer.ui.components.SongMenu
import com.cybai.musicplayer.ui.player.MiniPlayer
import com.cybai.musicplayer.ui.player.PlayerHost
import com.cybai.musicplayer.ui.player.rememberPlayerState
import com.cybai.musicplayer.ui.screens.AllSongsScreen
import com.cybai.musicplayer.ui.screens.DownloadScreen
import com.cybai.musicplayer.ui.screens.HomeScreen
import com.cybai.musicplayer.ui.screens.LibraryScreen
import com.cybai.musicplayer.ui.screens.PlaylistDetailScreen
import com.cybai.musicplayer.ui.screens.SearchScreen
import com.cybai.musicplayer.ui.screens.StatsScreen

@Composable
fun MainScaffold(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val player = rememberPlayerState(remember(currentSongId, allSongs) { allSongs.find { it.id == currentSongId } })

    var menuSongId by rememberSaveable { mutableStateOf<Long?>(null) }
    var menuPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actions = remember(navController, player) {
        AppActions(navController, player, snackbar, scope, onShowMenu = { song, playlistId ->
            menuSongId = song.id
            menuPlaylistId = playlistId
        })
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            // Screen readers must not reach the pages behind the player.
            modifier = if (player.isShown) Modifier.clearAndSetSemantics {} else Modifier,
            snackbarHost = { if (!player.isShown) SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    AnimatedVisibility(player.song != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        player.lastSong?.let { MiniPlayer(it, viewModel, player) }
                    }
                    BottomTabs(navController)
                }
            }
        ) { padding ->
            LaunchedEffect(Unit) { player.onPagesReady() }
            Pages(navController, viewModel, actions, Modifier.padding(padding).consumeWindowInsets(padding))
        }

        PlayerHost(player, viewModel, actions)

        // Looked up live, so the sheet shows edits at once and closes if the song is deleted.
        val menuSong = allSongs.find { it.id == menuSongId }
        if (menuSong != null) {
            SongMenu(menuSong, menuPlaylistId, viewModel, actions, onDismiss = { menuSongId = null })
        }

        // At the top, clear of the playback controls.
        if (player.isShown) SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp))
    }
}

@Composable
private fun Pages(navController: NavHostController, viewModel: MainViewModel, actions: AppActions, modifier: Modifier) {
    NavHost(
        navController = navController,
        startDestination = Tab.HOME.route,
        modifier = modifier,
        enterTransition = { fadeIn(tween(180)) },
        exitTransition = { fadeOut(tween(120)) }
    ) {
        composable(Tab.HOME.route) { HomeScreen(viewModel, actions) }
        composable(Tab.SEARCH.route) { SearchScreen(viewModel, actions) }
        composable(Tab.LIBRARY.route) { LibraryScreen(viewModel, actions) }
        composable(Routes.SONGS) { AllSongsScreen(viewModel, actions) }
        composable(Routes.ADD_MUSIC) { DownloadScreen(viewModel, actions) }
        composable(Routes.STATS) { StatsScreen(viewModel, actions) }
        composable(
            Routes.PLAYLIST,
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("name") { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            PlaylistDetailScreen(
                viewModel, actions,
                playlistId = entry.arguments?.getLong("id") ?: Routes.LIKED_SONGS_ID,
                playlistName = entry.arguments?.getString("name").orEmpty()
            )
        }
    }
}

@Composable
private fun BottomTabs(navController: NavHostController) {
    val tabTaps = LocalTabTaps.current
    // Read so that the tabs follow every page change.
    val entry = navController.currentBackStackEntryAsState().value
    val openTab = remember(entry) { navController.openTab() }
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { tab ->
            val selected = tab == openTab
            NavigationBarItem(
                selected = selected,
                onClick = { if (!navController.switchTo(tab)) tabTaps.tryEmit(Unit) },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { Text(tab.title) }
            )
        }
    }
}

/** Home is always at the bottom of the stack, with at most one other tab above it. */
private fun NavHostController.openTab(): Tab = Tab.entries.firstOrNull { it != Tab.HOME && isOnStack(it.route) } ?: Tab.HOME

/** False when the first page of [tab] is already on screen. */
private fun NavHostController.switchTo(tab: Tab): Boolean =
    when (tab) {
        // From a page inside the tab, back to its first page.
        openTab() -> popBackStack(tab.route, inclusive = false)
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

private fun NavHostController.isOnStack(route: String) = try {
    getBackStackEntry(route)
    true
} catch (e: IllegalArgumentException) {
    false
}

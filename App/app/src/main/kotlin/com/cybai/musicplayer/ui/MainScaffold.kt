package com.cybai.musicplayer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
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
import com.cybai.musicplayer.ui.screens.DownloadScreen
import com.cybai.musicplayer.ui.screens.HomeScreen
import com.cybai.musicplayer.ui.screens.LibraryScreen
import com.cybai.musicplayer.ui.screens.PlaylistDetailScreen
import com.cybai.musicplayer.ui.screens.SearchScreen
import com.cybai.musicplayer.ui.screens.SettingsScreen
import com.cybai.musicplayer.ui.screens.StatsScreen

@Composable
fun MainScaffold(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val player = rememberPlayerState(remember(currentSongId, allSongs) { allSongs.find { it.id == currentSongId } })

    var menuSongId by rememberSaveable { mutableStateOf<Long?>(null) }
    var menuPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var menuAtPlaylists by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actions = remember(navController, player) {
        AppActions(navController, player, snackbar, scope, onShowMenu = { song, playlistId, startAtPlaylists ->
            menuSongId = song.id
            menuPlaylistId = playlistId
            menuAtPlaylists = startAtPlaylists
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
            val sharedText by viewModel.sharedText.collectAsState()
            LaunchedEffect(sharedText) { if (sharedText != null) actions.openAddMusic() }
            // Pages reach under the status bar, so that Home can colour it.
            val direction = LocalLayoutDirection.current
            val sides = PaddingValues(
                start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction),
                bottom = padding.calculateBottomPadding()
            )
            Pages(navController, viewModel, actions, Modifier.padding(sides).consumeWindowInsets(sides))
        }

        PlayerHost(player, viewModel, actions)

        // Looked up live, so the sheet shows edits at once and closes if the song is deleted.
        val menuSong = allSongs.find { it.id == menuSongId }
        if (menuSong != null) {
            SongMenu(menuSong, menuPlaylistId, menuAtPlaylists, viewModel, actions, onDismiss = { menuSongId = null })
        }

        if (player.isShown) {
            // Over the player at the top, clear of its controls; over the queue at the bottom, clear of its header.
            val place = if (player.isUpNextShown) Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            else Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp)
            SnackbarHost(snackbar, place)
        }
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
        composable(Tab.SEARCH.route) { Page { SearchScreen(viewModel, actions) } }
        composable(Tab.LIBRARY.route) { Page { LibraryScreen(viewModel, actions) } }
        composable(Routes.ADD_MUSIC) { Page { DownloadScreen(viewModel, actions) } }
        composable(Routes.STATS) { Page { StatsScreen(viewModel, actions) } }
        composable(Routes.SETTINGS) { Page { SettingsScreen(actions) } }
        composable(
            Routes.PLAYLIST,
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("name") { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            Page {
                PlaylistDetailScreen(
                    viewModel, actions,
                    playlistId = entry.arguments?.getLong("id") ?: Routes.LIKED_SONGS_ID,
                    playlistName = entry.arguments?.getString("name").orEmpty()
                )
            }
        }
    }
}

/** Every page but Home stays below the status bar. */
@Composable
private fun Page(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().statusBarsPadding()) { content() }

@Composable
private fun BottomTabs(navController: NavHostController) {
    val tabTaps = LocalTabTaps.current
    // Read so that the tabs follow every page change.
    val entry = navController.currentBackStackEntryAsState().value
    val openTab = remember(entry) { navController.openTab() }
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Tab.entries.forEach { tab ->
            val selected = tab == openTab
            NavigationBarItem(
                selected = selected,
                onClick = { if (!navController.switchTo(tab)) tabTaps.tryEmit(Unit) },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                label = { Text(tab.title) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSurface, selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant, indicatorColor = Color.Transparent
                )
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

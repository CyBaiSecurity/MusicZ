package com.cybai.musicplayer.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Stable
import androidx.navigation.NavHostController
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.ui.player.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What any screen can ask of the app around it: open a page, show a song's menu, show a message. */
@Stable
class AppActions(
    private val navController: NavHostController,
    private val player: PlayerState,
    private val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
    private val onShowMenu: (Song, playlistId: Long?, startAtPlaylists: Boolean) -> Unit
) {
    fun openAddMusic() = open(Routes.ADD_MUSIC)
    fun openStats() = open(Routes.STATS)
    fun openSettings() = open(Routes.SETTINGS)
    fun openPlaylist(id: Long, name: String) = open(Routes.playlist(id, name))

    fun back() {
        navController.popBackStack()
    }

    /** [playlistId] is set on a playlist's own page, to offer "Remove from this playlist". */
    fun showMenu(song: Song, playlistId: Long? = null) = onShowMenu(song, playlistId, false)

    fun choosePlaylist(song: Song) = onShowMenu(song, null, true)

    /** Replaces the message on screen. [onAction] runs when the user taps [action], such as "Undo". */
    fun showMessage(text: String, action: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long
            if (snackbar.showSnackbar(text, action, duration = duration) == SnackbarResult.ActionPerformed) onAction()
        }
    }

    /** Pages open behind the player, so it makes room for them. */
    private fun open(route: String) {
        player.close()
        navController.navigate(route) { launchSingleTop = true }
    }
}

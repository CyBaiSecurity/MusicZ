package com.cybai.musicplayer.ui

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(val route: String, val title: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    SONGS("songs", "Songs", Icons.Outlined.MusicNote, Icons.Filled.MusicNote),
    LIBRARY("playlists", "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
    ADD("download", "Add", Icons.Outlined.AddCircleOutline, Icons.Filled.AddCircle)
}

object Routes {
    const val STATS = "stats"
    const val PLAYLIST = "playlist_detail/{playlistId}?name={playlistName}"
    const val LIKED_SONGS_ID = -1L

    fun playlist(id: Long, name: String) = "playlist_detail/$id?name=${Uri.encode(name)}"
}

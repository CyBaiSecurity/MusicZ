package com.cybai.musicplayer.ui

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(val route: String, val title: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    SEARCH("search", "Search", Icons.Outlined.Search, Icons.Filled.Search),
    LIBRARY("library", "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic)
}

/** Pages opened from the tabs. Open them through [AppActions]. */
object Routes {
    const val ADD_MUSIC = "add_music"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val PLAYLIST = "playlist/{id}?name={name}"
    const val LIKED_SONGS_ID = -1L

    fun playlist(id: Long, name: String) = "playlist/$id?name=${Uri.encode(name)}"
}

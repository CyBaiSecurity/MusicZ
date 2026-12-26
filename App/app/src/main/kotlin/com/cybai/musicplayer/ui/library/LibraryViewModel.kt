package com.cybai.musicplayer.ui.library

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cybai.musicplayer.data.MusicDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

enum class LibraryFilter(val label: String) { PLAYLISTS("Playlists"), SONGS("Songs") }

data class LibraryPlaylists(val likedCount: Int, val items: List<PlaylistItem>)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = MusicDatabase.getDatabase(application)
    private val preferences = application.getSharedPreferences("library", Context.MODE_PRIVATE)

    private val _filter = MutableStateFlow(
        LibraryFilter.entries.find { it.name == preferences.getString(KEY_FILTER, null) } ?: LibraryFilter.PLAYLISTS
    )
    val filter = _filter.asStateFlow()

    private val _sort = MutableStateFlow(
        PlaylistSort.entries.find { it.name == preferences.getString(KEY_SORT, null) } ?: PlaylistSort.RECENT
    )
    val sort = _sort.asStateFlow()

    /** Null while loading. */
    val playlists: StateFlow<LibraryPlaylists?> = combine(
        database.playlistDao().getAllPlaylists(),
        database.playlistDao().getAllPlaylistSongs(),
        database.songDao().getAllSongs(),
        _sort
    ) { playlists, entries, songs, sort ->
        LibraryPlaylists(
            likedCount = songs.count { it.isFavorite },
            items = sortPlaylists(playlistItems(playlists, entries, songs), sort)
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFilter(filter: LibraryFilter) {
        _filter.value = filter
        preferences.edit().putString(KEY_FILTER, filter.name).apply()
    }

    fun setSort(sort: PlaylistSort) {
        _sort.value = sort
        preferences.edit().putString(KEY_SORT, sort.name).apply()
    }

    private companion object {
        const val KEY_FILTER = "filter"
        const val KEY_SORT = "playlist_sort"
    }
}

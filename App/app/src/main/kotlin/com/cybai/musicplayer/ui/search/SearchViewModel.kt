package com.cybai.musicplayer.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.cybai.musicplayer.data.Artist
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.RecentSearch
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.Serializable

/** A list of songs opened inside the Search tab. [key] is the typed text, the artist's key or the mood's name. */
data class SearchPage(val kind: Kind, val key: String, val title: String) : Serializable {
    enum class Kind { SONGS, ARTIST, MOOD }
}

data class SearchPageSongs(val page: SearchPage, val songs: List<Song>)

@OptIn(FlowPreview::class)
class SearchViewModel(application: Application, private val state: SavedStateHandle) : AndroidViewModel(application) {
    private val database = MusicDatabase.getDatabase(application)
    private val recentSearches = database.recentSearchDao()

    val query: StateFlow<String> = state.getStateFlow(QUERY, "")
    val page: StateFlow<SearchPage?> = state.getStateFlow(PAGE, null)

    /** Null while loading. */
    val library: StateFlow<LibrarySearch?> =
        combine(database.songDao().getAllSongs(), database.playlistDao().getAllPlaylists()) { songs, playlists -> songs to playlists }
            .conflate()
            .map { (songs, playlists) -> LibrarySearch(songs, playlists) }
            .flowOn(Dispatchers.Default)
            .keep()

    /** Null while loading. */
    val recent: StateFlow<List<String>?> =
        recentSearches.getRecent(MAX_RECENT).map { searches -> searches.map { it.query } }.keep()

    /** Stays on the last results until the next ones are ready. Null when nothing is typed. */
    val results: StateFlow<SearchResults?> =
        combine(library.filterNotNull(), query.debounce { if (it.isBlank()) 0L else TYPING_PAUSE_MS }) { library, text ->
            if (text.isBlank()) null else library.search(text)
        }.flowOn(Dispatchers.Default).keep()

    val pageSongs: StateFlow<SearchPageSongs?> =
        combine(library.filterNotNull(), page) { library, page ->
            page?.let { SearchPageSongs(it, library.songsOn(it)) }
        }.flowOn(Dispatchers.Default).keep()

    fun setQuery(text: String) {
        state[QUERY] = text
    }

    /** For when the user is done typing, not for each letter. */
    fun saveSearch() {
        val text = query.value.trim()
        if (text.length < 2) return
        viewModelScope.launch { recentSearches.save(RecentSearch(text, System.currentTimeMillis())) }
    }

    fun removeRecent(text: String) {
        viewModelScope.launch { recentSearches.delete(text) }
    }

    fun openAllSongs(results: SearchResults) = open(SearchPage(SearchPage.Kind.SONGS, results.query, "“${results.query}”"))
    fun openArtist(artist: Artist) = open(SearchPage(SearchPage.Kind.ARTIST, artist.key, artist.name))
    fun openMood(mood: Mood) = open(SearchPage(SearchPage.Kind.MOOD, mood.name, mood.label))

    fun closePage() = open(null)

    private fun open(page: SearchPage?) {
        state[PAGE] = page
    }

    private fun LibrarySearch.songsOn(page: SearchPage): List<Song> = when (page.kind) {
        SearchPage.Kind.SONGS -> search(page.key).songs
        SearchPage.Kind.ARTIST -> artists.find { it.key == page.key }?.songs.orEmpty()
        SearchPage.Kind.MOOD -> moods[Mood.valueOf(page.key)].orEmpty()
    }

    private fun <T> Flow<T>.keep(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private companion object {
        const val QUERY = "query"
        const val PAGE = "page"
        const val MAX_RECENT = 8
        const val TYPING_PAUSE_MS = 120L
    }
}

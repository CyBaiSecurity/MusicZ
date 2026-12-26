package com.cybai.musicplayer.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.OnTabTap
import com.cybai.musicplayer.ui.components.EmptyMessage
import com.cybai.musicplayer.ui.search.SearchField
import com.cybai.musicplayer.ui.search.SearchLanding
import com.cybai.musicplayer.ui.search.SearchResultList
import com.cybai.musicplayer.ui.search.SearchSongsPage
import com.cybai.musicplayer.ui.search.SearchViewModel
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(viewModel: MainViewModel, actions: AppActions) {
    val search: SearchViewModel = viewModel()
    val page by search.page.collectAsState()
    val pageSongs by search.pageSongs.collectAsState()
    val library by search.library.collectAsState()
    val recent by search.recent.collectAsState()
    val results by search.results.collectAsState()
    val currentSongId by viewModel.musicController.currentSongId.collectAsState()
    // The field owns its text; reading it back through a flow can make the cursor jump while typing.
    var field by remember { mutableStateOf(search.query.value.let { TextFieldValue(it, TextRange(it.length)) }) }
    // Kept here so that both are where the user left them after a page is closed.
    val landingState = rememberLazyGridState()
    val resultsState = rememberLazyListState()
    OnTabTap { if (search.page.value != null) search.closePage() else resultsState.animateScrollToItem(0) }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    fun type(value: TextFieldValue) {
        val changed = value.text != field.text
        field = value
        if (changed) {
            search.setQuery(value.text)
            scope.launch { resultsState.scrollToItem(0) }
        }
    }

    fun finishTyping() {
        search.saveSearch()
        focusManager.clearFocus()
    }

    BackHandler(enabled = page != null, onBack = search::closePage)

    val openPage = page
    if (openPage != null) {
        SearchSongsPage(
            openPage.title,
            // The songs may still be those of the page before.
            songs = pageSongs?.takeIf { it.page == openPage }?.songs,
            currentSongId = currentSongId,
            onBack = search::closePage,
            onPlay = { songs, index, shuffle -> viewModel.musicController.playSongs(songs, index, openPage.title, shuffle) },
            onMenu = { actions.showMenu(it) }
        )
    } else {
        Column(Modifier.fillMaxSize().imePadding()) {
            val loaded = library
            val found = results
            if (loaded != null && loaded.songs.isEmpty()) {
                EmptyMessage(
                    Icons.Default.LibraryMusic, "Nothing to search yet", "Add a song to get started.",
                    Modifier.verticalScroll(rememberScrollState()),
                    actionLabel = "Add music", onAction = actions::openAddMusic
                )
            } else {
                SearchField(
                    field, onChange = ::type, onSearch = ::finishTyping,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
                )
                Spacer(Modifier.height(8.dp))
                if (field.text.isBlank()) {
                    val searches = recent
                    if (loaded != null && searches != null) {
                        SearchLanding(
                            searches, loaded.moods.keys.toList(), landingState,
                            onSearch = {
                                type(TextFieldValue(it, TextRange(it.length)))
                                finishTyping()
                            },
                            onRemove = search::removeRecent,
                            onOpenMood = {
                                focusManager.clearFocus()
                                search.openMood(it)
                            }
                        )
                    }
                } else if (found != null && found.isEmpty) {
                    EmptyMessage(
                        Icons.Default.SearchOff, "No results", "Nothing matches “${found.query}”.",
                        Modifier.verticalScroll(rememberScrollState())
                    )
                } else if (found != null) {
                    SearchResultList(
                        found, resultsState, currentSongId,
                        onPlay = { songs, index ->
                            finishTyping()
                            viewModel.musicController.playSongs(songs, index, "“${found.query}”")
                        },
                        onMenu = { actions.showMenu(it) },
                        onShowAll = {
                            finishTyping()
                            search.openAllSongs(found)
                        },
                        onOpenArtist = {
                            finishTyping()
                            search.openArtist(it)
                        },
                        onOpenPlaylist = {
                            finishTyping()
                            actions.openPlaylist(it.id, it.name)
                        }
                    )
                }
            }
        }
    }
}

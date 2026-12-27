package com.cybai.musicplayer.ui

import kotlinx.coroutines.flow.update
import com.cybai.musicplayer.data.SongFiles
import android.provider.OpenableColumns
import android.net.Uri
import android.app.Application
import android.os.Environment
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.*
import com.cybai.musicplayer.data.*
import com.cybai.musicplayer.playback.MusicController
import com.cybai.musicplayer.mood.LibraryAnalysisWorker
import com.cybai.musicplayer.mood.Mood
import com.cybai.musicplayer.recommend.HomeSection
import com.cybai.musicplayer.recommend.RecommendationRepository
import com.cybai.musicplayer.worker.DownloadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val database = MusicDatabase.getDatabase(application)
    private val songDao = database.songDao()
    private val playlistDao = database.playlistDao()
    private val workManager = WorkManager.getInstance(application)
    
    val musicController = MusicController(application)

    // Loaded at start, not on first use, so opening a tab never flashes its empty state.
    private val loadedSongs = songDao.getAllSongs().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val allSongs = loadedSongs.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** False until the library has been read once. */
    val libraryLoaded = loadedSongs.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /** Hidden because their files are gone. */
    val missingSongs = songDao.getMissingSongs().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val favoriteSongs = songDao.getFavoriteSongs().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playlists = playlistDao.getAllPlaylists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    enum class SortOrder(val label: String) {
        DATE_ADDED("Recently added"), NAME_ASC("Title A–Z"), NAME_DESC("Title Z–A"), ARTIST("Artist"), MOST_PLAYED("Most played")
    }

    private val _sortOrder = MutableStateFlow(SortOrder.DATE_ADDED)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    val sortOrder = _sortOrder.asStateFlow()

    private val recommendations = RecommendationRepository(application)
    private val _selectedMood = MutableStateFlow<Mood?>(null)
    val selectedMood = _selectedMood.asStateFlow()
    private val homeSeed = MutableStateFlow(System.currentTimeMillis())

    /** Null while loading, so the UI can tell "loading" from "empty library". */
    val homeSections: StateFlow<List<HomeSection>?> = recommendations.home(_selectedMood, homeSeed)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Tapping the active mood again clears it. */
    fun selectMood(mood: Mood?) {
        _selectedMood.value = if (mood == _selectedMood.value) null else mood
    }

    fun refreshHome() {
        homeSeed.value = System.currentTimeMillis()
    }

    fun startRadio(song: Song) {
        viewModelScope.launch {
            val next = recommendations.radio(song, exclude = setOf(song.id), limit = 30)
            musicController.playRadio(song, next)
        }
    }

    suspend fun related(song: Song): List<HomeSection> = recommendations.related(song)

    /** Song id to what it shares with [song], such as "Similar tempo". */
    suspend fun connections(song: Song): Map<Long, String> = recommendations.connections(song)

    fun setMoods(song: Song, moods: Set<Mood>) {
        viewModelScope.launch { songDao.setUserMoods(song.id, Mood.format(moods)) }
    }

    fun updateDetails(song: Song, title: String, artist: String, album: String = song.album.orEmpty()) {
        if (title.isBlank()) return
        viewModelScope.launch {
            songDao.updateDetails(song.id, title.trim(), artist.trim().ifEmpty { null }, album.trim().ifEmpty { null })
            LibraryAnalysisWorker.enqueue(getApplication())
        }
    }

    fun renamePlaylist(playlist: Playlist, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlistDao.renamePlaylist(playlist.id, name.trim()) }
    }

    fun removeSongFromPlaylist(songId: Long, playlistId: Long) {
        viewModelScope.launch { playlistDao.removeSongFromPlaylist(playlistId, songId) }
    }

    val sortedSongs = combine(allSongs, _sortOrder, _searchQuery) { songs, order, query ->
        val filtered = if (query.isBlank()) {
            songs
        } else {
            songs.filter { it.title.contains(query.trim(), ignoreCase = true) || it.artist?.contains(query.trim(), ignoreCase = true) == true }
        }
        
        when (order) {
            SortOrder.NAME_ASC -> filtered.sortedBy { it.title.lowercase() }
            SortOrder.NAME_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            SortOrder.ARTIST -> filtered.sortedWith(compareBy({ it.artist == null }, { it.artist?.lowercase() }, { it.title.lowercase() }))
            SortOrder.MOST_PLAYED -> filtered.sortedByDescending { it.playCount }
            SortOrder.DATE_ADDED -> filtered.sortedByDescending { it.dateAdded }
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun setSortOrder(order: SortOrder) {
        _sortOrder.value = order
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    private val _sharedText = MutableStateFlow<String?>(null)
    /** Text another app sent with its Share button, until the Add music page takes it. */
    val sharedText = _sharedText.asStateFlow()

    fun share(text: String?) {
        _sharedText.value = text
    }

    private val watchedDownload = MutableStateFlow<UUID?>(null)

    /** The running download, also one started before the app was reopened, or else how the last one ended. */
    val downloadStatus: StateFlow<WorkInfo?> =
        combine(workManager.getWorkInfosByTagFlow(DOWNLOAD_TAG), watchedDownload) { downloads, watched ->
            downloads.find { !it.state.isFinished }?.also { watchedDownload.value = it.id } ?: downloads.find { it.id == watched }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var scanJob: Job? = null
    private var leftAt: Long? = null

    /** Looks for added or missing files, and gives Home new picks after a longer break. */
    fun onAppOpened() {
        if (leftAt?.let { SystemClock.elapsedRealtime() - it > NEW_VISIT_MS } == true) refreshHome()
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            val musicDir = getApplication<Application>().getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: return@launch
            LibraryScanner(database, CoverStore.of(getApplication())).scan(musicDir)
            if (songDao.getSongsToAnalyze().isNotEmpty()) LibraryAnalysisWorker.enqueue(getApplication())
        }
    }

    data class ImportStatus(val total: Int, val added: Int = 0, val alreadyThere: Int = 0, val failed: Int = 0) {
        val done get() = added + alreadyThere + failed
        val isRunning get() = done < total
    }

    private val _importStatus = MutableStateFlow<ImportStatus?>(null)
    /** Songs being copied from elsewhere on the phone, or how the last time went. */
    val importStatus = _importStatus.asStateFlow()

    fun importSongs(files: List<Uri>) {
        if (files.isEmpty() || _importStatus.value?.isRunning == true) return
        _importStatus.value = ImportStatus(files.size)
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val folder = app.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            for (uri in files) {
                val result = if (folder == null) SongFiles.Copied.FAILED
                else SongFiles.copyInto(folder, fileName(uri)) { app.contentResolver.openInputStream(uri) }
                _importStatus.update {
                    when (result) {
                        SongFiles.Copied.ADDED -> it?.copy(added = it.added + 1)
                        SongFiles.Copied.ALREADY_THERE -> it?.copy(alreadyThere = it.alreadyThere + 1)
                        SongFiles.Copied.FAILED -> it?.copy(failed = it.failed + 1)
                    }
                }
            }
            scanJob?.join()
            onAppOpened()
        }
    }

    private fun fileName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: RuntimeException) {
            null
        } ?: uri.lastPathSegment ?: "Song"
        if (SongFiles.hasSongName(name)) return name
        return when (resolver.getType(uri)) {
            "audio/mpeg", "audio/mp3" -> "$name.mp3"
            "audio/mp4", "audio/x-m4a" -> "$name.m4a"
            "audio/ogg" -> "$name.ogg"
            "audio/flac", "audio/x-flac" -> "$name.flac"
            else -> name
        }
    }

    fun onAppLeft() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun downloadSong(url: String) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("url" to url))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(DOWNLOAD_TAG)
            .build()
        watchedDownload.value = request.id
        workManager.enqueueUniqueWork("download_$url", ExistingWorkPolicy.KEEP, request)
    }

    /** Only on the user's request; the scan itself never deletes. */
    fun removeMissingSongs() {
        viewModelScope.launch {
            val gone = withContext(Dispatchers.IO) { missingSongs.value.filterNot { File(it.filePath).exists() } }
            // Out of the queue too, or playback would stop when it reached one of them.
            gone.forEach { musicController.removeSongEverywhere(it.id) }
            withContext(Dispatchers.IO) { gone.forEach { database.removeSong(it) } }
        }
    }

    fun playSong(song: Song) {
        val songs = sortedSongs.value
        musicController.playSongs(songs, songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0), "Your songs")
    }

    fun deleteSong(song: Song) {
        musicController.removeSongEverywhere(song.id)
        viewModelScope.launch(Dispatchers.IO) {
            if (!song.isImported && songDao.countOthersWithFile(song.filePath, song.id) == 0) File(song.filePath).delete()
            database.removeSong(song)
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            playlistDao.insertPlaylist(Playlist(name = name, createdAt = System.currentTimeMillis()))
        }
    }

    fun createPlaylistWithSong(name: String, songId: Long) {
        viewModelScope.launch {
            val playlistId = playlistDao.insertPlaylist(Playlist(name = name, createdAt = System.currentTimeMillis()))
            playlistDao.addSongs(playlistId, listOf(songId))
        }
    }

    fun createPlaylistWithSongs(name: String, songIds: List<Long>) {
        viewModelScope.launch {
            val playlistId = playlistDao.insertPlaylist(Playlist(name = name, createdAt = System.currentTimeMillis()))
            playlistDao.addSongs(playlistId, songIds.distinct())
        }
    }

    fun deletePlaylist(playlist: Playlist) {
        viewModelScope.launch {
            database.removePlaylist(playlist)
        }
    }

    fun addSongToPlaylist(songId: Long, playlistId: Long) {
        viewModelScope.launch {
            playlistDao.addSongs(playlistId, listOf(songId))
        }
    }

    fun getSongsInPlaylist(playlistId: Long): Flow<List<Song>> {
        return playlistDao.getSongsInPlaylist(playlistId)
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            songDao.updateFavoriteStatus(song.id, !song.isFavorite)
        }
    }

    fun playNext(song: Song) {
        musicController.playNext(song)
    }

    fun resetStats() {
        viewModelScope.launch(Dispatchers.IO) {
            songDao.resetAllStats()
            database.playEventDao().deleteAll()
            refreshHome()
        }
    }

    override fun onCleared() {
        super.onCleared()
        musicController.release()
    }

    private companion object {
        const val DOWNLOAD_TAG = "download"
        const val NEW_VISIT_MS = 30 * 60 * 1000L
    }
}

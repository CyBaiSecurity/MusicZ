package com.cybai.musicplayer.recommend

import android.content.Context
import com.cybai.musicplayer.data.MusicDatabase
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Feeds the database into the pure [Recommender]. Everything stays on the phone. */
class RecommendationRepository(context: Context) {
    private val db = MusicDatabase.getDatabase(context)

    fun home(mood: Flow<Mood?>, refreshSeed: Flow<Long>): Flow<List<HomeSection>> {
        val feed = HomeFeed({ db.playEventDao().eventsSinceOnce(historyStart()) }, ::currentMoment)
        return combine(db.songDao().getAllSongs(), mood, refreshSeed, ::Triple)
            .map { (songs, selected, seed) -> feed.update(songs, selected, seed) }
            .distinctUntilChanged { old, new -> old === new }
            .flowOn(Dispatchers.Default)
    }

    suspend fun radio(current: Song, exclude: Set<Long>, limit: Int = 20, tuning: RadioTuning = RadioTuning.ALL): List<Song> = withContext(Dispatchers.Default) {
        Recommender.radio(
            current, db.songDao().getAllSongsOnce(), db.playEventDao().eventsSinceOnce(historyStart()),
            currentMoment(), exclude, limit, System.nanoTime(), tuning
        )
    }

    suspend fun related(current: Song): List<HomeSection> = withContext(Dispatchers.Default) {
        Recommender.related(
            current, db.songDao().getAllSongsOnce(), db.playEventDao().eventsSinceOnce(historyStart()), currentMoment(), System.nanoTime()
        )
    }

    suspend fun connections(current: Song): Map<Long, String> = withContext(Dispatchers.Default) {
        Recommender.connections(current, db.songDao().getAllSongsOnce(), db.playEventDao().eventsSinceOnce(historyStart()))
    }

    private fun historyStart() = System.currentTimeMillis() - HISTORY_MS

    companion object {
        private const val HISTORY_MS = 180L * 24 * 60 * 60 * 1000

        fun currentMoment(): ListeningMoment {
            val now = Calendar.getInstance()
            return ListeningMoment(now.timeInMillis, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.DAY_OF_WEEK))
        }
    }
}

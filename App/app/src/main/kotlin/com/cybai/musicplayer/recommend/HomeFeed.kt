package com.cybai.musicplayer.recommend

import com.cybai.musicplayer.data.PlayEvent
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood

/**
 * Keeps Home still while it is on screen. Song rows change every few seconds during playback, but picks are only
 * recomputed when the mood, the seed, the set of songs or the known moods change.
 */
class HomeFeed(
    private val loadEvents: suspend () -> List<PlayEvent>,
    private val moment: () -> ListeningMoment
) {
    private data class Key(val mood: Mood?, val seed: Long, val songMoods: Map<Long, String?>)

    private var key: Key? = null
    private var sections: List<HomeSection> = emptyList()

    /** Returns the same list instance when nothing visible changed. */
    suspend fun update(songs: List<Song>, mood: Mood?, seed: Long): List<HomeSection> {
        // Songs are analyzed one by one; their moods count once all are done, so Home changes once and not per song.
        val analyzing = songs.any { it.analyzedAt == null }
        val newKey = Key(mood, seed, songs.associate { it.id to it.moods.takeIf { _ -> !analyzing || it.moodsEditedByUser } })
        if (newKey != key) {
            val events = loadEvents()
            val now = moment()
            val mix = if (mood == null) Recommender.momentMix(songs, events, now, seed) else null
            sections = listOfNotNull(mix) + Recommender.home(songs, events, now, mood, seed)
            key = newKey
            return sections
        }
        val byId = songs.associateBy { it.id }
        val updated = sections.map { section ->
            val fresh = section.songs.map { old -> byId[old.id]?.takeUnless { looksSame(it, old) } ?: old }
            if (fresh == section.songs) section else section.copy(songs = fresh)
        }
        if (updated != sections) sections = updated
        return sections
    }

    private fun looksSame(a: Song, b: Song) =
        a.title == b.title && a.artist == b.artist && a.artwork == b.artwork && a.isFavorite == b.isFavorite &&
            a.moods == b.moods && a.filePath == b.filePath && a.durationMs == b.durationMs
}

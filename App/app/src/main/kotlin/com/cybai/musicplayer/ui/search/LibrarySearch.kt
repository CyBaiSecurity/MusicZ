package com.cybai.musicplayer.ui.search

import com.cybai.musicplayer.data.Artist
import com.cybai.musicplayer.data.LibraryIndex
import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import com.cybai.musicplayer.mood.moodSet
import java.text.Normalizer
import java.util.Locale

data class SearchResults(
    val query: String,
    val songs: List<Song>,
    val artists: List<Artist>,
    val playlists: List<Playlist>
) {
    val isEmpty: Boolean get() = songs.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}

/**
 * Finds songs, artists and playlists. Every typed word has to match somewhere; case, accents and punctuation do not matter.
 * Building it reads the whole library, so do that off the main thread and reuse it for each search.
 */
class LibrarySearch(val songs: List<Song>, playlists: List<Playlist>) {
    val artists: List<Artist> = LibraryIndex.artists(songs)

    /** Only moods that have songs. */
    val moods: Map<Mood, List<Song>> =
        songs.flatMap { song -> song.moodSet.map { it to song } }.groupBy({ it.first }, { it.second }).toSortedMap()

    private val songEntries = songs.map { Entry(it, it.title, it.artist, it.album) }
    private val artistEntries = artists.map { Entry(it, it.name) }
    private val playlistEntries = playlists.map { Entry(it, it.name) }

    fun search(query: String): SearchResults {
        val typed = Phrase(query)
        return SearchResults(
            query.trim(),
            songEntries.matching(typed, compareBy({ -it.playCount }, { it.title.lowercase() })),
            artistEntries.matching(typed, compareBy({ -it.songs.size }, { it.name.lowercase() })),
            playlistEntries.matching(typed, compareBy { it.name.lowercase() })
        )
    }

    private fun <T> List<Entry<T>>.matching(typed: Phrase, ties: Comparator<T>): List<T> =
        mapNotNull { entry -> entry.rank(typed)?.let { it to entry.item } }
            .sortedWith(compareBy<Pair<Int, T>> { it.first }.thenBy(ties) { it.second })
            .map { it.second }

    private class Entry<T>(val item: T, title: String, vararg details: String?) {
        private val title = Phrase(title)
        private val texts = listOfNotNull(title, *details)
        private val forms = (listOf(this.title) + details.filterNotNull().map(::Phrase)).flatMap { it.forms }.distinct()

        /** Lower is better; null does not match. */
        fun rank(typed: Phrase): Int? {
            if (typed.words.isEmpty()) return rankSymbols(typed.raw)
            val worst = typed.words.maxOf { matchWord(it) ?: return null }
            return if (title.startsWith(typed)) TITLE_PREFIX else worst
        }

        /** "ac/dc" is found as "acdc", or as "ac" and "dc". */
        private fun matchWord(word: Word): Int? {
            matchForm(word.joined)?.let { return it }
            return if (word.parts.size > 1) word.parts.maxOf { matchForm(it) ?: return null } else null
        }

        private fun matchForm(typed: String): Int? = when {
            forms.any { it.startsWith(typed) } -> WORD_PREFIX
            forms.any { it.contains(typed) } -> CONTAINS
            else -> null
        }

        /** For names such as "!!!" that have nothing but symbols. */
        private fun rankSymbols(typed: String): Int? = when {
            typed.isEmpty() -> null
            texts.first().startsWith(typed) -> TITLE_PREFIX
            texts.any { it.contains(typed) } -> CONTAINS
            else -> null
        }
    }

    /** One word as written between spaces: "AC/DC" has the parts "ac" and "dc", joined "acdc". */
    private class Word(val parts: List<String>) {
        val joined = parts.joinToString("")
    }

    private class Phrase(text: String) {
        val raw = text.trim()
        val words = marks.replace(Normalizer.normalize(text, Normalizer.Form.NFKD), "").lowercase(Locale.ROOT)
            .split(spaces)
            .map { word -> Word(word.split(symbols).filter { it.isNotEmpty() }) }
            .filter { it.parts.isNotEmpty() }
        val forms = words.flatMap { it.parts + it.joined }
        private val joined = words.joinToString(" ") { it.joined }
        private val apart = words.joinToString(" ") { it.parts.joinToString(" ") }

        fun startsWith(other: Phrase) = joined.startsWith(other.joined) || apart.startsWith(other.apart)
    }

    private companion object {
        const val TITLE_PREFIX = 0
        const val WORD_PREFIX = 1
        const val CONTAINS = 2
        val marks = Regex("""\p{M}+""")
        val spaces = Regex("""\s+""")
        val symbols = Regex("""[^\p{L}\p{N}]+""")
    }
}

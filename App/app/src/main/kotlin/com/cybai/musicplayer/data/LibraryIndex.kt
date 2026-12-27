package com.cybai.musicplayer.data

import java.util.Locale

/** [key] stays the same however the name is written, so it is what routes and pins store. */
data class Artist(val key: String, val name: String, val songs: List<Song>)

data class Album(val key: String, val title: String, val artist: String?, val songs: List<Song>)

/** Groups the library into artists and albums. Everything is worked out from the songs; nothing is stored. */
object LibraryIndex {
    private val channelSuffix = Regex("""(\s+-\s+Topic|\s*VEVO)$""", RegexOption.IGNORE_CASE)
    private val guests = Regex("""\s*[(\[]?\s*\b(?:feat|ft|featuring)\b\.?\s.*$""", RegexOption.IGNORE_CASE)
    private val joiner = Regex("""\s*,\s*|\s+(?:&|x|and|with)\s+""", RegexOption.IGNORE_CASE)

    /** A name as it should be shown, without what video channels add to it. */
    fun artistName(raw: String): String =
        raw.trim().replace(channelSuffix, "").trim().ifEmpty { raw.trim() }

    /** Spaces and punctuation are ignored so "DaftPunkVEVO" matches "Daft Punk". Null when there is no real name. */
    fun artistKey(raw: String): String? {
        val name = artistName(raw).lowercase(Locale.ROOT)
        if (name.isEmpty() || name == "unknown artist" || name == "<unknown>") return null
        return name.filter { it.isLetterOrDigit() }.ifEmpty { name }
    }

    /** By name. A song made by several artists is listed under each of them. */
    fun artists(songs: List<Song>): List<Artist> {
        val credits = credits(songs)
        val names = HashMap<String, String>()
        val byArtist = LinkedHashMap<String, MutableList<Song>>()
        for (song in songs) for (name in credits[song.artist].orEmpty()) {
            val key = artistKey(name) ?: continue
            val known = names[key]
            // "Daft Punk" reads better than the "daftpunkVEVO" channel name.
            if (known == null || (' ' in name && ' ' !in known)) names[key] = name
            byArtist.getOrPut(key) { mutableListOf() }.let { if (it.lastOrNull() !== song) it += song }
        }
        return byArtist.map { (key, list) -> Artist(key, names.getValue(key), list) }.sortedBy { it.name.lowercase() }
    }

    /** By title. Songs are in album order. */
    fun albums(songs: List<Song>): List<Album> {
        val credits = credits(songs)
        return songs.mapNotNull { song ->
            val title = song.album?.trim()
            if (title.isNullOrEmpty() || title.equals("<unknown>", ignoreCase = true)) return@mapNotNull null
            val artist = credits[song.artist]?.firstOrNull()
            // "~" cannot be part of an artist key, so two albums never share a key by accident.
            Triple("${artist?.let(::artistKey).orEmpty()}~${title.lowercase(Locale.ROOT)}", artist, song)
        }.groupBy { it.first }.map { (key, entries) ->
            val inOrder = entries.map { it.third }
                .sortedWith(compareBy({ it.trackNumber ?: Int.MAX_VALUE }, { it.dateAdded }, { it.title.lowercase() }))
            Album(key, entries.first().third.album!!.trim(), entries.first().second, inOrder)
        }.sortedBy { it.title.lowercase() }
    }

    /**
     * The artists behind each stated name. "A, B" is only split when A or B also has songs alone,
     * because names such as "Earth, Wind & Fire" look the same.
     */
    private fun credits(songs: List<Song>): Map<String?, List<String>> {
        val stated = songs.mapNotNullTo(LinkedHashSet()) { it.artist }.filter { artistKey(it) != null }
        val main = stated.associateWith { raw -> artistName(raw).let { it.replace(guests, "").trim().ifEmpty { it } } }
        val alone = main.values.filter { !joiner.containsMatchIn(it) }.mapNotNullTo(HashSet(), ::artistKey)
        return main.mapValues { (_, name) ->
            val parts = name.split(joiner).map { it.trim() }.filter { artistKey(it) != null }
            if (parts.size > 1 && parts.any { artistKey(it) in alone }) parts else listOf(name)
        }
    }
}

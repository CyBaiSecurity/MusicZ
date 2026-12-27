package com.cybai.musicplayer.worker

/** Title and artist as they should be shown, worked out from what the source page says. */
data class SongDetails(val title: String, val artist: String?) {
    companion object {
        private val separator = Regex("""\s+[-–—]\s+""")
        private val topicSuffix = Regex("""\s+-\s+Topic$""", RegexOption.IGNORE_CASE)
        private val vevoSuffix = Regex("""\s*VEVO$""", RegexOption.IGNORE_CASE)

        /** The part after a dash is sometimes only a note about the upload, not a title. */
        private val uploadNote = Regex(
            """(?:official|lyrics?|music|audio|video|visuali[sz]er|live|remaster(?:ed)?|hd|hq|4k|\d{4}|\s|[()\[\]])+""",
            RegexOption.IGNORE_CASE
        )

        fun from(rawTitle: String, artist: String?, channel: String?): SongDetails {
            val title = rawTitle.replace(Regex("""\s+"""), " ").trim()
            val knownArtist = artist?.replace(topicSuffix, "")?.trim()?.ifEmpty { null }
            val isTopic = channel != null && topicSuffix.containsMatchIn(channel)
            val channelName = channel?.replace(topicSuffix, "")?.replace(vevoSuffix, "")?.trim()?.ifEmpty { null }
            val name = knownArtist ?: channelName

            val parts = title.split(separator, limit = 2).map { it.trim() }
            if (parts.size < 2 || parts.any { it.isEmpty() } || uploadNote.matches(parts[1])) {
                return SongDetails(title, name)
            }
            val (left, right) = parts
            return when {
                name != null && sameName(left, name) -> SongDetails(right, knownArtist ?: left)
                name != null && sameName(right, name) -> SongDetails(left, knownArtist ?: right)
                // A stated artist, or an auto-generated artist channel, beats a guess from the title.
                knownArtist != null || isTopic -> SongDetails(title, name)
                else -> SongDetails(right, left)
            }
        }

        /** Also true for "Artist feat. Guest" against "Artist", and "RickAstley" against "Rick Astley". */
        private fun sameName(part: String, name: String): Boolean {
            val a = lettersOf(part)
            val b = lettersOf(name)
            if (a.isEmpty() || b.isEmpty()) return false
            return a == b || firstName(part) == firstName(name)
        }

        private fun firstName(value: String) =
            lettersOf(value.split(Regex("""\s*(?:,|&|\bfeat\b|\bft\b|\sx\s)\s*""", RegexOption.IGNORE_CASE)).first())
                .ifEmpty { lettersOf(value) }

        private fun lettersOf(value: String) = value.lowercase().filter { it.isLetterOrDigit() }
    }
}

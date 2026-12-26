package com.cybai.musicplayer.playback

/** Which songs autoplay may bring back once the library has nothing new left. */
object AutoplayRepeats {
    private const val MOST_RECENT = 20

    /**
     * Songs still too fresh to hear again: the current one and those just before it, half of the library at most.
     * [played] is newest first and starts with the current song.
     */
    fun tooRecent(played: List<Long>, librarySize: Int): Set<Long> =
        played.distinct().take(((librarySize + 1) / 2).coerceIn(1, MOST_RECENT)).toSet()
}

package com.cybai.musicplayer.playback

/** Which songs autoplay must not add to the end of the queue. */
object AutoplayExclusions {
    private const val MOST_RECENT = 20

    /** Songs started since the player opened, the current one and those still to come. Songs passed over may be added. */
    fun heardOrComing(queue: List<Long?>, current: Int, heard: Collection<Long>): Set<Long> =
        heard.toSet() + queue.drop(current).filterNotNull()

    /**
     * For when the library has nothing new left: the current song and the ones heard just before it, half of the
     * library at most. [heard] is oldest first.
     */
    fun tooRecent(current: Long?, heard: Collection<Long>, librarySize: Int): Set<Long> =
        (listOfNotNull(current) + heard.reversed()).distinct()
            .take(((librarySize + 1) / 2).coerceIn(1, MOST_RECENT)).toSet()
}

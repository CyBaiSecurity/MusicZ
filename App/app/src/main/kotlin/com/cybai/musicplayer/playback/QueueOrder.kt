package com.cybai.musicplayer.playback

/** Queue orders, as lists of indices into the queue as it is now. */
object QueueOrder {
    fun shuffled(size: Int, current: Int): List<Int> =
        listOf(current) + (0 until size).filter { it != current }.shuffled()

    /**
     * Puts the queue back in [original] order. Songs the user chose to play next stay next;
     * anything else added while shuffled goes to the end.
     */
    fun restored(ids: List<Long?>, autoplay: List<Boolean>, current: Int, original: List<Long?>): List<Int> {
        val rank = original.withIndex().filter { it.value != null }.associate { it.value to it.index }
        fun known(i: Int) = ids[i] in rank

        val order = ids.indices.filter(::known).sortedBy { rank[ids[it]] }.toMutableList()
        val playingNow = buildList {
            if (!known(current) && !autoplay[current]) add(current)
            if (known(current) || isNotEmpty()) {
                addAll((current + 1 until ids.size).takeWhile { !known(it) && !autoplay[it] })
            }
        }
        val anchor = (current downTo 0).firstOrNull(::known)
        order.addAll(if (anchor == null) 0 else order.indexOf(anchor) + 1, playingNow)
        return order + ids.indices.filter { !known(it) && it !in playingNow }
    }
}

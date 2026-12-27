package com.cybai.musicplayer.ui.player

/** A queue position with an identity that survives reordering, since the same song can be queued twice. */
internal data class QueueEntry(val key: Long, val mediaId: String)

/** Rebuilds the entries for [mediaIds], keeping the keys of songs that are still there. */
internal fun reconcileQueue(old: List<QueueEntry>, mediaIds: List<String>, newKey: () -> Long): List<QueueEntry> {
    val reusable = old.groupByTo(HashMap(), { it.mediaId }, { it.key })
    return mediaIds.map { id -> QueueEntry(reusable[id]?.removeFirstOrNull() ?: newKey(), id) }
}

internal fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

/**
 * Where [mediaId] plays in the queue. The reported index and the song arrive as separate updates, so
 * when they disagree the closest matching position wins. -1 if the song is not queued.
 */
internal fun currentQueueIndex(mediaIds: List<String>, reportedIndex: Int, mediaId: String): Int {
    if (mediaIds.getOrNull(reportedIndex) == mediaId) return reportedIndex
    return mediaIds.indices.filter { mediaIds[it] == mediaId }.minByOrNull { kotlin.math.abs(it - reportedIndex) } ?: -1
}

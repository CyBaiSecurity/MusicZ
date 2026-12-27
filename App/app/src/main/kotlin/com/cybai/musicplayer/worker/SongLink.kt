package com.cybai.musicplayer.worker

import com.cybai.musicplayer.data.Song
import java.net.URI

/**
 * Finds song links in pasted text. The same YouTube video has many addresses (short links, share
 * parameters, playlist parameters), so they are all rewritten to one form to spot saved songs.
 */
object SongLink {
    private val link = Regex("""https?://\S+|(?:(?:www|m|music)\.)?(?:youtube\.com|youtu\.be)/\S+""", RegexOption.IGNORE_CASE)
    private val videoId = Regex("""[\w-]{11}""")
    private val idFolders = setOf("shorts", "live", "embed", "v")

    /** The first usable link in [text] in its standard form, or null. */
    fun find(text: String): String? {
        val raw = link.find(text)?.value?.trimEnd('.', ',', ')', '>', '"', '\'') ?: return null
        val url = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
        val uri = parse(url) ?: return null
        return youTubeId(uri)?.let { "https://www.youtube.com/watch?v=$it" } ?: url
    }

    /** False for YouTube playlist, channel and search pages. */
    fun isSingleSong(url: String): Boolean {
        val uri = parse(url) ?: return false
        return !isYouTube(uri) || youTubeId(uri) != null
    }

    /**
     * What yt-dlp names the file. Other sites may use the same id for different songs, such as "01" for every
     * "01.mp3", so those also get a short mark made from the link.
     */
    fun fileNameTemplate(url: String): String {
        val mark = if (parse(url)?.let(::youTubeId) != null) "" else "-" + Integer.toHexString((find(url) ?: url).hashCode())
        return "%(title).150B [%(id).60B$mark].%(ext)s"
    }

    fun findSaved(url: String, songs: List<Song>): Song? {
        val wanted = find(url) ?: url
        return songs.find { it.sourceUrl == wanted || find(it.sourceUrl) == wanted }
    }

    private fun parse(url: String): URI? =
        runCatching { URI(url) }.getOrNull()?.takeIf { it.host?.contains('.') == true }

    private fun isYouTube(uri: URI): Boolean {
        val host = uri.host.lowercase()
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
    }

    private fun youTubeId(uri: URI): String? {
        if (!isYouTube(uri)) return null
        val path = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val candidate = when {
            uri.host.equals("youtu.be", ignoreCase = true) -> path.firstOrNull()
            path.firstOrNull() in idFolders -> path.getOrNull(1)
            else -> uri.rawQuery.orEmpty().split('&').find { it.startsWith("v=") }?.removePrefix("v=")
        }
        return candidate?.takeIf { videoId.matches(it) }
    }
}

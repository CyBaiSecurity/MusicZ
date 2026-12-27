package com.cybai.musicplayer.worker

/** Has yt-dlp put tags and the cover into the audio file itself. [Id3Names] then writes the names as MusicZ shows them. */
object Embedding {
    private val tags = listOf(
        "--embed-metadata" to null,
        "--no-embed-chapters" to null,
        // The year of the song; without it yt-dlp takes the day of the upload.
        "--parse-metadata" to """%(release_year|)s:^(?P<meta_date>\d{4})$"""
    )

    private val cover = listOf(
        "--embed-thumbnail" to null,
        // A picture that is a JPEG already would be skipped, and so not be cropped.
        "--convert-thumbnails" to "jpg>png/jpg",
        // Video pictures are wide, with a square album cover in the middle.
        "--postprocessor-args" to """ThumbnailsConvertor+ffmpeg_o:-vf "crop='min(iw,ih)':'min(iw,ih)'""""
    )

    /** yt-dlp options to try in turn: an odd cover or tag must never cost the song. */
    val attempts: List<List<Pair<String, String?>>> = listOf(tags + cover, tags, emptyList())

    /** True when the song arrived but working on the file failed, so the next of [attempts] may do it. */
    fun mayHaveFailed(error: String) = Regex("(pre|post)processing|thumbnail", RegexOption.IGNORE_CASE).containsMatchIn(error)
}

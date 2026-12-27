package com.cybai.musicplayer.data

import java.io.File
import java.io.IOException
import java.io.InputStream

/** Audio files in the app's music folder. */
object SongFiles {
    private val EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")

    enum class Copied { ADDED, ALREADY_THERE, FAILED }

    fun hasSongName(name: String) = name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    fun isSong(file: File) = file.isFile && hasSongName(file.name)

    /** Copies a song into [folder]. A file only gets its real name once it is complete, so the scanner never sees half a song. */
    fun copyInto(folder: File, name: String, open: () -> InputStream?): Copied {
        val safeName = name.replace(Regex("""[/\\:*?"<>|\p{Cntrl}]"""), "_").trim().trimStart('.')
        if (!hasSongName(safeName)) return Copied.FAILED
        val part = try {
            File.createTempFile("import", ".part", folder)
        } catch (e: IOException) {
            return Copied.FAILED
        }
        try {
            val input = open() ?: return Copied.FAILED
            input.use { from -> part.outputStream().use { from.copyTo(it) } }
            if (part.length() == 0L) return Copied.FAILED
            val target = generateSequence(1) { it + 1 }
                .map { if (it == 1) File(folder, safeName) else File(folder, "${File(safeName).nameWithoutExtension} ($it).${File(safeName).extension}") }
                .first { !it.exists() || sameContent(it, part) }
            if (target.exists()) return Copied.ALREADY_THERE
            return if (part.renameTo(target)) Copied.ADDED else Copied.FAILED
        } catch (e: IOException) {
            return Copied.FAILED
        } catch (e: SecurityException) {
            return Copied.FAILED
        } finally {
            part.delete()
        }
    }

    private fun sameContent(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        a.inputStream().buffered().use { x ->
            b.inputStream().buffered().use { y ->
                while (true) {
                    val byte = x.read()
                    if (byte != y.read()) return false
                    if (byte < 0) return true
                }
            }
        }
    }
}

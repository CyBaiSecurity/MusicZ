package com.cybai.musicplayer.worker

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Writes the names MusicZ shows into the ID3 tag of an .mp3, so other players show the same. yt-dlp can only write
 * what the page says, such as "Band - Song (Official Video)". The cover and everything else in the tag stay.
 */
object Id3Names {
    private const val HEADER = 10

    /** False, with the file untouched, when its tag is of a kind this does not know. */
    fun write(file: File, title: String, artist: String?, album: String?): Boolean {
        val names = mapOf("TIT2" to title, "TPE1" to artist, "TALB" to album).filterValues { !it.isNullOrBlank() }
        val part = File(file.path + ".part")
        try {
            RandomAccessFile(file, "r").use { input ->
                val header = ByteArray(HEADER)
                val hasTag = input.length() >= HEADER && input.read(header) == HEADER && String(header, 0, 3, Charsets.ISO_8859_1) == "ID3"
                val version = if (hasTag) header[3].toInt() else 3
                if (version !in 3..4 || (hasTag && header[5].toInt() != 0)) return false
                val oldSize = if (hasTag) sevenBit(header, 6) else 0
                if (HEADER + oldSize > input.length()) return false
                val old = ByteArray(oldSize).also { if (hasTag) input.readFully(it) }

                val frames = ByteArrayOutputStream()
                names.forEach { (id, text) -> frames.write(textFrame(id, text!!, version)) }
                var at = 0
                while (at + HEADER <= old.size && old[at].toInt() != 0) {
                    val size = if (version == 4) sevenBit(old, at + 4) else eightBit(old, at + 4)
                    val end = at + HEADER + size
                    if (size < 0 || end > old.size) return false
                    if (String(old, at, 4, Charsets.ISO_8859_1) !in names) frames.write(old, at, end - at)
                    at = end
                }

                part.outputStream().buffered().use { output ->
                    output.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), version.toByte(), 0, 0))
                    output.write(sevenBit(frames.size()))
                    frames.writeTo(output)
                    input.seek(if (hasTag) HEADER + oldSize.toLong() else 0L)
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            // In one step, so there is always a whole song under this name.
            return part.renameTo(file)
        } catch (e: IOException) {
            return false
        } finally {
            part.delete()
        }
    }

    private fun textFrame(id: String, text: String, version: Int): ByteArray {
        // 1 is UTF-16 with a byte order mark, which both versions of the tag know.
        val body = byteArrayOf(1) + text.toByteArray(Charsets.UTF_16)
        val size = if (version == 4) sevenBit(body.size) else ByteArray(4) { (body.size shr (24 - 8 * it)).toByte() }
        return id.toByteArray(Charsets.ISO_8859_1) + size + byteArrayOf(0, 0) + body
    }

    private fun sevenBit(value: Int) = ByteArray(4) { ((value shr (21 - 7 * it)) and 0x7f).toByte() }
    private fun sevenBit(bytes: ByteArray, at: Int) = (0..3).fold(0) { sum, i -> (sum shl 7) or (bytes[at + i].toInt() and 0x7f) }
    private fun eightBit(bytes: ByteArray, at: Int) = (0..3).fold(0) { sum, i -> (sum shl 8) or (bytes[at + i].toInt() and 0xff) }
}

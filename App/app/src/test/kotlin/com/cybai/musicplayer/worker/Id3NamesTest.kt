package com.cybai.musicplayer.worker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer

class Id3NamesTest {
    @get:Rule val folder = TemporaryFolder()
    private val audio = ByteArray(200_000) { (it * 31).toByte() }
    private val cover = ByteArray(1_000) { (it * 7).toByte() }

    private fun sevenBit(value: Int) = ByteArray(4) { ((value shr (21 - 7 * it)) and 0x7f).toByte() }
    private fun size(value: Int, version: Int) = if (version == 4) sevenBit(value) else ByteBuffer.allocate(4).putInt(value).array()
    private fun frame(id: String, body: ByteArray, version: Int) = id.toByteArray() + size(body.size, version) + ByteArray(2) + body
    private fun tag(version: Int, frames: ByteArray, flags: Int = 0) =
        "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, flags.toByte()) + sevenBit(frames.size) + frames

    private fun names(version: Int) =
        frame("TIT2", byteArrayOf(1) + "Kantá – 歌".toByteArray(Charsets.UTF_16), version) +
            frame("TPE1", byteArrayOf(1) + "Band".toByteArray(Charsets.UTF_16), version)

    @Test fun `replaces the names and keeps the cover and the sound`() {
        for (version in 3..4) {
            val file = folder.newFile()
            val picture = frame("APIC", cover, version)
            // Empty space at the end of a tag is common.
            file.writeBytes(tag(version, frame("TIT2", byteArrayOf(0) + "Band - raw".toByteArray(), version) + picture + ByteArray(50)) + audio)
            assertTrue(Id3Names.write(file, "Kantá – 歌", "Band", null))
            assertArrayEquals(tag(version, names(version) + picture) + audio, file.readBytes())
        }
        assertEquals(2, folder.root.list()!!.size)
    }

    @Test fun `adds a tag to a file without one`() {
        val file = folder.newFile().apply { writeBytes(audio) }
        assertTrue(Id3Names.write(file, "Kantá – 歌", "Band", ""))
        assertArrayEquals(tag(3, names(3)) + audio, file.readBytes())
    }

    @Test fun `leaves a file alone when its tag is unknown or damaged`() {
        val good = frame("TIT2", byteArrayOf(0, 65), 3)
        val damaged = good.copyOf().also { it[4] = 0x7f }
        for (bytes in listOf(tag(2, good) + audio, tag(3, good, flags = 0x40) + audio, tag(3, damaged) + audio, tag(3, good).dropLast(2).toByteArray())) {
            val file = folder.newFile().apply { writeBytes(bytes) }
            assertFalse(Id3Names.write(file, "Song", null, null))
            assertArrayEquals(bytes, file.readBytes())
        }
    }
}

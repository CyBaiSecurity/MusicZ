package com.cybai.musicplayer.data

import com.cybai.musicplayer.data.SongFiles.Copied
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class SongFilesTest {
    @get:Rule val temp = TemporaryFolder()

    private fun copy(name: String, text: String) = SongFiles.copyInto(temp.root, name) { text.byteInputStream() }
    private fun names() = temp.root.list()!!.sorted()

    @Test fun `the same song is kept once, another with its name gets its own file`() {
        assertEquals(Copied.ADDED, copy("a.mp3", "one"))
        assertEquals(Copied.ALREADY_THERE, copy("a.mp3", "one"))
        assertEquals(Copied.ADDED, copy("a.mp3", "two"))
        assertEquals(Copied.ALREADY_THERE, copy("a.mp3", "two"))
        assertEquals(listOf("a (2).mp3", "a.mp3"), names())
    }

    @Test fun `a broken or empty copy leaves nothing behind`() {
        val broken = object : InputStream() { override fun read(): Int = throw IOException() }
        assertEquals(Copied.FAILED, SongFiles.copyInto(temp.root, "a.mp3") { broken })
        assertEquals(Copied.FAILED, SongFiles.copyInto(temp.root, "a.mp3") { null })
        assertEquals(Copied.FAILED, copy("a.mp3", ""))
        assertEquals(Copied.FAILED, copy("notes.txt", "x"))
        assertTrue(names().isEmpty())
    }

    @Test fun `names cannot leave the folder`() {
        assertEquals(Copied.ADDED, copy("../../AC/DC: Live.mp3", "x"))
        assertEquals(1, names().size)
        assertFalse(File(temp.root.parentFile, "AC").exists())
    }
}

package com.cybai.musicplayer.playback

import android.app.Application
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.cybai.musicplayer.data.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RadioQueueTest {
    private val player: Player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()

    @After fun release() = player.release()

    private fun item(id: Long) = Song(id, "Song $id", "/$id.mp3", 200_000, "u", 0).toMediaItem()

    private fun startRadioFrom(index: Int): List<String> {
        player.setMediaItems((1L..4).map(::item), index, 90_000)
        val playing = player.currentMediaItem
        player.replaceQueueAroundCurrent(listOf(item(8), item(9)))
        assertEquals(playing, player.currentMediaItem)
        assertEquals(90_000, player.currentPosition)
        return List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
    }

    @Test fun `radio keeps the playing song at its position and replaces the rest`() {
        assertEquals(listOf("1", "8", "9"), startRadioFrom(0))
        assertEquals(listOf("3", "8", "9"), startRadioFrom(2))
        assertEquals(listOf("4", "8", "9"), startRadioFrom(3))
    }
}

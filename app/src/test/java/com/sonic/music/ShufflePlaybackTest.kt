package com.sonic.music

import android.app.Application
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.test.core.app.ApplicationProvider
import com.sonic.music.playback.ShuffleCycleHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShufflePlaybackTest {

    private fun item(id: Int): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(Uri.parse("content://media/external/audio/media/$id"))
        .build()

    @Test
    fun `shuffle cycle starts at the chosen song and visits every song once before stopping`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val player = ExoPlayer.Builder(app).build()
        try {
            val count = 7
            val start = 4
            val order = ShuffleCycleHelper.createOrder(count, first = start, random = Random(42))
            assertEquals(start, order.first())
            assertEquals((0 until count).toSet(), order.toSet())

            player.shuffleModeEnabled = true
            player.setMediaItems((0 until count).map { item(it) }, start, 0L)
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, 99L))
            player.prepare()

            assertEquals(start.toString(), player.currentMediaItem?.mediaId)

            val played = mutableListOf<String?>()
            played += player.currentMediaItem?.mediaId
            while (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                played += player.currentMediaItem?.mediaId
            }

            assertEquals(order.map { it.toString() }, played)
            assertEquals(count, played.toSet().size)
        } finally {
            player.release()
        }
    }

    @Test
    fun `next and previous follow shuffle order and wrap without repeats inside a cycle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val player = ExoPlayer.Builder(app).build()
        try {
            val count = 6
            val order = intArrayOf(3, 0, 5, 2, 1, 4)
            player.repeatMode = Player.REPEAT_MODE_ALL
            player.shuffleModeEnabled = true
            player.setMediaItems((0 until count).map { item(it) }, order.first(), 0L)
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, 7L))
            player.prepare()

            assertEquals("3", player.currentMediaItem?.mediaId)
            player.seekToNextMediaItem()
            assertEquals("0", player.currentMediaItem?.mediaId)
            player.seekToNextMediaItem()
            assertEquals("5", player.currentMediaItem?.mediaId)
            player.seekToPreviousMediaItem()
            assertEquals("0", player.currentMediaItem?.mediaId)
            player.seekToPreviousMediaItem()
            assertEquals("3", player.currentMediaItem?.mediaId)

            // Remaining forward steps complete the cycle without repeating a song.
            val cycle = mutableListOf<String?>()
            repeat(count) {
                cycle += player.currentMediaItem?.mediaId
                player.seekToNextMediaItem()
            }
            assertEquals(count, cycle.toSet().size)
            assertEquals(order.map { it.toString() }.toSet(), cycle.toSet())
            // After a full cycle, playback wraps back to the first item of the shuffle order.
            assertEquals(order.first().toString(), player.currentMediaItem?.mediaId)
        } finally {
            player.release()
        }
    }

    @Test
    fun `next at the end of a cycle restarts from the first shuffle item not raw index zero`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val player = ExoPlayer.Builder(app).build()
        try {
            val count = 5
            val order = intArrayOf(3, 1, 4, 0, 2)
            player.shuffleModeEnabled = true
            player.setMediaItems((0 until count).map { item(it) }, order.first(), 0L)
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, 11L))
            player.prepare()

            // Advance to the last item of the shuffle cycle (repeat mode is OFF).
            while (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            }
            assertEquals("2", player.currentMediaItem?.mediaId)
            assertFalse(player.hasNextMediaItem())

            val restart = ShuffleCycleHelper.restartIndex(
                timeline = player.currentTimeline,
                shuffleEnabled = true
            )
            assertEquals(order.first(), restart)
            player.seekToDefaultPosition(restart)
            assertEquals(order.first().toString(), player.currentMediaItem?.mediaId)

            // Sequential next steps from the restart still cover every song once.
            val played = mutableListOf<String?>()
            played += player.currentMediaItem?.mediaId
            while (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                played += player.currentMediaItem?.mediaId
            }
            assertEquals(order.map { it.toString() }, played)

            // With shuffle off, the restart index stays raw queue index zero.
            player.shuffleModeEnabled = false
            assertEquals(0, ShuffleCycleHelper.restartIndex(player.currentTimeline, false))
        } finally {
            player.release()
        }
    }

    @Test
    fun `a fresh cycle never opens with the song that just played`() {
        repeat(200) { seed ->
            val last = 3
            val first = ShuffleCycleHelper.pickFirst(6, avoid = last, random = Random(seed))
            assertTrue(first in 0 until 6)
            assertNotEquals(last, first)
            val order = ShuffleCycleHelper.createOrder(6, first = first, random = Random(seed))
            assertEquals((0 until 6).toSet(), order.toSet())
            assertEquals(first, order.first())
        }
        assertEquals(0, ShuffleCycleHelper.pickFirst(1, avoid = 0))
        assertEquals(0, ShuffleCycleHelper.pickFirst(0, avoid = 0))
        assertTrue(ShuffleCycleHelper.pickFirst(4) in 0 until 4)
    }

    @Test
    fun `shuffle cycle helper validates permutations and builds bundles`() {
        val order = ShuffleCycleHelper.createOrder(5, first = 2, random = Random(4))
        assertEquals(5, order.size)
        assertEquals(2, order.first())
        assertEquals((0 until 5).toSet(), order.toSet())
        assertTrue(ShuffleCycleHelper.isValidOrder(order, 5))
        assertFalse(ShuffleCycleHelper.isValidOrder(null, 5))
        assertFalse(ShuffleCycleHelper.isValidOrder(intArrayOf(0, 1, 1, 2, 3), 5))
        assertFalse(ShuffleCycleHelper.isValidOrder(intArrayOf(0, 1, 2, 3, 5), 5))
        assertFalse(ShuffleCycleHelper.isValidOrder(intArrayOf(0, 1, 2, 3), 5))
        assertFalse(ShuffleCycleHelper.isValidOrder(order, 0))

        val bundle = ShuffleCycleHelper.orderBundle(order, seed = 1234L)
        assertEquals(order.toList(), bundle.getIntArray(ShuffleCycleHelper.ARG_SHUFFLE_ORDER)?.toList())
        assertEquals(1234L, bundle.getLong(ShuffleCycleHelper.ARG_SHUFFLE_SEED))
    }
}

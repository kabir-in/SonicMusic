package com.sonic.music.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

@UnstableApi
object PlayNextQueueHelper {

    fun computeInsertIndex(
        currentIndex: Int,
        mediaItemCount: Int,
        pendingPlayNextCount: Int
    ): Int {
        if (mediaItemCount <= 0) return 0
        val safeCurrent = if (currentIndex in 0 until mediaItemCount) currentIndex else 0
        return (safeCurrent + 1 + pendingPlayNextCount.coerceAtLeast(0))
            .coerceIn(0, mediaItemCount)
    }

    fun extractPlaybackOrder(
        timeline: Timeline,
        shuffleEnabled: Boolean
    ): List<Int> {
        if (timeline.isEmpty) return emptyList()
        val order = mutableListOf<Int>()
        val visited = HashSet<Int>(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(shuffleEnabled)
        while (index != C.INDEX_UNSET && visited.add(index)) {
            order.add(index)
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffleEnabled)
        }
        return order
    }

    fun buildPlayNextShuffleOrder(
        previousOrder: List<Int>,
        currentIndex: Int,
        insertIndex: Int,
        pendingPlayNextCount: Int
    ): IntArray {
        val shifted = previousOrder.map { idx ->
            if (idx >= insertIndex) idx + 1 else idx
        }.toMutableList()

        val currentPos = shifted.indexOf(currentIndex)
        if (currentPos >= 0) {
            val targetPos = (currentPos + 1 + pendingPlayNextCount.coerceAtLeast(0))
                .coerceIn(0, shifted.size)
            shifted.add(targetPos, insertIndex)
        } else {
            shifted.add(insertIndex.coerceIn(0, shifted.size), insertIndex)
        }
        return shifted.toIntArray()
    }

    fun insertForPlayNext(
        player: Player,
        mediaItem: MediaItem,
        pendingPlayNextCount: Int
    ): Int {
        val count = player.mediaItemCount
        if (count == 0) {
            player.setMediaItems(listOf(mediaItem), 0, 0L)
            player.prepare()
            player.play()
            return 0
        }

        val currentIdx = player.currentMediaItemIndex.takeIf { it in 0 until count } ?: 0
        val insertIdx = computeInsertIndex(currentIdx, count, pendingPlayNextCount)
        val wasEnded = player.playbackState == Player.STATE_ENDED

        val preInsertShuffleOrder = if (player.shuffleModeEnabled) {
            extractPlaybackOrder(player.currentTimeline, shuffleEnabled = true)
        } else {
            emptyList()
        }

        player.addMediaItem(insertIdx, mediaItem)

        if (player.shuffleModeEnabled && player is ExoPlayer && preInsertShuffleOrder.isNotEmpty()) {
            val updatedOrder = buildPlayNextShuffleOrder(
                previousOrder = preInsertShuffleOrder,
                currentIndex = currentIdx,
                insertIndex = insertIdx,
                pendingPlayNextCount = pendingPlayNextCount
            )
            player.setShuffleOrder(
                ShuffleOrder.DefaultShuffleOrder(updatedOrder, System.nanoTime())
            )
        }

        if (wasEnded) {
            val wasPlayWhenReady = player.playWhenReady
            player.seekToDefaultPosition(insertIdx)
            player.prepare()
            if (wasPlayWhenReady) {
                player.play()
            }
        }

        return insertIdx
    }
}

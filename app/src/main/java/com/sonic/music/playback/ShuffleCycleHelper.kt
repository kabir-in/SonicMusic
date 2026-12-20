package com.sonic.music.playback

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Timeline
import com.sonic.music.ShuffleQueue
import kotlin.random.Random

/**
 * Helpers for applying fresh, non-repeating shuffle cycles to a Media3 player.
 */
object ShuffleCycleHelper {
    const val ARG_SHUFFLE_ORDER = "shuffle_order"
    const val ARG_SHUFFLE_SEED = "shuffle_seed"

    /** Builds a complete shuffle cycle, placing [first] at the head when it is valid. */
    fun createOrder(
        count: Int,
        first: Int? = null,
        random: Random = Random.Default
    ): IntArray = ShuffleQueue(random).apply { start(count, first) }.order().toIntArray()

    /**
     * A random first song for a fresh cycle that is never [avoid] (the song that just played) when there is a
     * choice, so a new cycle cannot open with an immediate repeat.
     */
    fun pickFirst(count: Int, avoid: Int? = null, random: Random = Random.Default): Int {
        if (count <= 0) return 0
        val pool = (0 until count).filter { it != avoid }
        return (if (pool.isEmpty()) (0 until count).toList() else pool).random(random)
    }

    /** True when [order] is a permutation of every queue index exactly once. */
    fun isValidOrder(order: IntArray?, itemCount: Int): Boolean {
        if (order == null || itemCount <= 0 || order.size != itemCount) return false
        val seen = BooleanArray(itemCount)
        for (index in order) {
            if (index !in 0 until itemCount || seen[index]) return false
            seen[index] = true
        }
        return true
    }

    fun orderBundle(order: IntArray, seed: Long = System.nanoTime()): Bundle = Bundle().apply {
        putIntArray(ARG_SHUFFLE_ORDER, order)
        putLong(ARG_SHUFFLE_SEED, seed)
    }

    /**
     * Index to restart from when Next is pressed at the end of a cycle with repeat off.
     * In shuffle mode this is the first item of the shuffle order, not raw queue index 0.
     */
    fun restartIndex(timeline: Timeline, shuffleEnabled: Boolean): Int {
        if (timeline.isEmpty) return 0
        val first = timeline.getFirstWindowIndex(shuffleEnabled)
        return if (first != C.INDEX_UNSET) first else 0
    }
}

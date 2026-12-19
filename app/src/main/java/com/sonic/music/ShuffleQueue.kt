package com.sonic.music

import kotlin.random.Random

/**
 * Builds non-repeating shuffle cycles for the player queue.
 *
 * Every cycle contains each library index exactly once, so a song never
 * repeats before the whole library has played. When a cycle finishes a new
 * one is shuffled and it never starts with the song that just finished.
 */
class ShuffleQueue(private val random: Random = Random.Default) {
    private var cycle: List<Int> = emptyList()
    private var position: Int = -1

    val size: Int get() = cycle.size

    fun order(): List<Int> = cycle

    fun current(): Int? = cycle.getOrNull(position)

    /** Starts a fresh cycle. [first] (when valid) leads, everything else is shuffled. */
    fun start(count: Int, first: Int? = null) {
        require(count >= 0) { "count must not be negative" }
        val rest = (0 until count).filter { it != first }.shuffled(random).toMutableList()
        cycle = if (first != null && first in 0 until count) listOf(first) + rest else rest
        position = if (cycle.isEmpty()) -1 else 0
    }

    fun reset() {
        cycle = emptyList()
        position = -1
    }

    /** Returns the next song, wrapping into a freshly shuffled cycle. Null only when empty. */
    fun next(): Int? {
        if (cycle.isEmpty()) return null
        if (position < cycle.lastIndex) {
            position++
            return cycle[position]
        }
        val last = cycle.last()
        start(cycle.size)
        if (cycle.size > 1 && cycle.first() == last) {
            val swap = 1 + random.nextInt(cycle.size - 1)
            cycle = cycle.toMutableList().also {
                it[0] = it[swap]
                it[swap] = last
            }
        }
        position = 0
        return cycle[position]
    }

    /** Returns the song played before the current one. Null at the very start. */
    fun previous(): Int? {
        if (position <= 0) return null
        position--
        return cycle[position]
    }
}

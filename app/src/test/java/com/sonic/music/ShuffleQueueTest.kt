package com.sonic.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShuffleQueueTest {
    @Test
    fun `start builds a permutation of the library`() {
        val queue = ShuffleQueue(Random(7))
        queue.start(12)
        assertEquals((0 until 12).toSet(), queue.order().toSet())
        assertEquals(12, queue.order().size)
    }

    @Test
    fun `start with a first song keeps it at the front`() {
        val queue = ShuffleQueue(Random(3))
        queue.start(8, first = 5)
        assertEquals(5, queue.order().first())
        assertEquals((0 until 8).toSet(), queue.order().toSet())
    }

    @Test
    fun `next plays every song once before repeating`() {
        val queue = ShuffleQueue(Random(11))
        queue.start(6)
        val played = mutableListOf(queue.current()!!)
        repeat(5) { played += queue.next()!! }
        assertEquals((0 until 6).toSet(), played.toSet())
        assertEquals(6, played.size)
    }

    @Test
    fun `a new cycle never starts with the song that just finished`() {
        val queue = ShuffleQueue(Random(21))
        queue.start(6)
        var previous = queue.current()!!
        repeat(60) {
            val next = queue.next()!!
            assertNotEquals(previous, next)
            previous = next
        }
    }

    @Test
    fun `every cycle contains all songs`() {
        val queue = ShuffleQueue(Random(5))
        queue.start(7)
        repeat(10) {
            val played = mutableListOf(queue.current()!!)
            repeat(6) { played += queue.next()!! }
            assertEquals(7, played.size)
            assertEquals((0 until 7).toSet(), played.toSet())
            queue.next() // step into the next cycle
        }
    }

    @Test
    fun `previous walks back through the played order`() {
        val queue = ShuffleQueue(Random(9))
        queue.start(9)
        val first = queue.current()!!
        val second = queue.next()!!
        val third = queue.next()!!
        assertEquals(second, queue.previous())
        assertEquals(first, queue.previous())
        assertNull(queue.previous())
        assertEquals(second, queue.next())
        assertEquals(third, queue.next())
    }

    @Test
    fun `empty library has nothing to play`() {
        val queue = ShuffleQueue(Random(1))
        queue.start(0)
        assertNull(queue.current())
        assertNull(queue.next())
        assertNull(queue.previous())
    }

    @Test
    fun `single song library keeps playing that song`() {
        val queue = ShuffleQueue(Random(1))
        queue.start(1)
        assertEquals(0, queue.current())
        assertEquals(0, queue.next())
        assertEquals(0, queue.next())
    }

    @Test
    fun `same seed produces the same order`() {
        val a = ShuffleQueue(Random(42)).apply { start(10) }
        val b = ShuffleQueue(Random(42)).apply { start(10) }
        assertEquals(a.order(), b.order())
        assertTrue(a.order().size == 10)
    }
}

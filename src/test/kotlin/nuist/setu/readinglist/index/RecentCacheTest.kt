package nuist.setu.readinglist.index

import nuist.setu.readinglist.domain.BookId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RecentCacheTest {

    private val first = BookId("book-1")
    private val second = BookId("book-2")
    private val third = BookId("book-3")

    @Test
    fun `the most recently touched book comes first`() {
        val cache = RecentCache(3)

        cache.touch(first)
        cache.touch(second)

        assertEquals(listOf(second, first), cache.mostRecent())
    }

    @Test
    fun `touching a book again moves it to the front`() {
        val cache = RecentCache(3)
        cache.touch(first)
        cache.touch(second)

        cache.touch(first)

        assertEquals(listOf(first, second), cache.mostRecent())
    }

    @Test
    fun `the oldest entry is evicted at capacity`() {
        val cache = RecentCache(2)
        cache.touch(first)
        cache.touch(second)
        cache.touch(third)

        assertEquals(listOf(third, second), cache.mostRecent())
        assertEquals(2, cache.size)
    }

    @Test
    fun `mostRecent honours a smaller limit`() {
        val cache = RecentCache(5)
        cache.touch(first)
        cache.touch(second)

        assertEquals(listOf(second), cache.mostRecent(1))
        assertTrue(cache.mostRecent(0).isEmpty())
    }

    @Test
    fun `evict removes one entry and clear removes all`() {
        val cache = RecentCache(5)
        cache.touch(first)
        cache.touch(second)

        cache.evict(first)
        assertEquals(listOf(second), cache.mostRecent())

        cache.clear()
        assertEquals(0, cache.size)
        assertTrue(cache.mostRecent().isEmpty())
    }

    @Test
    fun `a non-positive capacity is rejected`() {
        assertFailsWith<IllegalArgumentException> { RecentCache(0) }
    }
}

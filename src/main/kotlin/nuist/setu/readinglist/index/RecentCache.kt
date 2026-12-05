package nuist.setu.readinglist.index

import nuist.setu.readinglist.domain.BookId

/**
 * A bounded most-recently-used list of books.
 *
 * Purpose: `show` and `note` are almost always followed by a look at the same few books,
 * and `recent` answers "what was I working on" without touching the data file. An
 * access-ordered [LinkedHashMap] gives O(1) touch and eviction; a plain list would need a
 * scan on every touch.
 */
class RecentCache(private val capacity: Int = DEFAULT_CAPACITY) {

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private val order: MutableMap<BookId, Unit> =
        object : LinkedHashMap<BookId, Unit>(capacity, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<BookId, Unit>?): Boolean =
                size > capacity
        }

    val size: Int get() = order.size

    fun touch(id: BookId) {
        order[id] = Unit
    }

    fun evict(id: BookId) {
        order.remove(id)
    }

    fun clear() {
        order.clear()
    }

    /** Most recently touched first, capped at [limit]. */
    fun mostRecent(limit: Int = capacity): List<BookId> {
        if (limit <= 0) return emptyList()
        return order.keys.toList().asReversed().take(limit)
    }

    companion object {
        const val DEFAULT_CAPACITY = 10
        private const val LOAD_FACTOR = 0.75f
    }
}

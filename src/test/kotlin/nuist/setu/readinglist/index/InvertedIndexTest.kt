package nuist.setu.readinglist.index

import nuist.setu.readinglist.domain.BookId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TokenizerTest {

    @Test
    fun `splits on punctuation and lower-cases`() {
        assertEquals(
            listOf("clean", "code", "handbook"),
            Tokenizer.tokenize("Clean Code: A Handbook!"),
        )
    }

    @Test
    fun `drops tokens shorter than two characters`() {
        assertEquals(listOf("introduction", "to", "algorithms"), Tokenizer.tokenize("Introduction to Algorithms"))
    }

    @Test
    fun `handles non-latin scripts`() {
        assertTrue(Tokenizer.tokenize("算法导论").isNotEmpty())
    }

    @Test
    fun `returns an empty list for punctuation only`() {
        assertTrue(Tokenizer.tokenize("-- ?? --").isEmpty())
    }
}

class InvertedIndexTest {

    private val first = BookId("book-1")
    private val second = BookId("book-2")

    @Test
    fun `lookup finds the books that contain a term`() {
        val index = InvertedIndex()
        index.index(first, "Clean Code")
        index.index(second, "Clean Architecture")

        assertEquals(setOf(first, second), index.lookup("clean"))
        assertEquals(setOf(first), index.lookup("code"))
        assertTrue(index.lookup("unknown").isEmpty())
    }

    @Test
    fun `search intersects several terms`() {
        val index = InvertedIndex()
        index.index(first, "Clean Code")
        index.index(second, "Clean Architecture")

        assertEquals(setOf(first), index.search(listOf("clean", "code")))
        assertTrue(index.search(listOf("clean", "nothing")).isEmpty())
        assertTrue(index.search(emptyList()).isEmpty())
    }

    @Test
    fun `reindexing a book replaces its old postings`() {
        val index = InvertedIndex()
        index.index(first, "Clean Code")
        index.index(first, "Refactoring")

        assertTrue(index.lookup("clean").isEmpty())
        assertEquals(setOf(first), index.lookup("refactoring"))
        assertEquals(setOf("refactoring"), index.tokensFor(first))
    }

    @Test
    fun `removing a book drops only its postings`() {
        val index = InvertedIndex()
        index.index(first, "Clean Code")
        index.index(second, "Clean Architecture")

        index.unindex(first)

        assertEquals(setOf(second), index.lookup("clean"))
        assertTrue(index.tokensFor(first).isEmpty())
        assertEquals(2, index.size)
    }

    @Test
    fun `removing a book that was never indexed is harmless`() {
        val index = InvertedIndex()

        index.unindex(first)

        assertTrue(index.lookup("clean").isEmpty())
    }

    @Test
    fun `clear empties the index`() {
        val index = InvertedIndex()
        index.index(first, "Clean Code")

        index.clear()

        assertEquals(0, index.size)
        assertTrue(index.lookup("clean").isEmpty())
    }

    @Test
    fun `an index of punctuation only stores nothing`() {
        val index = InvertedIndex()
        index.index(first, "!!!")

        assertEquals(0, index.size)
        assertFalse(index.tokensFor(first).isNotEmpty())
    }
}

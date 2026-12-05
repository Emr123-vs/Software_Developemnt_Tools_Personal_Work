package nuist.setu.readinglist.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BookTest {

    @Test
    fun `a rating carries its stars and a printable form`() {
        val rating = Rating.of(3)

        assertEquals(3, rating.stars)
        assertEquals("3/5", rating.toString())
    }

    @Test
    fun `a rating below one star is rejected`() {
        assertFailsWith<AppException.Invalid> { Rating.of(0) }
    }

    @Test
    fun `a rating above five stars is rejected`() {
        val failure = assertFailsWith<AppException.Invalid> { Rating.of(6) }

        assertTrue(failure.message!!.contains("between 1 and 5"))
    }

    @Test
    fun `statuses parse from their tokens and ignore case`() {
        assertEquals(BookStatus.TO_READ, BookStatus.parse("to-read"))
        assertEquals(BookStatus.READING, BookStatus.parse(" READING "))
        assertEquals(BookStatus.FINISHED, BookStatus.parse("finished"))
        assertEquals(BookStatus.ABANDONED, BookStatus.parse("abandoned"))
    }

    @Test
    fun `an unknown status token is rejected with the list of tokens`() {
        val failure = assertFailsWith<AppException.Invalid> { BookStatus.parse("lost") }

        assertTrue(failure.message!!.contains("to-read"))
    }

    @Test
    fun `book ids reject blank values`() {
        assertFailsWith<AppException.Invalid> { BookId.parse("  ") }
    }

    @Test
    fun `book ids reject characters that would break a reference`() {
        assertFailsWith<AppException.Invalid> { BookId.parse("book 1") }
    }

    @Test
    fun `book ids accept letters digits and hyphens`() {
        assertEquals("book-42", BookId.parse("book-42").value)
    }

    @Test
    fun `a note must not be blank`() {
        assertFailsWith<IllegalArgumentException> {
            Note("   ", java.time.Instant.EPOCH)
        }
    }
}

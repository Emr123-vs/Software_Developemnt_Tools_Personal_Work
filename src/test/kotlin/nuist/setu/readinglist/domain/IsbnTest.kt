package nuist.setu.readinglist.domain

import nuist.setu.readinglist.testing.Fixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IsbnTest {

    @Test
    fun `parses a thirteen digit isbn and strips hyphens`() {
        val isbn = Isbn.parse("978-0-13-235088-4")

        assertEquals(Fixtures.CLEAN_CODE, isbn.digits)
        assertTrue(isbn.isIsbn13)
        assertEquals("978-0-13-235088-4", isbn.formatted())
    }

    @Test
    fun `parses a ten digit isbn`() {
        val isbn = Isbn.parse("0 13 235088 2")

        assertEquals(Fixtures.CLEAN_CODE_10, isbn.digits)
        assertFalse(isbn.isIsbn13)
    }

    @Test
    fun `accepts X as the check character of a ten digit isbn`() {
        val isbn = Isbn.parse("123456789X")

        assertEquals("123456789X", isbn.digits)
        assertTrue(isbn.toString().endsWith("X"))
    }

    @Test
    fun `rejects a thirteen digit isbn with a wrong check digit`() {
        val failure = assertFailsWith<AppException.Invalid> {
            Isbn.parse("9780132350885")
        }

        assertTrue(failure.message!!.contains("checksum"))
    }

    @Test
    fun `rejects a ten digit isbn with a wrong check digit`() {
        assertFailsWith<AppException.Invalid> {
            Isbn.parse("0132350881")
        }
    }

    @Test
    fun `rejects a length that is neither ten nor thirteen`() {
        val failure = assertFailsWith<AppException.Invalid> {
            Isbn.parse("97801323508")
        }

        assertTrue(failure.message!!.contains("expected 10 or 13"))
    }

    @Test
    fun `rejects letters in the body`() {
        assertFailsWith<AppException.Invalid> {
            Isbn.parse("97801323508A4")
        }
    }

    @Test
    fun `rejects an empty value`() {
        assertFailsWith<AppException.Invalid> {
            Isbn.parse("   ")
        }
    }

    @Test
    fun `rejects a thirteen digit code that is not a book`() {
        val failure = assertFailsWith<AppException.Invalid> {
            Isbn.parse("9771234567898")
        }

        assertTrue(failure.message!!.contains("978 or 979"))
    }

    @Test
    fun `rejects an invalid check character on a ten digit code`() {
        assertFailsWith<AppException.Invalid> {
            Isbn.parse("123456789Y")
        }
    }

    @Test
    fun `rejects an invalid check character on a thirteen digit code`() {
        assertFailsWith<AppException.Invalid> {
            Isbn.parse("978013235088X")
        }
    }
}

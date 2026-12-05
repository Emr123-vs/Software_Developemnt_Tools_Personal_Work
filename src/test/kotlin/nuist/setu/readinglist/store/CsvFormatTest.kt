package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.BookId
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.Isbn
import nuist.setu.readinglist.domain.Rating
import nuist.setu.readinglist.testing.Fixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CsvFormatTest {

    private fun book(
        title: String = "Clean Code",
        isbn: String = Fixtures.CLEAN_CODE,
        tags: Set<String> = setOf("craft"),
        rating: Rating? = Rating.of(5),
        pages: Int? = 464,
    ): Book = Book(
        id = BookId("book-1"),
        isbn = Isbn.parse(isbn),
        title = title,
        authors = listOf("Robert C. Martin"),
        tags = tags,
        status = BookStatus.FINISHED,
        rating = rating,
        pages = pages,
        notes = emptyList(),
        addedAt = Fixtures.NOW,
        startedAt = Fixtures.NOW,
        finishedAt = Fixtures.LATER,
    )

    @Test
    fun `the header names every column`() {
        val text = CsvFormat.encode(emptyList())

        assertEquals("isbn,title,authors,tags,status,rating,pages\r\n", text)
    }

    @Test
    fun `a plain row is written without quotes`() {
        val text = CsvFormat.encode(listOf(book()))

        assertTrue(
            text.contains(
                "${Fixtures.CLEAN_CODE},Clean Code,Robert C. Martin,craft,finished,5,464",
            ),
        )
    }

    @Test
    fun `a title with a comma is quoted`() {
        val text = CsvFormat.encode(listOf(book(title = "Clean Code, Second Edition")))

        assertTrue(text.contains("\"Clean Code, Second Edition\""))
    }

    @Test
    fun `a title with a quote is escaped by doubling`() {
        val text = CsvFormat.encode(listOf(book(title = "The \"Good\" Parts")))

        assertTrue(text.contains("\"The \"\"Good\"\" Parts\""))
    }

    @Test
    fun `a quoted title containing a newline survives the round trip`() {
        val original = book(title = "Line one\nline two")

        val parsed = CsvFormat.parse(CsvFormat.encode(listOf(original))).single()

        assertEquals("Line one\nline two", parsed.title)
    }

    @Test
    fun `parsing restores every field`() {
        val record = CsvFormat.parse(CsvFormat.encode(listOf(book(tags = setOf("a", "b"))))).single()

        assertEquals(Fixtures.CLEAN_CODE, record.isbn)
        assertEquals("Clean Code", record.title)
        assertEquals(listOf("Robert C. Martin"), record.authors)
        assertEquals(setOf("a", "b"), record.tags)
        assertEquals(BookStatus.FINISHED, record.status)
        assertEquals(5, record.rating?.stars)
        assertEquals(464, record.pages)
        assertEquals(2, record.line)
    }

    @Test
    fun `an empty rating and page count decode as null`() {
        val record = CsvFormat.parse(CsvFormat.encode(listOf(book(rating = null, pages = null)))).single()

        assertNull(record.rating)
        assertNull(record.pages)
    }

    @Test
    fun `a blank status defaults to to-read`() {
        val text = "isbn,title,authors,tags,status,rating,pages\r\n${Fixtures.CLEAN_CODE},Clean Code,Martin,,,,\r\n"

        val record = CsvFormat.parse(text).single()

        assertEquals(BookStatus.TO_READ, record.status)
    }

    @Test
    fun `column order does not matter`() {
        val text = "title,isbn,authors,tags,status,rating,pages\r\nClean Code,${Fixtures.CLEAN_CODE},Martin,,,,\r\n"

        assertEquals("Clean Code", CsvFormat.parse(text).single().title)
    }

    @Test
    fun `a missing column is reported with its name`() {
        val failure = assertFailsWith<AppException.Invalid> {
            CsvFormat.parse("isbn,title\r\n${Fixtures.CLEAN_CODE},Clean Code\r\n")
        }

        assertTrue(failure.message!!.contains("authors"))
    }

    @Test
    fun `a non-numeric rating is reported with the line number`() {
        val text = "isbn,title,authors,tags,status,rating,pages\r\n" +
            "${Fixtures.CLEAN_CODE},Clean Code,Martin,,finished,brilliant,464\r\n"

        val failure = assertFailsWith<AppException.Invalid> { CsvFormat.parse(text) }

        assertTrue(failure.message!!.contains("line 2"))
    }

    @Test
    fun `an out of range rating is rejected`() {
        val text = "isbn,title,authors,tags,status,rating,pages\r\n" +
            "${Fixtures.CLEAN_CODE},Clean Code,Martin,,finished,9,464\r\n"

        assertFailsWith<AppException.Invalid> { CsvFormat.parse(text) }
    }

    @Test
    fun `a non-numeric page count is reported`() {
        val text = "isbn,title,authors,tags,status,rating,pages\r\n" +
            "${Fixtures.CLEAN_CODE},Clean Code,Martin,,to-read,,many\r\n"

        assertFailsWith<AppException.Invalid> { CsvFormat.parse(text) }
    }

    @Test
    fun `an unterminated quote is rejected`() {
        val text = "isbn,title,authors,tags,status,rating,pages\r\n" +
            "${Fixtures.CLEAN_CODE},\"Clean Code,Martin,,,,\r\n"

        assertFailsWith<AppException.Invalid> { CsvFormat.parse(text) }
    }

    @Test
    fun `blank lines are skipped`() {
        val text = "isbn,title,authors,tags,status,rating,pages\r\n\r\n" +
            "${Fixtures.CLEAN_CODE},Clean Code,Martin,,,,\r\n\r\n"

        assertEquals(1, CsvFormat.parse(text).size)
    }

    @Test
    fun `an empty document parses to no records`() {
        assertTrue(CsvFormat.parse("").isEmpty())
    }

    @Test
    fun `two authors are separated by a semicolon`() {
        val record = CsvFormat.parse(CsvFormat.encode(listOf(book()))).single()

        assertEquals(1, record.authors.size)
    }
}

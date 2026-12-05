package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.BookId
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.Isbn
import nuist.setu.readinglist.domain.Note
import nuist.setu.readinglist.domain.Rating
import nuist.setu.readinglist.testing.Fixtures
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryCodecTest {

    private fun sampleBook(): Book = Book(
        id = BookId("book-1"),
        isbn = Isbn.parse(Fixtures.CLEAN_CODE),
        title = "Clean Code",
        authors = listOf("Robert C. Martin"),
        tags = setOf("craft", "software"),
        status = BookStatus.FINISHED,
        rating = Rating.of(5),
        pages = 464,
        notes = listOf(Note("worth re-reading", Fixtures.NOW)),
        addedAt = Fixtures.NOW,
        startedAt = Fixtures.NOW,
        finishedAt = Fixtures.LATER,
    )

    @Test
    fun `a book survives a round trip`() {
        val book = sampleBook()

        val decoded = LibraryCodec.decode(LibraryCodec.encode(listOf(book)))

        assertEquals(listOf(book), decoded)
    }

    @Test
    fun `the document carries a schema version`() {
        val text = LibraryCodec.encode(listOf(sampleBook()))

        assertTrue(text.contains("\"schemaVersion\": 1"))
        assertTrue(text.contains("\"generator\": \"reading-list\""))
    }

    @Test
    fun `an empty document decodes to an empty list`() {
        assertTrue(LibraryCodec.decode("").isEmpty())
        assertTrue(LibraryCodec.decode("   ").isEmpty())
    }

    @Test
    fun `a document written by a newer version is refused`() {
        val text = """{"schemaVersion":2,"books":[]}"""

        val failure = assertFailsWith<AppException.Storage> { LibraryCodec.decode(text) }

        assertTrue(failure.message!!.contains("newer version"))
    }

    @Test
    fun `a document without a schema version is refused`() {
        assertFailsWith<AppException.Storage> { LibraryCodec.decode("""{"books":[]}""") }
    }

    @Test
    fun `a document without books is refused`() {
        assertFailsWith<AppException.Storage> { LibraryCodec.decode("""{"schemaVersion":1}""") }
    }

    @Test
    fun `a book entry that is not an object is refused`() {
        assertFailsWith<AppException.Storage> {
            LibraryCodec.decode("""{"schemaVersion":1,"books":[42]}""")
        }
    }

    @Test
    fun `a book missing a field is refused`() {
        val failure = assertFailsWith<AppException.Storage> {
            LibraryCodec.decode("""{"schemaVersion":1,"books":[{"id":"a","title":"t"}]}""")
        }

        assertTrue(failure.message!!.contains("missing"))
    }

    @Test
    fun `an invalid isbn in the file is reported as a storage error`() {
        val failure = assertFailsWith<AppException.Storage> {
            LibraryCodec.decode(
                """{"schemaVersion":1,"books":[{"id":"a","isbn":"123","title":"t","authors":["x"],
                   "tags":[],"status":"to-read","notes":[],"addedAt":"2026-01-01T00:00:00Z"}]}""",
            )
        }

        assertTrue(failure.message!!.contains("invalid"))
    }

    @Test
    fun `a malformed timestamp is refused`() {
        val text = LibraryCodec.encode(listOf(sampleBook())).replace("2026-01-15T09:30:00Z", "yesterday")

        assertFailsWith<AppException.Storage> { LibraryCodec.decode(text) }
    }

    @Test
    fun `unknown fields are ignored so that the file can be edited by hand`() {
        val text = LibraryCodec.encode(listOf(sampleBook()))
            .replace("\"title\":", "\"comment\": \"mine\",\n    \"title\":")

        assertEquals(1, LibraryCodec.decode(text).size)
    }

    @Test
    fun `optional fields decode as null when absent`() {
        val book = sampleBook().copy(rating = null, pages = null, startedAt = null, finishedAt = null)
        val text = LibraryCodec.encode(listOf(book))

        val decoded = LibraryCodec.decode(text).single()

        assertNull(decoded.rating)
        assertNull(decoded.pages)
        assertNull(decoded.startedAt)
        assertNull(decoded.finishedAt)
    }

    @Test
    fun `the array rendering is a bare json array`() {
        val text = LibraryCodec.encodeArray(listOf(sampleBook()))

        assertTrue(text.trimStart().startsWith("["))
        assertEquals(1, JsonParser(text).parse().let { (it as JsonValue.JsonArray).values.size })
    }

    @Test
    fun `stats render as a json object with the expected keys`() {
        val library = Fixtures.library()
        library.add(Isbn.parse(Fixtures.CLEAN_CODE), "Clean Code", listOf("Martin"), setOf("craft"), 464)

        val text = LibraryCodec.encodeStats(library.stats())
        val json = JsonParser(text).parse() as JsonValue.JsonObject

        assertEquals(1, (json["total"] as JsonValue.JsonNumber).value)
        assertEquals(1, ((json["byStatus"] as JsonValue.JsonObject)["to-read"] as JsonValue.JsonNumber).value)
        assertEquals(1, (json["topTags"] as JsonValue.JsonArray).values.size)
    }

    @Test
    fun `timestamps keep their instant`() {
        val book = sampleBook().copy(finishedAt = Instant.parse("2026-03-04T05:06:07Z"))

        val decoded = LibraryCodec.decode(LibraryCodec.encode(listOf(book))).single()

        assertEquals(Instant.parse("2026-03-04T05:06:07Z"), decoded.finishedAt)
    }
}

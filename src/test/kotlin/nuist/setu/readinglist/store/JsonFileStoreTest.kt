package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.BookId
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.Isbn
import nuist.setu.readinglist.domain.Rating
import nuist.setu.readinglist.testing.Fixtures
import org.junit.jupiter.api.io.TempDir
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JsonFileStoreTest {

    @TempDir
    lateinit var directory: Path

    private fun book(title: String, isbn: String): Book = Book(
        id = BookId("book-1"),
        isbn = Isbn.parse(isbn),
        title = title,
        authors = listOf("An Author"),
        tags = setOf("craft"),
        status = BookStatus.FINISHED,
        rating = Rating.of(4),
        pages = 100,
        notes = emptyList(),
        addedAt = Fixtures.NOW,
        startedAt = Fixtures.NOW,
        finishedAt = Fixtures.LATER,
    )

    @Test
    fun `saving and loading returns the same books`() {
        val file = directory.resolve("library.json")
        val store = JsonFileStore(file)
        val books = listOf(book("Clean Code", Fixtures.CLEAN_CODE))

        store.save(books)

        assertTrue(Files.exists(file))
        assertEquals(books, JsonFileStore(file).load())
    }

    @Test
    fun `loading a missing file returns an empty shelf`() {
        val store = JsonFileStore(directory.resolve("nothing.json"))

        assertTrue(store.load().isEmpty())
    }

    @Test
    fun `the directory is created on the first save`() {
        val file = directory.resolve("nested/deeper/library.json")

        JsonFileStore(file).save(listOf(book("Clean Code", Fixtures.CLEAN_CODE)))

        assertTrue(Files.exists(file))
    }

    @Test
    fun `a corrupt file is reported as a storage error`() {
        val file = directory.resolve("broken.json")
        Files.writeString(file, "{this is not json", StandardCharsets.UTF_8)

        val failure = assertFailsWith<AppException.Storage> { JsonFileStore(file).load() }

        assertTrue(failure.message!!.contains("invalid JSON"))
    }

    @Test
    fun `no temporary files are left behind`() {
        val file = directory.resolve("library.json")
        val store = JsonFileStore(file)

        repeat(3) { store.save(listOf(book("Clean Code", Fixtures.CLEAN_CODE))) }

        val leftovers = Files.list(directory).use { stream ->
            stream.filter { it.fileName.toString().startsWith(".reading-list-") }.toList()
        }
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun `saving replaces the previous contents rather than appending`() {
        val file = directory.resolve("library.json")
        val store = JsonFileStore(file)

        store.save(listOf(book("Clean Code", Fixtures.CLEAN_CODE)))
        store.save(listOf(book("Algorithms", Fixtures.CLRS)))

        val loaded = JsonFileStore(file).load()
        assertEquals(1, loaded.size)
        assertEquals("Algorithms", loaded.single().title)
        assertFalse(loaded.single().title == "Clean Code")
    }

    @Test
    fun `the location is reported as an absolute path`() {
        val store = JsonFileStore(directory.resolve("library.json"))

        assertTrue(store.location.startsWith(directory.toAbsolutePath().toString()))
    }

    @Test
    fun `an unreadable path is reported as a storage error`() {
        val file = directory.resolve("library.json")
        Files.createDirectories(file)

        assertFailsWith<AppException.Storage> { JsonFileStore(file).load() }
    }
}

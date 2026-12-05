package nuist.setu.readinglist.domain

import nuist.setu.readinglist.testing.Fixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryTest {

    private fun addCleanCode(library: Library): Book = library.add(
        isbn = Isbn.parse(Fixtures.CLEAN_CODE),
        title = "Clean Code",
        authors = listOf("Robert C. Martin"),
        tags = setOf("craft", "software"),
        pages = 464,
    )

    @Test
    fun `a new book starts as to-read and carries the frozen clock`() {
        val library = Fixtures.library()

        val book = addCleanCode(library)

        assertEquals(BookStatus.TO_READ, book.status)
        assertEquals(Fixtures.NOW, book.addedAt)
        assertNull(book.rating)
        assertNull(book.startedAt)
        assertNull(book.finishedAt)
        assertEquals(1, library.size)
    }

    @Test
    fun `the same isbn cannot be added twice`() {
        val library = Fixtures.library()
        addCleanCode(library)

        val failure = assertFailsWith<AppException.Invalid> {
            addCleanCode(library)
        }

        assertTrue(failure.message!!.contains("already on the shelf"))
    }

    @Test
    fun `titles are trimmed and inner whitespace is collapsed`() {
        val library = Fixtures.library()

        val book = library.add(
            Isbn.parse(Fixtures.CLRS),
            "  Introduction   to Algorithms ",
            listOf(" Cormen "),
            emptySet(),
            null,
        )

        assertEquals("Introduction to Algorithms", book.title)
        assertEquals(listOf("Cormen"), book.authors)
        assertEquals(1, book.authors.size)
    }

    @Test
    fun `a book without a title is rejected`() {
        val library = Fixtures.library()

        assertFailsWith<AppException.Invalid> {
            library.add(Isbn.parse(Fixtures.CLRS), "   ", listOf("Cormen"), emptySet(), null)
        }
    }

    @Test
    fun `a title longer than the limit is rejected`() {
        val library = Fixtures.library()

        assertFailsWith<AppException.Invalid> {
            library.add(Isbn.parse(Fixtures.CLRS), "x".repeat(Book.MAX_TITLE_LENGTH + 1), listOf("A"), emptySet(), null)
        }
    }

    @Test
    fun `a book without authors is rejected`() {
        val library = Fixtures.library()

        assertFailsWith<AppException.Invalid> {
            library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("  "), emptySet(), null)
        }
    }

    @Test
    fun `duplicate authors are removed case-insensitively`() {
        val library = Fixtures.library()

        val book = library.add(
            Isbn.parse(Fixtures.CLRS),
            "Algorithms",
            listOf("Cormen", "cormen"),
            emptySet(),
            null,
        )

        assertEquals(1, book.authors.size)
    }

    @Test
    fun `an implausible page count is rejected`() {
        val library = Fixtures.library()

        assertFailsWith<AppException.Invalid> {
            library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), emptySet(), 0)
        }
        assertFailsWith<AppException.Invalid> {
            library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), emptySet(), 99_999)
        }
    }

    @Test
    fun `tags are lower-cased and validated`() {
        val library = Fixtures.library()

        val book = library.add(
            Isbn.parse(Fixtures.CLRS),
            "Algorithms",
            listOf("Cormen"),
            setOf(" Computer Science ", "TEXTBOOK"),
            null,
        )

        assertEquals(setOf("computer science", "textbook"), book.tags)
        assertFailsWith<AppException.Invalid> {
            library.add(
                Isbn.parse(Fixtures.DESIGN_PATTERNS),
                "Design Patterns",
                listOf("Gamma"),
                setOf("not;a;tag"),
                null,
            )
        }
    }

    @Test
    fun `starting a book records the start and moves it to reading`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val started = library.start(book.id.value)

        assertEquals(BookStatus.READING, started.status)
        assertEquals(Fixtures.NOW, started.startedAt)
        assertTrue(started.isOpen)
    }

    @Test
    fun `a book cannot be started twice`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)

        assertFailsWith<AppException.Invalid> { library.start(book.id.value) }
    }

    @Test
    fun `a finished book cannot be started again`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)
        library.finish(book.id.value, null)

        val failure = assertFailsWith<AppException.Invalid> { library.start(book.id.value) }

        assertTrue(failure.message!!.contains("already finished"))
    }

    @Test
    fun `finishing a book records the finish and an optional rating`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)

        val finished = library.finish(book.id.value, Rating.of(5))

        assertEquals(BookStatus.FINISHED, finished.status)
        assertEquals(Fixtures.NOW, finished.finishedAt)
        assertEquals(5, finished.rating?.stars)
        assertTrue(!finished.isOpen)
    }

    @Test
    fun `finishing without a rating keeps the previous one`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)
        library.rate(book.id.value, Rating.of(4))

        val finished = library.finish(book.id.value, null)

        assertEquals(4, finished.rating?.stars)
    }

    @Test
    fun `finishing a book that was never started is rejected`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val failure = assertFailsWith<AppException.Invalid> { library.finish(book.id.value, null) }

        assertTrue(failure.message!!.contains("start"))
    }

    @Test
    fun `finishing an already finished book is rejected`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)
        library.finish(book.id.value, null)

        assertFailsWith<AppException.Invalid> { library.finish(book.id.value, null) }
    }

    @Test
    fun `abandoning an open book is allowed and recorded`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val abandoned = library.abandon(book.id.value)

        assertEquals(BookStatus.ABANDONED, abandoned.status)
    }

    @Test
    fun `an abandoned book can be started again`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.abandon(book.id.value)

        val restarted = library.start(book.id.value)

        assertEquals(BookStatus.READING, restarted.status)
    }

    @Test
    fun `a finished book cannot be abandoned`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)
        library.finish(book.id.value, null)

        assertFailsWith<AppException.Invalid> { library.abandon(book.id.value) }
    }

    @Test
    fun `a book that has not been started cannot be rated`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val failure = assertFailsWith<AppException.Invalid> { library.rate(book.id.value, Rating.of(3)) }

        assertTrue(failure.message!!.contains("not been started"))
    }

    @Test
    fun `rating a book that is being read is allowed`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)
        library.start(book.id.value)

        val rated = library.rate(book.id.value, Rating.of(2))

        assertEquals(2, rated.rating?.stars)
    }

    @Test
    fun `notes are appended with a timestamp`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val noted = library.addNote(book.id.value, "  chapter 3 is the core  ")

        assertEquals(1, noted.notes.size)
        assertEquals("chapter 3 is the core", noted.notes.single().text)
        assertEquals(Fixtures.NOW, noted.notes.single().createdAt)
    }

    @Test
    fun `an empty note is rejected`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        assertFailsWith<AppException.Invalid> { library.addNote(book.id.value, "   ") }
    }

    @Test
    fun `an over-long note is rejected`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        assertFailsWith<AppException.Invalid> {
            library.addNote(book.id.value, "x".repeat(Library.MAX_NOTE_LENGTH + 1))
        }
    }

    @Test
    fun `tags can be added and removed`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val tagged = library.addTags(book.id.value, setOf("classic"))
        assertEquals(setOf("craft", "software", "classic"), tagged.tags)

        val untagged = library.removeTags(book.id.value, setOf("classic"))
        assertEquals(setOf("craft", "software"), untagged.tags)
    }

    @Test
    fun `removing a tag the book does not carry is rejected`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val failure = assertFailsWith<AppException.Invalid> {
            library.removeTags(book.id.value, setOf("missing"))
        }

        assertTrue(failure.message!!.contains("missing"))
    }

    @Test
    fun `a book can be resolved by id, prefix, isbn and position`() {
        val prefixes = listOf("alpha-001", "beta-002").iterator()
        val library = Library(Fixtures.CLOCK) { BookId(prefixes.next()) }
        val first = addCleanCode(library)
        val second = library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), emptySet(), null)

        assertEquals(first.id, library.resolve(first.id.value).id)
        assertEquals(second.id, library.resolve("beta").id)
        assertEquals(first.id, library.resolve(Fixtures.CLEAN_CODE).id)
        assertEquals(first.id, library.resolve(Fixtures.CLEAN_CODE_10).id)
        assertEquals(second.id, library.resolve("2").id)
    }

    @Test
    fun `an ambiguous prefix is rejected`() {
        val library = Fixtures.library()
        library.add(Isbn.parse(Fixtures.CLEAN_CODE), "Clean Code", listOf("Martin"), emptySet(), null)
        library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), emptySet(), null)

        val failure = assertFailsWith<AppException.Invalid> { library.resolve("book-") }

        assertTrue(failure.message!!.contains("ambiguous"))
    }

    @Test
    fun `an unknown reference is not found`() {
        val library = Fixtures.library()
        addCleanCode(library)

        assertFailsWith<AppException.NotFound> { library.resolve("nope") }
        assertFailsWith<AppException.NotFound> { library.resolve("9") }
        assertFailsWith<AppException.Invalid> { library.resolve("  ") }
    }

    @Test
    fun `list filters by status and tag`() {
        val library = Fixtures.library()
        val clean = addCleanCode(library)
        val algorithms = library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), setOf("theory"), null)
        library.start(algorithms.id.value)

        assertEquals(listOf(clean.id), library.list(status = BookStatus.TO_READ).map { it.id })
        assertEquals(listOf(algorithms.id), library.list(tag = "theory").map { it.id })
        assertEquals(2, library.list().size)
        assertTrue(library.list(tag = "absent").isEmpty())
    }

    @Test
    fun `search intersects the terms across title authors and tags`() {
        val library = Fixtures.library()
        val clean = addCleanCode(library)
        val algorithms = library.add(
            Isbn.parse(Fixtures.CLRS),
            "Introduction to Algorithms",
            listOf("Cormen"),
            emptySet(),
            null,
        )
        val patterns = library.add(
            Isbn.parse(Fixtures.DESIGN_PATTERNS),
            "Design Patterns",
            listOf("Gamma"),
            setOf("craft"),
            null,
        )

        assertEquals(listOf(clean.id), library.search("clean").map { it.id })
        assertEquals(setOf(clean.id, patterns.id), library.search("craft").map { it.id }.toSet())
        assertEquals(listOf(clean.id), library.search("clean craft").map { it.id })
        assertEquals(listOf(algorithms.id), library.search("CORMEN").map { it.id })
        assertTrue(library.search("craft algorithms").isEmpty())
        assertTrue(library.search("nothing").isEmpty())
        assertFailsWith<AppException.Invalid> { library.search("x") }
    }

    @Test
    fun `the index follows edits and deletions`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        library.addTags(book.id.value, setOf("refactoring"))
        assertEquals(1, library.search("refactoring").size)

        library.remove(book.id.value)
        assertTrue(library.search("refactoring").isEmpty())
        assertTrue(library.suggest("refa").isEmpty())
    }

    @Test
    fun `prefix suggestions come from the current vocabulary`() {
        val library = Fixtures.library()
        addCleanCode(library)
        library.add(Isbn.parse(Fixtures.CLRS), "Introduction to Algorithms", listOf("Cormen"), emptySet(), null)

        assertTrue(library.suggest("alg").contains("algorithms"))
        assertTrue(library.suggest("zz").isEmpty())
    }

    @Test
    fun `the queue contains only open books and respects the order`() {
        val library = Fixtures.library()
        val short = library.add(Isbn.parse(Fixtures.CLEAN_CODE), "Clean Code", listOf("Martin"), emptySet(), 200)
        val long = library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), emptySet(), 1000)
        val finished = library.add(
            Isbn.parse(Fixtures.DESIGN_PATTERNS),
            "Design Patterns",
            listOf("Gamma"),
            emptySet(),
            400,
        )
        library.start(finished.id.value)
        library.finish(finished.id.value, Rating.of(5))

        val byPages = library.queue(QueueOrder.PAGES, null)
        assertEquals(listOf(short.id, long.id), byPages.map { it.id })

        val byRating = library.queue(QueueOrder.RATING, null)
        assertEquals(setOf(short.id, long.id), byRating.map { it.id }.toSet())

        assertEquals(1, library.queue(QueueOrder.ADDED, 1).size)
        assertTrue(library.queue(QueueOrder.PRIORITY, null).none { it.id == finished.id })
    }

    @Test
    fun `stats aggregate statuses ratings tags and months`() {
        val library = Fixtures.library()
        val clean = addCleanCode(library)
        library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), setOf("craft"), null)
        library.start(clean.id.value)
        library.finish(clean.id.value, Rating.of(4))

        val stats = library.stats()

        assertEquals(2, stats.total)
        assertEquals(1, stats.byStatus[BookStatus.FINISHED])
        assertEquals(1, stats.byStatus[BookStatus.TO_READ])
        assertEquals(4.0, stats.averageRating)
        assertEquals(1, stats.ratedCount)
        assertEquals(1, stats.finishedCount)
        assertEquals(1, stats.openCount)
        assertEquals("craft" to 2, stats.topTags.first())
        assertEquals(setOf(java.time.YearMonth.of(2026, 1)), stats.additionsByMonth.keys)
    }

    @Test
    fun `an empty library has no average rating`() {
        val stats = Fixtures.library().stats()

        assertEquals(0, stats.total)
        assertNull(stats.averageRating)
        assertTrue(stats.topTags.isEmpty())
        assertTrue(stats.additionsByMonth.isEmpty())
    }

    @Test
    fun `recently touched books come back newest first and survive reload`() {
        val library = Fixtures.library()
        val first = addCleanCode(library)
        val second = library.add(Isbn.parse(Fixtures.CLRS), "Algorithms", listOf("Cormen"), emptySet(), null)

        library.touch(first.id)
        library.touch(second.id)

        assertEquals(listOf(second.id, first.id), library.recentBooks(5).map { it.id })
        assertEquals(1, library.recentBooks(1).size)

        library.loadAll(library.snapshot())
        assertTrue(library.recentBooks(5).isEmpty())
    }

    @Test
    fun `remove deletes the book and frees its isbn`() {
        val library = Fixtures.library()
        val book = addCleanCode(library)

        val removed = library.remove(book.id.value)

        assertEquals(book.id, removed.id)
        assertEquals(0, library.size)
        assertNull(library.findByIsbn(Isbn.parse(Fixtures.CLEAN_CODE)))
        assertNotNull(library.add(Isbn.parse(Fixtures.CLEAN_CODE), "Clean Code", listOf("Martin"), emptySet(), null))
    }

    @Test
    fun `import keeps the supplied status and rating`() {
        val library = Fixtures.library()

        val book = library.importBook(
            isbn = Isbn.parse(Fixtures.CLEAN_CODE),
            title = "Clean Code",
            authors = listOf("Martin"),
            tags = emptySet(),
            pages = 464,
            status = BookStatus.FINISHED,
            rating = Rating.of(5),
        )

        assertEquals(BookStatus.FINISHED, book.status)
        assertEquals(Fixtures.NOW, book.finishedAt)
        assertEquals(Fixtures.NOW, book.startedAt)
    }

    @Test
    fun `import rejects a rating on a book that was never started`() {
        val library = Fixtures.library()

        assertFailsWith<AppException.Invalid> {
            library.importBook(
                isbn = Isbn.parse(Fixtures.CLEAN_CODE),
                title = "Clean Code",
                authors = listOf("Martin"),
                tags = emptySet(),
                pages = null,
                status = BookStatus.TO_READ,
                rating = Rating.of(5),
            )
        }
    }
}

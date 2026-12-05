package nuist.setu.readinglist.domain

import nuist.setu.readinglist.index.InvertedIndex
import nuist.setu.readinglist.index.RecentCache
import nuist.setu.readinglist.index.Tokenizer
import nuist.setu.readinglist.index.Trie
import java.time.Clock
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.PriorityQueue
import java.util.TreeMap
import java.util.UUID

/** The order in which the reading queue is produced. */
enum class QueueOrder(val token: String) {
    PRIORITY("priority"),
    RATING("rating"),
    PAGES("pages"),
    ADDED("added"),
    ;

    companion object {
        fun parse(token: String): QueueOrder = entries.firstOrNull { it.token == token.trim().lowercase() }
            ?: throw AppException.Invalid(
                "unknown queue order '$token'; expected one of ${entries.joinToString { it.token }}",
            )
    }
}

/** Aggregated view of the shelf, produced by [Library.stats]. */
data class LibraryStats(
    val total: Int,
    val byStatus: Map<BookStatus, Int>,
    val averageRating: Double?,
    val ratedCount: Int,
    val topTags: List<Pair<String, Int>>,
    val additionsByMonth: Map<YearMonth, Int>,
    val finishedCount: Int,
) {
    val openCount: Int get() = byStatus.getOrDefault(BookStatus.TO_READ, 0) +
        byStatus.getOrDefault(BookStatus.READING, 0)
}

/**
 * The aggregate root: the only place where the invariants of the shelf are enforced.
 *
 * It owns the book map, the search index, the prefix trie and the recent cache, and keeps
 * them consistent on every mutation. Persistence is deliberately not its concern; the store
 * takes [snapshot] and hands books back through [loadAll].
 */
class Library(
    private val clock: Clock = Clock.systemUTC(),
    private val idGenerator: () -> BookId = { BookId(UUID.randomUUID().toString()) },
) {

    private val books: MutableMap<BookId, Book> = LinkedHashMap()
    private val index = InvertedIndex()
    private val trie = Trie()
    private val recent = RecentCache()
    private val tokensByBook: MutableMap<BookId, Set<String>> = HashMap()

    val size: Int get() = books.size

    fun snapshot(): List<Book> = books.values.toList()

    fun loadAll(loaded: List<Book>) {
        books.clear()
        index.clear()
        trie.clear()
        recent.clear()
        tokensByBook.clear()
        loaded.forEach { put(it) }
    }

    fun all(): List<Book> = books.values.toList()

    fun get(id: BookId): Book = books[id] ?: throw AppException.NotFound("no book with id '$id'")

    fun findByIsbn(isbn: Isbn): Book? {
        val normalised = isbn.asIsbn13()
        return books.values.firstOrNull { it.isbn.asIsbn13() == normalised }
    }

    /**
     * Resolves a user-supplied reference: an exact id, an ISBN, an unambiguous id prefix or
     * the one-based position shown by `list`.
     */
    fun resolve(reference: String): Book {
        val trimmed = reference.trim()
        if (trimmed.isEmpty()) throw AppException.Invalid("a book reference is required")
        books[BookId(trimmed)]?.let { return it }
        isbnOrNull(trimmed)?.let { isbn -> findByIsbn(isbn)?.let { return it } }
        val matches = books.values.filter { it.id.value.startsWith(trimmed, ignoreCase = true) }
        if (matches.size == 1) return matches.single()
        if (matches.size > 1) {
            throw AppException.Invalid(
                "reference '$reference' is ambiguous: " +
                    matches.take(AMBIGUOUS_PREVIEW).joinToString { it.id.value.take(ID_PREVIEW) } +
                    if (matches.size > 3) " …" else "",
            )
        }
        trimmed.toIntOrNull()?.let { position ->
            books.values.toList().getOrNull(position - 1)?.let { return it }
            throw AppException.NotFound("there is no book at position $position")
        }
        throw AppException.NotFound("no book matches '$reference'")
    }

    fun touch(id: BookId) {
        if (books.containsKey(id)) recent.touch(id)
    }

    fun recentBooks(limit: Int): List<Book> = recent.mostRecent(limit).mapNotNull { books[it] }

    // ------------------------------------------------------------------ writes

    fun add(
        isbn: Isbn,
        title: String,
        authors: List<String>,
        tags: Set<String>,
        pages: Int?,
    ): Book = create(isbn, title, authors, tags, pages, BookStatus.TO_READ, null)

    /**
     * Adds a book that already carries a state, used by `import`.
     *
     * Validation is shared with [add] except for the parts that only make sense for a fresh
     * entry: a rating is only meaningful once the book has been started.
     */
    fun importBook(
        isbn: Isbn,
        title: String,
        authors: List<String>,
        tags: Set<String>,
        pages: Int?,
        status: BookStatus,
        rating: Rating?,
    ): Book {
        if (rating != null && status == BookStatus.TO_READ) {
            throw AppException.Invalid("a book that has not been started cannot carry a rating")
        }
        return create(isbn, title, authors, tags, pages, status, rating)
    }

    private fun create(
        isbn: Isbn,
        title: String,
        authors: List<String>,
        tags: Set<String>,
        pages: Int?,
        status: BookStatus,
        rating: Rating?,
    ): Book {
        findByIsbn(isbn)?.let {
            throw AppException.Invalid("'${it.title}' is already on the shelf with ISBN ${isbn.formatted()}")
        }
        val now = Instant.now(clock)
        val started = if (status == BookStatus.READING || status == BookStatus.FINISHED) now else null
        val book = Book(
            id = idGenerator(),
            isbn = isbn,
            title = validateTitle(title),
            authors = validateAuthors(authors),
            tags = validateTags(tags),
            status = status,
            rating = rating,
            pages = validatePages(pages),
            notes = emptyList(),
            addedAt = now,
            startedAt = started,
            finishedAt = if (status == BookStatus.FINISHED) now else null,
        )
        put(book)
        return book
    }

    fun start(reference: String): Book {
        val book = resolve(reference)
        return when (book.status) {
            BookStatus.READING -> throw AppException.Invalid("'${book.title}' is already being read")
            BookStatus.FINISHED -> throw AppException.Invalid("'${book.title}' is already finished")
            BookStatus.TO_READ, BookStatus.ABANDONED -> replace(
                book.copy(status = BookStatus.READING, startedAt = Instant.now(clock)),
            )
        }
    }

    fun finish(reference: String, rating: Rating?): Book {
        val book = resolve(reference)
        if (book.status == BookStatus.FINISHED) {
            throw AppException.Invalid("'${book.title}' is already finished")
        }
        if (book.status != BookStatus.READING) {
            throw AppException.Invalid("'${book.title}' has not been started; use 'start' first")
        }
        return replace(
            book.copy(
                status = BookStatus.FINISHED,
                finishedAt = Instant.now(clock),
                rating = rating ?: book.rating,
            ),
        )
    }

    fun abandon(reference: String): Book {
        val book = resolve(reference)
        if (!book.isOpen) {
            throw AppException.Invalid("'${book.title}' is ${book.status.token} and cannot be abandoned")
        }
        return replace(book.copy(status = BookStatus.ABANDONED))
    }

    fun rate(reference: String, rating: Rating): Book {
        val book = resolve(reference)
        if (book.status == BookStatus.TO_READ) {
            throw AppException.Invalid("'${book.title}' has not been started; there is nothing to rate yet")
        }
        return replace(book.copy(rating = rating))
    }

    fun addNote(reference: String, text: String): Book {
        val book = resolve(reference)
        val cleaned = text.trim()
        if (cleaned.isEmpty()) throw AppException.Invalid("a note needs some text")
        if (cleaned.length > MAX_NOTE_LENGTH) {
            throw AppException.Invalid("a note may be at most $MAX_NOTE_LENGTH characters")
        }
        if (book.notes.size >= Book.MAX_NOTES) {
            throw AppException.Invalid("'${book.title}' already has ${Book.MAX_NOTES} notes")
        }
        return replace(book.copy(notes = book.notes + Note(cleaned, Instant.now(clock))))
    }

    fun addTags(reference: String, tags: Set<String>): Book {
        val book = resolve(reference)
        if (tags.isEmpty()) throw AppException.Invalid("no tags were given")
        return replace(book.copy(tags = book.tags + validateTags(tags)))
    }

    fun removeTags(reference: String, tags: Set<String>): Book {
        val book = resolve(reference)
        val missing = tags - book.tags
        if (missing.isNotEmpty()) {
            throw AppException.Invalid("'${book.title}' does not carry ${missing.sorted().joinToString()}")
        }
        return replace(book.copy(tags = book.tags - tags))
    }

    fun remove(reference: String): Book {
        val book = resolve(reference)
        books.remove(book.id)
        index.unindex(book.id)
        tokensByBook.remove(book.id)?.forEach { trie.remove(it) }
        recent.evict(book.id)
        return book
    }

    // ----------------------------------------------------------------- queries

    fun list(status: BookStatus? = null, tag: String? = null): List<Book> {
        val normalisedTag = tag?.trim()?.lowercase()?.ifEmpty { null }
        return books.values.filter { book ->
            (status == null || book.status == status) &&
                (normalisedTag == null || book.tags.contains(normalisedTag))
        }
    }

    fun search(query: String): List<Book> {
        val terms = Tokenizer.tokenize(query)
        if (terms.isEmpty()) throw AppException.Invalid("a search needs at least two letters or digits")
        val matches = index.search(terms)
        return books.values.filter { it.id in matches }
    }

    fun suggest(prefix: String, limit: Int = 5): List<String> = trie.completions(prefix, limit)

    fun queue(order: QueueOrder, limit: Int?): List<Book> {
        val comparator = when (order) {
            QueueOrder.PRIORITY -> compareBy<Book> { statusRank(it.status) }
                .thenByDescending { it.rating?.stars ?: 0 }
                .thenBy { it.pages ?: Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
            QueueOrder.RATING -> compareByDescending<Book> { it.rating?.stars ?: 0 }
                .thenBy { statusRank(it.status) }
                .thenBy { it.title.lowercase() }
            QueueOrder.PAGES -> compareBy<Book> { it.pages ?: Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
            QueueOrder.ADDED -> compareBy<Book> { it.addedAt }
        }
        val heap = PriorityQueue(comparator)
        books.values.filter { it.isOpen }.forEach(heap::add)
        val ordered = ArrayList<Book>(heap.size)
        while (heap.isNotEmpty()) ordered.add(heap.poll())
        return if (limit == null) ordered else ordered.take(limit.coerceAtLeast(0))
    }

    fun stats(): LibraryStats {
        val byStatus = LinkedHashMap<BookStatus, Int>()
        BookStatus.entries.forEach { byStatus[it] = 0 }
        val tagCounts = TreeMap<String, Int>()
        val byMonth = TreeMap<YearMonth, Int>()
        val rated = ArrayList<Int>()
        var finished = 0
        books.values.forEach { book ->
            byStatus[book.status] = byStatus.getValue(book.status) + 1
            book.tags.forEach { tag -> tagCounts.merge(tag, 1, Int::plus) }
            byMonth.merge(YearMonth.from(book.addedAt.atZone(ZoneOffset.UTC)), 1, Int::plus)
            book.rating?.let { rated.add(it.stars) }
            if (book.status == BookStatus.FINISHED) finished++
        }
        val topTags = tagCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(TOP_TAGS)
            .map { it.key to it.value }
        return LibraryStats(
            total = books.size,
            byStatus = byStatus,
            averageRating = if (rated.isEmpty()) null else rated.average(),
            ratedCount = rated.size,
            topTags = topTags,
            additionsByMonth = byMonth,
            finishedCount = finished,
        )
    }

    // ----------------------------------------------------------------- helpers

    private fun put(book: Book) {
        val current = Tokenizer.tokensOf(book.searchableText)
        val previous = tokensByBook[book.id].orEmpty()
        (previous - current).forEach { trie.remove(it) }
        current.forEach { trie.insert(it) }
        tokensByBook[book.id] = current
        books[book.id] = book
        index.index(book.id, book.searchableText)
    }

    private fun replace(book: Book): Book {
        require(books.containsKey(book.id)) { "cannot replace a book that is not on the shelf" }
        put(book)
        recent.touch(book.id)
        return book
    }

    private fun statusRank(status: BookStatus): Int = when (status) {
        BookStatus.READING -> 0
        BookStatus.TO_READ -> 1
        BookStatus.FINISHED -> 2
        BookStatus.ABANDONED -> 3
    }

    private fun isbnOrNull(reference: String): Isbn? = runCatching { Isbn.parse(reference) }.getOrNull()

    private fun validateTitle(title: String): String {
        val cleaned = title.trim().replace(WHITESPACE, " ")
        if (cleaned.isEmpty()) throw AppException.Invalid("a book needs a title")
        if (cleaned.length > Book.MAX_TITLE_LENGTH) {
            throw AppException.Invalid("a title may be at most ${Book.MAX_TITLE_LENGTH} characters")
        }
        return cleaned
    }

    private fun validateAuthors(authors: List<String>): List<String> {
        val cleaned = authors.map { it.trim().replace(WHITESPACE, " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (cleaned.isEmpty()) throw AppException.Invalid("a book needs at least one author")
        cleaned.firstOrNull { it.length > Book.MAX_AUTHOR_LENGTH }?.let {
            throw AppException.Invalid("an author name may be at most ${Book.MAX_AUTHOR_LENGTH} characters")
        }
        return cleaned
    }

    private fun validateTags(tags: Set<String>): Set<String> {
        val cleaned = tags.map { it.trim().lowercase().replace(WHITESPACE, " ") }
            .filter { it.isNotEmpty() }
            .toSet()
        cleaned.firstOrNull { it.length > Book.MAX_TAG_LENGTH }?.let {
            throw AppException.Invalid("a tag may be at most ${Book.MAX_TAG_LENGTH} characters")
        }
        cleaned.firstOrNull { !it.matches(TAG_PATTERN) }?.let {
            throw AppException.Invalid("tag '$it' may only contain letters, digits, spaces, '-' and '_'")
        }
        return cleaned
    }

    private fun validatePages(pages: Int?): Int? {
        if (pages == null) return null
        if (pages <= 0) throw AppException.Invalid("page count must be positive, was $pages")
        if (pages > MAX_PAGES) throw AppException.Invalid("page count $pages is not plausible")
        return pages
    }

    companion object {
        const val MAX_NOTE_LENGTH = 1000
        const val MAX_PAGES = 20_000
        private const val TOP_TAGS = 5
        private const val AMBIGUOUS_PREVIEW = 3
        private const val ID_PREVIEW = 8
        private val WHITESPACE = Regex("\\s+")
        private val TAG_PATTERN = Regex("[\\p{L}\\p{N} _-]+")
    }
}

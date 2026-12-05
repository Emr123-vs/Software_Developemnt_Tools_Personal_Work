package nuist.setu.readinglist.domain

import java.time.Instant

/** Stable identifier of a book. Generated once and never reused. */
@JvmInline
value class BookId(val value: String) {
    init {
        require(value.isNotBlank()) { "BookId must not be blank" }
    }

    override fun toString(): String = value

    companion object {
        /** Parses a stored identifier, rejecting anything that is not a plain token. */
        fun parse(raw: String): BookId {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                throw AppException.Invalid("book id must not be blank")
            }
            if (!trimmed.matches(ID_PATTERN)) {
                throw AppException.Invalid("'$raw' is not a valid book id")
            }
            return BookId(trimmed)
        }

        private val ID_PATTERN = Regex("[A-Za-z0-9-]{1,64}")
    }
}

/** The lifecycle of a book on the shelf. Transitions are enforced by [Library]. */
enum class BookStatus(val token: String) {
    TO_READ("to-read"),
    READING("reading"),
    FINISHED("finished"),
    ABANDONED("abandoned"),
    ;

    companion object {
        fun parse(token: String): BookStatus = entries.firstOrNull { it.token == token.trim().lowercase() }
            ?: throw AppException.Invalid(
                "unknown status '$token'; expected one of ${entries.joinToString { it.token }}",
            )
    }
}

/** A rating between one and five stars. */
@JvmInline
value class Rating private constructor(val stars: Int) {

    override fun toString(): String = "$stars/$MAX_STARS"

    companion object {
        const val MIN_STARS = 1
        const val MAX_STARS = 5

        fun of(stars: Int): Rating {
            if (stars !in MIN_STARS..MAX_STARS) {
                throw AppException.Invalid("rating must be between $MIN_STARS and $MAX_STARS, was $stars")
            }
            return Rating(stars)
        }
    }
}

/** A free-text note attached to a book, ordered by creation time. */
data class Note(
    val text: String,
    val createdAt: Instant,
) {
    init {
        require(text.isNotBlank()) { "note text must not be blank" }
    }
}

/** A single entry of the reading list. Immutable: every change produces a new instance. */
data class Book(
    val id: BookId,
    val isbn: Isbn,
    val title: String,
    val authors: List<String>,
    val tags: Set<String>,
    val status: BookStatus,
    val rating: Rating?,
    val pages: Int?,
    val notes: List<Note>,
    val addedAt: Instant,
    val startedAt: Instant?,
    val finishedAt: Instant?,
) {
    init {
        require(title.isNotBlank()) { "title must not be blank" }
        require(pages == null || pages > 0) { "pages must be positive when present" }
    }

    val isOpen: Boolean get() = status == BookStatus.TO_READ || status == BookStatus.READING

    /** The text that the search index and the prefix trie are built from. */
    val searchableText: String get() = buildString {
        append(title)
        authors.forEach { append(' ').append(it) }
        tags.forEach { append(' ').append(it) }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 200
        const val MAX_AUTHOR_LENGTH = 120
        const val MAX_TAG_LENGTH = 30
        const val MAX_NOTES = 100
    }
}

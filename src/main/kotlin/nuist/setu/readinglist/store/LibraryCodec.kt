package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.BookId
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.Isbn
import nuist.setu.readinglist.domain.LibraryStats
import nuist.setu.readinglist.domain.Note
import nuist.setu.readinglist.domain.Rating
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Maps the domain objects to and from the on-disk representation.
 *
 * Encoding and decoding sit in one place so that the file format has a single owner: the
 * store only moves bytes, and the domain never learns about JSON. Fields are read
 * defensively because the file is user-editable by design.
 */
object LibraryCodec {

    const val SCHEMA_VERSION = 1L

    fun encode(books: List<Book>): String {
        val root = JsonValue.JsonObject(
            linkedMapOf(
                "schemaVersion" to JsonValue.JsonNumber(SCHEMA_VERSION),
                "generator" to JsonValue.JsonString("reading-list"),
                "books" to JsonValue.JsonArray(books.map(::encodeBook)),
            ),
        )
        return root.toJsonText()
    }

    fun decode(text: String): List<Book> {
        if (text.isBlank()) return emptyList()
        val root = JsonParser(text).parse()
        val document = root as? JsonValue.JsonObject
            ?: throw AppException.Storage("the library file must contain a JSON object")
        val version = (document["schemaVersion"] as? JsonValue.JsonNumber)?.value
            ?: throw AppException.Storage("the library file is missing 'schemaVersion'")
        if (version > SCHEMA_VERSION) {
            throw AppException.Storage(
                "the library file was written by a newer version (schema $version, supported $SCHEMA_VERSION)",
            )
        }
        val array = document["books"] as? JsonValue.JsonArray
            ?: throw AppException.Storage("the library file is missing the 'books' array")
        return array.values.mapIndexed { position, value -> decodeBook(position, value) }
    }

    private fun encodeBook(book: Book): JsonValue = JsonValue.JsonObject(
        linkedMapOf(
            "id" to JsonValue.JsonString(book.id.value),
            "isbn" to JsonValue.JsonString(book.isbn.digits),
            "title" to JsonValue.JsonString(book.title),
            "authors" to JsonValue.JsonArray(book.authors.map { JsonValue.JsonString(it) }),
            "tags" to JsonValue.JsonArray(book.tags.sorted().map { JsonValue.JsonString(it) }),
            "status" to JsonValue.JsonString(book.status.token),
            "rating" to (book.rating?.let { JsonValue.JsonNumber(it.stars.toLong()) } ?: JsonValue.JsonNull),
            "pages" to (book.pages?.let { JsonValue.JsonNumber(it.toLong()) } ?: JsonValue.JsonNull),
            "notes" to JsonValue.JsonArray(book.notes.map(::encodeNote)),
            "addedAt" to JsonValue.JsonString(book.addedAt.toString()),
            "startedAt" to (book.startedAt?.let { JsonValue.JsonString(it.toString()) } ?: JsonValue.JsonNull),
            "finishedAt" to (book.finishedAt?.let { JsonValue.JsonString(it.toString()) } ?: JsonValue.JsonNull),
        ),
    )

    private fun encodeNote(note: Note): JsonValue = JsonValue.JsonObject(
        linkedMapOf(
            "text" to JsonValue.JsonString(note.text),
            "createdAt" to JsonValue.JsonString(note.createdAt.toString()),
        ),
    )

    private fun decodeBook(position: Int, value: JsonValue): Book {
        val entry = value as? JsonValue.JsonObject
            ?: throw AppException.Storage("book #${position + 1} is not a JSON object")
        fun required(key: String): JsonValue = entry[key]
            ?: throw AppException.Storage("book #${position + 1} is missing '$key'")
        return try {
            Book(
                id = BookId.parse(requiredString(entry, "id", position)),
                isbn = Isbn.parse(requiredString(entry, "isbn", position)),
                title = requiredString(entry, "title", position),
                authors = stringList(required("authors"), position, "authors"),
                tags = stringList(required("tags"), position, "tags").toSet(),
                status = BookStatus.parse(requiredString(entry, "status", position)),
                rating = optionalLong(entry, "rating")?.let { Rating.of(it.toInt()) },
                pages = optionalLong(entry, "pages")?.toInt(),
                notes = decodeNotes(required("notes"), position),
                addedAt = instant(requiredString(entry, "addedAt", position), position),
                startedAt = optionalString(entry, "startedAt")?.let { instant(it, position) },
                finishedAt = optionalString(entry, "finishedAt")?.let { instant(it, position) },
            )
        } catch (exception: AppException) {
            throw AppException.Storage(
                "book #${position + 1} is invalid: ${exception.message}",
                exception,
            )
        } catch (exception: IllegalArgumentException) {
            throw AppException.Storage(
                "book #${position + 1} is invalid: ${exception.message}",
                exception,
            )
        }
    }

    private fun decodeNotes(value: JsonValue, position: Int): List<Note> {
        val array = value as? JsonValue.JsonArray
            ?: throw AppException.Storage("book #${position + 1} has a non-array 'notes'")
        return array.values.map { note ->
            val entry = note as? JsonValue.JsonObject
                ?: throw AppException.Storage("book #${position + 1} has a malformed note")
            Note(
                text = requiredString(entry, "text", position),
                createdAt = instant(requiredString(entry, "createdAt", position), position),
            )
        }
    }

    private fun requiredString(entry: JsonValue.JsonObject, key: String, position: Int): String {
        val value = entry[key] ?: throw AppException.Storage("book #${position + 1} is missing '$key'")
        return (value as? JsonValue.JsonString)?.value
            ?: throw AppException.Storage("book #${position + 1} has a non-string '$key'")
    }

    private fun optionalString(entry: JsonValue.JsonObject, key: String): String? = when (val value = entry[key]) {
        null, JsonValue.JsonNull -> null
        is JsonValue.JsonString -> value.value
        else -> throw AppException.Storage("'$key' must be a string or null")
    }

    private fun optionalLong(entry: JsonValue.JsonObject, key: String): Long? = when (val value = entry[key]) {
        null, JsonValue.JsonNull -> null
        is JsonValue.JsonNumber -> value.value
        else -> throw AppException.Storage("'$key' must be an integer or null")
    }

    private fun stringList(value: JsonValue, position: Int, key: String): List<String> {
        val array = value as? JsonValue.JsonArray
            ?: throw AppException.Storage("book #${position + 1} has a non-array '$key'")
        return array.values.map { item ->
            (item as? JsonValue.JsonString)?.value
                ?: throw AppException.Storage("book #${position + 1} has a non-string entry in '$key'")
        }
    }

    private fun instant(text: String, position: Int): Instant = try {
        Instant.parse(text)
    } catch (exception: DateTimeParseException) {
        throw AppException.Storage(
            "book #${position + 1} has an unreadable timestamp '$text'",
            exception,
        )
    }

    /** The `--format json` rendering of a list of books: a plain array, no envelope. */
    fun encodeArray(books: List<Book>): String =
        JsonValue.JsonArray(books.map(::encodeBook)).toJsonText()

    /** The `--format json` rendering of `stats`. */
    fun encodeStats(stats: LibraryStats): String {
        val statuses = JsonValue.JsonObject(
            stats.byStatus.entries.associate { it.key.token to JsonValue.JsonNumber(it.value.toLong()) },
        )
        val tags = JsonValue.JsonArray(
            stats.topTags.map { (tag, count) ->
                JsonValue.JsonObject(
                    linkedMapOf(
                        "tag" to JsonValue.JsonString(tag),
                        "books" to JsonValue.JsonNumber(count.toLong()),
                    ),
                )
            },
        )
        val months = JsonValue.JsonObject(
            stats.additionsByMonth.entries.associate {
                it.key.toString() to JsonValue.JsonNumber(it.value.toLong())
            },
        )
        val root = JsonValue.JsonObject(
            linkedMapOf(
                "total" to JsonValue.JsonNumber(stats.total.toLong()),
                "open" to JsonValue.JsonNumber(stats.openCount.toLong()),
                "finished" to JsonValue.JsonNumber(stats.finishedCount.toLong()),
                "byStatus" to statuses,
                "averageRating" to (
                    stats.averageRating?.let { JsonValue.JsonNumber(it.toLong()) } ?: JsonValue.JsonNull
                    ),
                "ratedCount" to JsonValue.JsonNumber(stats.ratedCount.toLong()),
                "topTags" to tags,
                "additionsByMonth" to months,
            ),
        )
        return root.toJsonText()
    }
}

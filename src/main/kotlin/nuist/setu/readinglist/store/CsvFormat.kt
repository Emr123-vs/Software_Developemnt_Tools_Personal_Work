package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.Rating

/** One line of a CSV exchange file, before domain validation. */
data class CsvRecord(
    val line: Int,
    val isbn: String,
    val title: String,
    val authors: List<String>,
    val tags: Set<String>,
    val status: BookStatus,
    val rating: Rating?,
    val pages: Int?,
)

/**
 * RFC 4180-style CSV exchange, used for `import` and `export`.
 *
 * The format is deliberately the same one a spreadsheet produces, so that the shelf can be
 * edited outside the tool. Parsing is hand-written because a quoted field may contain the
 * separator, a newline and a doubled quote, and a naive `split(",")` corrupts all three.
 */
object CsvFormat {

    private const val SEPARATOR = ','
    private const val QUOTE = '"'
    private val HEADER = listOf("isbn", "title", "authors", "tags", "status", "rating", "pages")
    private const val AUTHOR_SEPARATOR = ';'
    private const val TAG_SEPARATOR = ' '

    fun encode(books: List<Book>): String = buildString {
        append(HEADER.joinToString(SEPARATOR.toString()))
        append("\r\n")
        books.forEach { book ->
            append(
                row(
                    book.isbn.digits,
                    book.title,
                    book.authors.joinToString(AUTHOR_SEPARATOR.toString()),
                    book.tags.sorted().joinToString(TAG_SEPARATOR.toString()),
                    book.status.token,
                    book.rating?.stars?.toString() ?: "",
                    book.pages?.toString() ?: "",
                ),
            )
            append("\r\n")
        }
    }

    fun parse(text: String): List<CsvRecord> {
        val rows = splitRows(text)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        val missing = HEADER.filter { it !in header }
        if (missing.isNotEmpty()) {
            throw AppException.Invalid(
                "CSV is missing the column(s) ${missing.joinToString()}; expected ${HEADER.joinToString()}",
            )
        }
        val positions = HEADER.associateWith { header.indexOf(it) }
        return rows.drop(1)
            .withIndex()
            .filter { (_, cells) -> cells.any { it.isNotBlank() } }
            .map { (index, cells) -> toRecord(index + 2, cells, positions) }
    }

    private fun toRecord(line: Int, cells: List<String>, positions: Map<String, Int>): CsvRecord {
        fun cell(name: String): String {
            val position = positions.getValue(name)
            return cells.getOrNull(position)?.trim().orEmpty()
        }

        val status = if (cell("status").isEmpty()) BookStatus.TO_READ else BookStatus.parse(cell("status"))
        val rating = cell("rating").takeIf { it.isNotEmpty() }?.let {
            val stars = it.toIntOrNull() ?: throw AppException.Invalid("line $line: rating '$it' is not a number")
            Rating.of(stars)
        }
        val pages = cell("pages").takeIf { it.isNotEmpty() }?.let {
            it.toIntOrNull() ?: throw AppException.Invalid("line $line: page count '$it' is not a number")
        }
        return CsvRecord(
            line = line,
            isbn = cell("isbn"),
            title = cell("title"),
            authors = cell("authors").split(AUTHOR_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() },
            tags = cell("tags").split(TAG_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            status = status,
            rating = rating,
            pages = pages,
        )
    }

    private fun row(vararg values: String): String = values.joinToString(SEPARATOR.toString()) { escape(it) }

    private fun escape(value: String): String =
        if (needsQuoting(value)) {
            QUOTE + value.replace(QUOTE.toString(), "$QUOTE$QUOTE") + QUOTE
        } else {
            value
        }

    private fun needsQuoting(value: String): Boolean = value.any { character ->
        character == SEPARATOR || character == QUOTE || character.isLineBreak()
    }

    private fun Char.isLineBreak(): Boolean = this == '\n' || this == '\r'

    /** Splits the document into rows of cells, honouring quoted fields that contain line breaks. */
    private fun splitRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var cells = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val character = text[index]
            when {
                quoted -> when {
                    character == QUOTE && index + 1 < text.length && text[index + 1] == QUOTE -> {
                        cell.append(QUOTE)
                        index++
                    }
                    character == QUOTE -> quoted = false
                    else -> cell.append(character)
                }
                character == QUOTE -> quoted = true
                character == SEPARATOR -> {
                    cells.add(cell.toString())
                    cell.setLength(0)
                }
                character == '\n' -> {
                    cells.add(cell.toString().trimEnd('\r'))
                    cell.setLength(0)
                    rows.add(cells)
                    cells = ArrayList()
                }
                else -> cell.append(character)
            }
            index++
        }
        if (quoted) throw AppException.Invalid("CSV ends inside a quoted field")
        if (cell.isNotEmpty() || cells.isNotEmpty()) {
            cells.add(cell.toString().trimEnd('\r'))
            rows.add(cells)
        }
        return rows
    }
}

package nuist.setu.readinglist.cli

import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.LibraryStats
import nuist.setu.readinglist.store.LibraryCodec
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * All user-visible output in one place, so that the JSON and the table renderings of the
 * same data cannot drift apart and so that the runner stays free of formatting details.
 */
class Renderer(private val out: Appendable) {

    fun line(text: String = "") {
        out.append(text).append('\n')
    }

    fun books(books: List<Book>, format: OutputFormat, emptyMessage: String = "no books match") {
        if (format == OutputFormat.JSON) {
            out.append(LibraryCodec.encodeArray(books)).append('\n')
            return
        }
        if (books.isEmpty()) {
            line(emptyMessage)
            return
        }
        val headers = listOf("#", "ID", "TITLE", "AUTHORS", "STATUS", "RATING", "TAGS")
        val rows = books.mapIndexed { index, book ->
            listOf(
                (index + 1).toString(),
                book.id.value.take(ID_PREVIEW),
                truncate(book.title, TITLE_WIDTH),
                truncate(book.authors.joinToString(", "), AUTHOR_WIDTH),
                book.status.token,
                book.rating?.let { "${it.stars}/5" } ?: "-",
                truncate(book.tags.sorted().joinToString(","), TAG_WIDTH),
            )
        }
        line(table(headers, rows))
    }

    fun book(book: Book, format: OutputFormat) {
        if (format == OutputFormat.JSON) {
            out.append(LibraryCodec.encodeArray(listOf(book))).append('\n')
            return
        }
        val rows = listOf(
            "id" to book.id.value,
            "title" to book.title,
            "authors" to book.authors.joinToString("; "),
            "isbn" to book.isbn.formatted(),
            "status" to book.status.token,
            "rating" to (book.rating?.let { "${it.stars}/5" } ?: "not rated"),
            "pages" to (book.pages?.toString() ?: "unknown"),
            "tags" to if (book.tags.isEmpty()) "-" else book.tags.sorted().joinToString(", "),
            "added" to date(book.addedAt),
            "started" to (book.startedAt?.let(::date) ?: "-"),
            "finished" to (book.finishedAt?.let(::date) ?: "-"),
        )
        val width = rows.maxOf { it.first.length }
        rows.forEach { (label, value) ->
            line("${label.padEnd(width)} : $value")
        }
        line()
        line("notes (${book.notes.size}):")
        if (book.notes.isEmpty()) {
            line("  (none)")
        } else {
            book.notes.forEach { note -> line("  - ${date(note.createdAt)}: ${note.text}") }
        }
    }

    fun stats(stats: LibraryStats, format: OutputFormat) {
        if (format == OutputFormat.JSON) {
            out.append(LibraryCodec.encodeStats(stats)).append('\n')
            return
        }
        line("books      : ${stats.total} (${stats.openCount} open, ${stats.finishedCount} finished)")
        line("by status  : " + stats.byStatus.entries.joinToString(", ") { "${it.key.token}=${it.value}" })
        line(
            "ratings    : " + (
                stats.averageRating
                    ?.let { "average %.2f over %d rated".format(it, stats.ratedCount) }
                    ?: "nothing rated yet"
                ),
        )
        line("top tags   : " + if (stats.topTags.isEmpty()) "-" else "")
        stats.topTags.forEach { (tag, count) -> line("  - $tag ($count)") }
        line("added by   :")
        if (stats.additionsByMonth.isEmpty()) {
            line("  (empty shelf)")
        } else {
            stats.additionsByMonth.forEach { (month, count) ->
                line("  - $month: $count")
            }
        }
    }

    fun suggestions(prefix: String, completions: List<String>) {
        if (completions.isEmpty()) {
            line("no suggestion for '$prefix'")
            return
        }
        line("did you mean: ${completions.joinToString(", ")}")
    }

    fun queue(books: List<Book>, format: OutputFormat) {
        if (books.isEmpty()) {
            line("the reading queue is empty")
            return
        }
        books(books, format, emptyMessage = "the reading queue is empty")
    }

    fun message(text: String) {
        line(text)
    }

    fun version() {
        line("readinglist $VERSION")
        line("Kotlin 2.0.21, JVM 17")
    }

    fun help(topic: String?) {
        val text = topic?.let { HelpText.forCommand(it) } ?: HelpText.overview()
        line(text)
    }

    private fun table(headers: List<String>, rows: List<List<String>>): String {
        val widths = headers.indices.map { column ->
            maxOf(headers[column].length, rows.maxOfOrNull { it[column].length } ?: 0)
        }
        val builder = StringBuilder()
        builder.append(renderRow(headers, widths)).append('\n')
        builder.append(widths.joinToString("-+-") { "-".repeat(it) }).append('\n')
        rows.forEach { row -> builder.append(renderRow(row, widths)).append('\n') }
        builder.setLength(builder.length - 1)
        return builder.toString()
    }

    private fun renderRow(cells: List<String>, widths: List<Int>): String =
        cells.mapIndexed { index, cell -> cell.padEnd(widths[index]) }.joinToString(" | ")

    private fun truncate(text: String, width: Int): String =
        if (text.length <= width) text else text.take(width - 3) + "..."

    private fun date(instant: java.time.Instant): String = DATE_FORMAT.format(instant.atZone(ZoneOffset.UTC))

    companion object {
        const val VERSION = "1.0.0"
        private const val ID_PREVIEW = 8
        private const val TITLE_WIDTH = 38
        private const val AUTHOR_WIDTH = 26
        private const val TAG_WIDTH = 24
        private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    }
}

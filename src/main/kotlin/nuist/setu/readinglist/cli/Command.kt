package nuist.setu.readinglist.cli

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.QueueOrder
import nuist.setu.readinglist.domain.Rating
import java.nio.file.Path

/** Output format selected with `--format`. */
enum class OutputFormat(val token: String) {
    TABLE("table"),
    JSON("json"),
    ;

    companion object {
        fun parse(token: String): OutputFormat = entries.firstOrNull { it.token == token.trim().lowercase() }
            ?: throw AppException.Usage("unknown format '$token'; expected 'table' or 'json'")
    }
}

/** Sort order for `list`. */
enum class SortOrder(val token: String) {
    ADDED("added"),
    TITLE("title"),
    RATING("rating"),
    PAGES("pages"),
    ;

    companion object {
        fun parse(token: String): SortOrder = entries.firstOrNull { it.token == token.trim().lowercase() }
            ?: throw AppException.Usage(
                "unknown sort order '$token'; expected one of ${entries.joinToString { it.token }}",
            )
    }
}

/** Every action the application can perform. Parsing produces one of these; nothing else runs. */
sealed interface Command {

    val name: String

    data class Add(
        val isbn: String,
        val title: String,
        val authors: List<String>,
        val tags: Set<String>,
        val pages: Int?,
    ) : Command {
        override val name: String get() = "add"
    }

    data class ListBooks(
        val status: BookStatus?,
        val tag: String?,
        val sort: SortOrder,
        val limit: Int?,
    ) : Command {
        override val name: String get() = "list"
    }

    data class Show(val reference: String) : Command {
        override val name: String get() = "show"
    }

    data class Start(val reference: String) : Command {
        override val name: String get() = "start"
    }

    data class Finish(val reference: String, val rating: Rating?) : Command {
        override val name: String get() = "finish"
    }

    data class Abandon(val reference: String) : Command {
        override val name: String get() = "abandon"
    }

    data class Rate(val reference: String, val rating: Rating) : Command {
        override val name: String get() = "rate"
    }

    data class Note(val reference: String, val text: String) : Command {
        override val name: String get() = "note"
    }

    data class Tags(val reference: String, val add: Set<String>, val remove: Set<String>) : Command {
        override val name: String get() = "tag"
    }

    data class Search(val query: String, val suggest: Boolean) : Command {
        override val name: String get() = "search"
    }

    data class Queue(val order: QueueOrder, val limit: Int?) : Command {
        override val name: String get() = "queue"
    }

    data object Stats : Command {
        override val name: String get() = "stats"
    }

    data class Recent(val limit: Int) : Command {
        override val name: String get() = "recent"
    }

    data class Import(val file: Path) : Command {
        override val name: String get() = "import"
    }

    data class Export(val file: Path) : Command {
        override val name: String get() = "export"
    }

    data class Remove(val reference: String, val confirmed: Boolean) : Command {
        override val name: String get() = "remove"
    }

    data class Help(val topic: String?) : Command {
        override val name: String get() = "help"
    }

    data object Version : Command {
        override val name: String get() = "version"
    }
}

/** A parsed command line: the command plus the options that apply to every command. */
data class Invocation(
    val command: Command,
    val dataFile: Path?,
    val format: OutputFormat,
)

/**
 * Turns raw tokens into an [Invocation].
 *
 * Each command declares exactly which options it accepts, so an option accepted by `add`
 * is rejected by `list` rather than ignored. This is what makes the parser worth testing
 * directly: every rule is a pure function of the token list.
 */
object CommandParser {

    private val GLOBAL_OPTIONS = setOf("data", "format")
    private val GLOBAL_FLAGS = setOf("help", "version")

    private const val MAX_LIMIT = 500

    fun parse(argv: List<String>): Invocation {
        if (argv.isEmpty()) return Invocation(Command.Help(null), null, OutputFormat.TABLE)
        val arguments = RawArguments.parse(argv)
        val dataFile = arguments.value("data")?.let { Path.of(it) }
        val format = arguments.value("format")?.let(OutputFormat::parse) ?: OutputFormat.TABLE
        if ("version" in arguments.flags) return Invocation(Command.Version, dataFile, format)
        if ("help" in arguments.flags) {
            return Invocation(Command.Help(arguments.positionals.firstOrNull()), dataFile, format)
        }
        val name = arguments.positionals.firstOrNull()
            ?: throw AppException.Usage("no command given; run 'readinglist help' for the list of commands")
        val command = when (name) {
            "add" -> parseAdd(arguments)
            "list" -> parseList(arguments)
            "show" -> Command.Show(referenceCommand(arguments, "show"))
            "start" -> Command.Start(referenceCommand(arguments, "start"))
            "finish" -> parseFinish(arguments)
            "abandon" -> Command.Abandon(referenceCommand(arguments, "abandon"))
            "rate" -> parseRate(arguments)
            "note" -> parseNote(arguments)
            "tag" -> parseTags(arguments)
            "search" -> parseSearch(arguments)
            "queue" -> parseQueue(arguments)
            "stats" -> {
                allow(arguments, "stats", emptySet())
                requirePositionals(arguments, "stats", 0)
                Command.Stats
            }
            "recent" -> parseRecent(arguments)
            "import" -> Command.Import(singlePath(arguments, "import"))
            "export" -> Command.Export(singlePath(arguments, "export"))
            "remove" -> parseRemove(arguments)
            "help" -> Command.Help(arguments.positionals.getOrNull(1))
            "version" -> Command.Version
            else -> throw AppException.Usage("unknown command '$name'; run 'readinglist help'")
        }
        return Invocation(command, dataFile, format)
    }

    private fun parseAdd(arguments: RawArguments): Command {
        allow(arguments, "add", setOf("title", "author", "isbn", "tag", "pages"))
        requirePositionals(arguments, "add", 0)
        val title = arguments.require("title")
        val isbn = arguments.require("isbn")
        val authors = arguments.values("author").map { it.trim() }.filter { it.isNotEmpty() }
        if (authors.isEmpty()) throw AppException.Usage("option --author is required (repeat it for several authors)")
        return Command.Add(
            isbn = isbn,
            title = title,
            authors = authors,
            tags = arguments.values("tag").map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            pages = arguments.integer("pages"),
        )
    }

    private fun parseList(arguments: RawArguments): Command {
        allow(arguments, "list", setOf("status", "tag", "sort", "limit"))
        requirePositionals(arguments, "list", 0)
        return Command.ListBooks(
            status = arguments.value("status")?.let(BookStatus::parse),
            tag = arguments.value("tag"),
            sort = arguments.value("sort")?.let(SortOrder::parse) ?: SortOrder.ADDED,
            limit = limit(arguments),
        )
    }

    private fun parseFinish(arguments: RawArguments): Command {
        allow(arguments, "finish", setOf("rating"))
        val reference = singleReference(arguments, "finish")
        val rating = arguments.value("rating")?.let { raw ->
            Rating.of(raw.toIntOrNull() ?: throw AppException.Usage("option --rating expects a whole number"))
        }
        return Command.Finish(reference, rating)
    }

    private fun parseRate(arguments: RawArguments): Command {
        allow(arguments, "rate", setOf("stars"))
        val reference = singleReference(arguments, "rate")
        val stars = arguments.integer("stars") ?: throw AppException.Usage("option --stars is required")
        return Command.Rate(reference, Rating.of(stars))
    }

    private fun parseNote(arguments: RawArguments): Command {
        allow(arguments, "note", setOf("text"))
        val reference = singleReference(arguments, "note")
        val text = arguments.require("text")
        return Command.Note(reference, text)
    }

    private fun parseTags(arguments: RawArguments): Command {
        allow(arguments, "tag", setOf("add", "remove"))
        val reference = singleReference(arguments, "tag")
        val add = arguments.values("add").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val remove = arguments.values("remove").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (add.isEmpty() && remove.isEmpty()) {
            throw AppException.Usage("give at least one --add or --remove for 'tag'")
        }
        if (add.intersect(remove).isNotEmpty()) {
            throw AppException.Usage("the same tag cannot be added and removed in one command")
        }
        return Command.Tags(reference, add, remove)
    }

    private fun parseSearch(arguments: RawArguments): Command {
        allow(arguments, "search", setOf("limit"), setOf("suggest"))
        if (arguments.positionals.size < 2) {
            throw AppException.Usage("'search' needs a query, for example: search 'clean code'")
        }
        val query = arguments.positionals.drop(1).joinToString(" ")
        return Command.Search(query, "suggest" in arguments.flags)
    }

    private fun parseQueue(arguments: RawArguments): Command {
        allow(arguments, "queue", setOf("by", "limit"))
        requirePositionals(arguments, "queue", 0)
        return Command.Queue(
            order = arguments.value("by")?.let(QueueOrder::parse) ?: QueueOrder.PRIORITY,
            limit = limit(arguments),
        )
    }

    private fun parseRecent(arguments: RawArguments): Command {
        allow(arguments, "recent", setOf("limit"))
        requirePositionals(arguments, "recent", 0)
        return Command.Recent(limit(arguments) ?: DEFAULT_RECENT)
    }

    private fun parseRemove(arguments: RawArguments): Command {
        allow(arguments, "remove", emptySet(), setOf("yes"))
        val reference = singleReference(arguments, "remove")
        return Command.Remove(reference, "yes" in arguments.flags)
    }

    private fun limit(arguments: RawArguments): Int? {
        val limit = arguments.integer("limit") ?: return null
        if (limit <= 0) throw AppException.Usage("option --limit must be positive, was $limit")
        return limit.coerceAtMost(MAX_LIMIT)
    }

    private fun singleReference(arguments: RawArguments, command: String): String {
        requirePositionals(arguments, command, 1)
        return arguments.positionals[1].trim()
    }

    /** A command that takes exactly one book reference and no options of its own. */
    private fun referenceCommand(arguments: RawArguments, command: String): String {
        allow(arguments, command, emptySet())
        return singleReference(arguments, command)
    }

    private fun singlePath(arguments: RawArguments, command: String): Path {
        allow(arguments, command, emptySet())
        requirePositionals(arguments, command, 1)
        val raw = arguments.positionals[1]
        if (raw.isBlank()) throw AppException.Usage("'$command' needs a file path")
        return Path.of(raw)
    }

    private fun requirePositionals(arguments: RawArguments, command: String, expected: Int) {
        val count = arguments.positionals.size - 1
        if (count < expected) {
            throw AppException.Usage("'$command' expects $expected argument(s), got $count")
        }
        if (count > expected) {
            throw AppException.Usage(
                "'$command' expects $expected argument(s), got $count: " +
                    arguments.positionals.drop(1 + expected).joinToString(" "),
            )
        }
    }

    private fun allow(
        arguments: RawArguments,
        command: String,
        options: Set<String>,
        flags: Set<String> = emptySet(),
    ) {
        arguments.rejectUnknown(options + GLOBAL_OPTIONS, flags + GLOBAL_FLAGS, command)
    }

    private const val DEFAULT_RECENT = 5
}

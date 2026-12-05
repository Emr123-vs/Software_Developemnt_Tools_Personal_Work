package nuist.setu.readinglist.cli

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import nuist.setu.readinglist.domain.ExitCode
import nuist.setu.readinglist.domain.Isbn
import nuist.setu.readinglist.domain.Library
import nuist.setu.readinglist.store.CsvFormat
import nuist.setu.readinglist.store.JsonFileStore
import nuist.setu.readinglist.store.LibraryStore
import java.io.IOException
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import kotlin.system.exitProcess

/** Entry point. It contains no logic beyond wiring the runner to the process streams. */
fun main(args: Array<String>) {
    exitProcess(CliRunner(System.out, System.err).run(args.toList()))
}

/**
 * The application shell: parse, load, act, save, report.
 *
 * Every expected failure is an [AppException] carrying an exit code; anything else is a
 * defect and is allowed to escape so that it is not mistaken for a user error. The runner
 * is constructed with streams and a clock so that the whole CLI can be exercised in tests
 * without spawning a process.
 */
class CliRunner(
    private val out: PrintStream,
    private val err: PrintStream,
    private val clock: Clock = Clock.systemUTC(),
    private val storeFactory: (Path) -> LibraryStore = { JsonFileStore(it) },
) {

    fun run(argv: List<String>): Int {
        val renderer = Renderer(out)
        return try {
            val invocation = CommandParser.parse(argv)
            when (val command = invocation.command) {
                is Command.Help -> {
                    renderer.help(command.topic)
                    ExitCode.OK.code
                }
                is Command.Version -> {
                    renderer.version()
                    ExitCode.OK.code
                }
                else -> execute(invocation, renderer)
            }
        } catch (exception: AppException) {
            err.println("error: ${exception.message}")
            if (exception.exitCode == ExitCode.USAGE) {
                err.println("run 'readinglist help' for usage")
            }
            exception.exitCode.code
        }
    }

    private fun execute(invocation: Invocation, renderer: Renderer): Int {
        val store = storeFactory(invocation.dataFile ?: defaultLibraryFile())
        val library = Library(clock)
        library.loadAll(store.load())
        return when (val command = invocation.command) {
            is Command.Add -> {
                val book = library.add(
                    isbn = Isbn.parse(command.isbn),
                    title = command.title,
                    authors = command.authors,
                    tags = command.tags,
                    pages = command.pages,
                )
                store.save(library.snapshot())
                renderer.message("added '${book.title}' (${book.id.value.take(ID_PREVIEW)})")
                ExitCode.OK.code
            }
            is Command.ListBooks -> {
                val books = sort(library.list(command.status, command.tag), command.sort)
                    .let { if (command.limit == null) it else it.take(command.limit) }
                renderer.books(books, invocation.format)
                ExitCode.OK.code
            }
            is Command.Show -> {
                val book = library.resolve(command.reference)
                library.touch(book.id)
                renderer.book(book, invocation.format)
                ExitCode.OK.code
            }
            is Command.Start -> report(renderer, library.start(command.reference), "started", store, library)
            is Command.Finish -> report(
                renderer,
                library.finish(command.reference, command.rating),
                "finished",
                store,
                library,
            )
            is Command.Abandon -> report(renderer, library.abandon(command.reference), "abandoned", store, library)
            is Command.Rate -> report(
                renderer,
                library.rate(command.reference, command.rating),
                "rated ${command.rating.stars}/5",
                store,
                library,
            )
            is Command.Note -> report(
                renderer,
                library.addNote(command.reference, command.text),
                "noted",
                store,
                library,
            )
            is Command.Tags -> {
                var book = library.resolve(command.reference)
                if (command.add.isNotEmpty()) book = library.addTags(book.id.value, command.add)
                if (command.remove.isNotEmpty()) book = library.removeTags(book.id.value, command.remove)
                store.save(library.snapshot())
                renderer.message("tags of '${book.title}': ${tagsOf(book)}")
                ExitCode.OK.code
            }
            is Command.Search -> {
                val matches = library.search(command.query)
                if (command.suggest) {
                    renderer.suggestions(command.query, library.suggest(command.query))
                }
                renderer.books(matches, invocation.format, "nothing matches '${command.query}'")
                ExitCode.OK.code
            }
            is Command.Queue -> {
                renderer.queue(library.queue(command.order, command.limit), invocation.format)
                ExitCode.OK.code
            }
            is Command.Stats -> {
                renderer.stats(library.stats(), invocation.format)
                ExitCode.OK.code
            }
            is Command.Recent -> {
                renderer.books(library.recentBooks(command.limit), invocation.format, "nothing looked at yet")
                ExitCode.OK.code
            }
            is Command.Import -> importFile(command.file, library, renderer, store)
            is Command.Export -> exportFile(command.file, library, renderer)
            is Command.Remove -> remove(command, library, renderer, store)
            is Command.Help, is Command.Version -> ExitCode.OK.code
        }
    }

    private fun report(
        renderer: Renderer,
        book: Book,
        verb: String,
        store: LibraryStore,
        library: Library,
    ): Int {
        store.save(library.snapshot())
        renderer.message("$verb '${book.title}' (${book.status.token})")
        return ExitCode.OK.code
    }

    private fun remove(
        command: Command.Remove,
        library: Library,
        renderer: Renderer,
        store: LibraryStore,
    ): Int {
        if (!command.confirmed) {
            throw AppException.Usage("refusing to delete without --yes")
        }
        val book = library.remove(command.reference)
        store.save(library.snapshot())
        renderer.message("removed '${book.title}'")
        return ExitCode.OK.code
    }

    private fun importFile(
        file: Path,
        library: Library,
        renderer: Renderer,
        store: LibraryStore,
    ): Int {
        if (!Files.exists(file)) {
            throw AppException.Storage("cannot read $file: no such file")
        }
        val text = try {
            Files.readString(file, StandardCharsets.UTF_8)
        } catch (exception: IOException) {
            throw AppException.Storage("cannot read $file: ${exception.message}", exception)
        }
        val records = CsvFormat.parse(text)
        var added = 0
        val skipped = ArrayList<String>()
        records.forEach { record ->
            val isbn = try {
                Isbn.parse(record.isbn)
            } catch (exception: AppException.Invalid) {
                throw AppException.Invalid("line ${record.line}: ${exception.message}", exception)
            }
            if (library.findByIsbn(isbn) != null) {
                skipped.add(record.title.ifBlank { record.isbn })
                return@forEach
            }
            try {
                library.importBook(
                    isbn = isbn,
                    title = record.title,
                    authors = record.authors,
                    tags = record.tags,
                    pages = record.pages,
                    status = record.status,
                    rating = record.rating,
                )
                added++
            } catch (exception: AppException.Invalid) {
                throw AppException.Invalid("line ${record.line}: ${exception.message}", exception)
            }
        }
        store.save(library.snapshot())
        renderer.message("imported $added book(s) from $file")
        if (skipped.isNotEmpty()) {
            renderer.message("skipped ${skipped.size} already on the shelf: ${skipped.joinToString(", ")}")
        }
        return ExitCode.OK.code
    }

    private fun exportFile(file: Path, library: Library, renderer: Renderer): Int {
        val books = library.all()
        try {
            file.toAbsolutePath().parent?.let { Files.createDirectories(it) }
            Files.writeString(file, CsvFormat.encode(books), StandardCharsets.UTF_8)
        } catch (exception: IOException) {
            throw AppException.Storage("cannot write $file: ${exception.message}", exception)
        }
        renderer.message("exported ${books.size} book(s) to $file")
        return ExitCode.OK.code
    }

    private fun sort(books: List<Book>, order: SortOrder): List<Book> = when (order) {
        SortOrder.ADDED -> books.sortedByDescending { it.addedAt }
        SortOrder.TITLE -> books.sortedBy { it.title.lowercase() }
        SortOrder.RATING -> books.sortedWith(
            compareByDescending<Book> { it.rating?.stars ?: 0 }.thenBy { it.title.lowercase() },
        )
        SortOrder.PAGES -> books.sortedWith(
            compareBy<Book> { it.pages ?: Int.MAX_VALUE }.thenBy { it.title.lowercase() },
        )
    }

    private fun tagsOf(book: Book): String =
        if (book.tags.isEmpty()) "(none)" else book.tags.sorted().joinToString(", ")

    companion object {
        private const val ID_PREVIEW = 8

        /** `READINGLIST_HOME` wins, then the user's home directory. */
        fun defaultLibraryFile(): Path {
            val home = System.getenv("READINGLIST_HOME")?.takeIf { it.isNotBlank() }
                ?: System.getProperty("user.home")
            return Path.of(home, ".readinglist", "library.json")
        }
    }
}

package nuist.setu.readinglist.cli

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.BookStatus
import nuist.setu.readinglist.domain.QueueOrder
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommandParserTest {

    private fun parse(vararg tokens: String): Invocation = CommandParser.parse(tokens.toList())

    @Test
    fun `no arguments asks for help`() {
        val invocation = parse()

        assertEquals(Command.Help(null), invocation.command)
        assertEquals(OutputFormat.TABLE, invocation.format)
    }

    @Test
    fun `add collects the title authors tags and page count`() {
        val invocation = parse(
            "add",
            "--title", "Clean Code",
            "--author", "Robert C. Martin",
            "--author", "Bobby Tables",
            "--isbn", "9780132350884",
            "--tag", "craft",
            "--tag", "software",
            "--pages", "464",
        )

        val command = invocation.command as Command.Add
        assertEquals("Clean Code", command.title)
        assertEquals(listOf("Robert C. Martin", "Bobby Tables"), command.authors)
        assertEquals(setOf("craft", "software"), command.tags)
        assertEquals(464, command.pages)
    }

    @Test
    fun `add without an author is rejected`() {
        val failure = assertFailsWith<AppException.Usage> {
            parse("add", "--title", "Clean Code", "--isbn", "9780132350884")
        }

        assertTrue(failure.message!!.contains("--author"))
    }

    @Test
    fun `add without a title is rejected`() {
        assertFailsWith<AppException.Usage> {
            parse("add", "--author", "Martin", "--isbn", "9780132350884")
        }
    }

    @Test
    fun `an option from another command is rejected`() {
        val failure = assertFailsWith<AppException.Usage> {
            parse("add", "--title", "x", "--author", "y", "--isbn", "9780132350884", "--stars", "5")
        }

        assertTrue(failure.message!!.contains("--stars"))
    }

    @Test
    fun `list defaults to sorting by when books were added`() {
        val command = parse("list").command as Command.ListBooks

        assertNull(command.status)
        assertNull(command.tag)
        assertEquals(SortOrder.ADDED, command.sort)
        assertNull(command.limit)
    }

    @Test
    fun `list accepts filters and a sort order`() {
        val command = parse("list", "--status", "reading", "--tag", "craft", "--sort", "rating", "--limit", "3")
            .command as Command.ListBooks

        assertEquals(BookStatus.READING, command.status)
        assertEquals("craft", command.tag)
        assertEquals(SortOrder.RATING, command.sort)
        assertEquals(3, command.limit)
    }

    @Test
    fun `an unknown status is rejected by the domain`() {
        assertFailsWith<AppException.Invalid> { parse("list", "--status", "lost") }
    }

    @Test
    fun `an unknown sort order is rejected`() {
        assertFailsWith<AppException.Usage> { parse("list", "--sort", "colour") }
    }

    @Test
    fun `a limit must be positive and is capped`() {
        assertFailsWith<AppException.Usage> { parse("list", "--limit", "0") }
        assertEquals(500, (parse("list", "--limit", "9999").command as Command.ListBooks).limit)
    }

    @Test
    fun `show takes exactly one reference`() {
        assertEquals(Command.Show("book-1"), parse("show", "book-1").command)
        assertFailsWith<AppException.Usage> { parse("show") }
        assertFailsWith<AppException.Usage> { parse("show", "a", "b") }
    }

    @Test
    fun `finish accepts an optional rating`() {
        assertEquals(Command.Finish("book-1", null), parse("finish", "book-1").command)
        assertEquals(5, (parse("finish", "book-1", "--rating", "5").command as Command.Finish).rating?.stars)
    }

    @Test
    fun `a rating outside the range is rejected`() {
        assertFailsWith<AppException.Invalid> { parse("finish", "book-1", "--rating", "7") }
    }

    @Test
    fun `a non-numeric rating is a usage error`() {
        assertFailsWith<AppException.Usage> { parse("finish", "book-1", "--rating", "five") }
    }

    @Test
    fun `rate requires stars`() {
        assertFailsWith<AppException.Usage> { parse("rate", "book-1") }
        assertEquals(4, (parse("rate", "book-1", "--stars", "4").command as Command.Rate).rating.stars)
    }

    @Test
    fun `note requires text`() {
        assertFailsWith<AppException.Usage> { parse("note", "book-1") }
        assertEquals("good", (parse("note", "book-1", "--text", "good").command as Command.Note).text)
    }

    @Test
    fun `tag needs at least one change`() {
        assertFailsWith<AppException.Usage> { parse("tag", "book-1") }
    }

    @Test
    fun `tag refuses to add and remove the same tag`() {
        val failure = assertFailsWith<AppException.Usage> {
            parse("tag", "book-1", "--add", "craft", "--remove", "craft")
        }

        assertTrue(failure.message!!.contains("same tag"))
    }

    @Test
    fun `tag collects the additions and removals`() {
        val command = parse("tag", "book-1", "--add", "a", "--add", "b", "--remove", "c").command as Command.Tags

        assertEquals(setOf("a", "b"), command.add)
        assertEquals(setOf("c"), command.remove)
    }

    @Test
    fun `search joins its positional terms`() {
        val command = parse("search", "clean", "code").command as Command.Search

        assertEquals("clean code", command.query)
        assertTrue(!command.suggest)
        assertFailsWith<AppException.Usage> { parse("search") }
    }

    @Test
    fun `search accepts the suggest flag`() {
        assertTrue((parse("search", "cle", "--suggest").command as Command.Search).suggest)
    }

    @Test
    fun `queue defaults to priority order`() {
        val command = parse("queue").command as Command.Queue

        assertEquals(QueueOrder.PRIORITY, command.order)
        assertNull(command.limit)
        assertEquals(QueueOrder.PAGES, (parse("queue", "--by", "pages").command as Command.Queue).order)
    }

    @Test
    fun `recent defaults to five books`() {
        assertEquals(5, (parse("recent").command as Command.Recent).limit)
        assertEquals(2, (parse("recent", "--limit", "2").command as Command.Recent).limit)
    }

    @Test
    fun `import and export take a path`() {
        assertEquals(Path.of("shelf.csv"), (parse("import", "shelf.csv").command as Command.Import).file)
        assertEquals(Path.of("out.csv"), (parse("export", "out.csv").command as Command.Export).file)
        assertFailsWith<AppException.Usage> { parse("import") }
    }

    @Test
    fun `remove insists on confirmation`() {
        assertEquals(Command.Remove("book-1", false), parse("remove", "book-1").command)
        assertEquals(Command.Remove("book-1", true), parse("remove", "book-1", "--yes").command)
    }

    @Test
    fun `stats takes no arguments`() {
        assertEquals(Command.Stats, parse("stats").command)
        assertFailsWith<AppException.Usage> { parse("stats", "extra") }
    }

    @Test
    fun `the global data option selects another library`() {
        val invocation = parse("--data", "other.json", "list")

        assertEquals(Path.of("other.json"), invocation.dataFile)
        assertEquals(Command.ListBooks(null, null, SortOrder.ADDED, null), invocation.command)
    }

    @Test
    fun `the global format option is accepted before or after the command`() {
        assertEquals(OutputFormat.JSON, parse("--format", "json", "list").format)
        assertEquals(OutputFormat.JSON, parse("list", "--format", "json").format)
        assertFailsWith<AppException.Usage> { parse("list", "--format", "yaml") }
    }

    @Test
    fun `the help flag names a topic`() {
        assertEquals(Command.Help("add"), parse("--help", "add").command)
        assertEquals(Command.Help(null), parse("help").command)
        assertEquals(Command.Help("list"), parse("help", "list").command)
    }

    @Test
    fun `the version flag wins over the command`() {
        assertEquals(Command.Version, parse("--version").command)
        assertEquals(Command.Version, parse("version").command)
    }

    @Test
    fun `an unknown command is rejected with a pointer to help`() {
        val failure = assertFailsWith<AppException.Usage> { parse("borrow", "book-1") }

        assertTrue(failure.message!!.contains("unknown command"))
    }

    @Test
    fun `extra positionals are rejected with the offending text`() {
        val failure = assertFailsWith<AppException.Usage> { parse("start", "book-1", "book-2") }

        assertTrue(failure.message!!.contains("book-2"))
    }
}

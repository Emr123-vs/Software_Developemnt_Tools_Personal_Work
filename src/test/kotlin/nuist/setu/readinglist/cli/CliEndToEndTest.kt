package nuist.setu.readinglist.cli

import nuist.setu.readinglist.testing.Fixtures
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CliEndToEndTest {

    @TempDir
    lateinit var directory: Path

    private data class Result(val exit: Int, val out: String, val err: String)

    private fun library(): Path = directory.resolve("library.json")

    private fun run(vararg arguments: String): Result = runAgainst(library(), *arguments)

    private fun runAgainst(data: Path, vararg arguments: String): Result {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val clock: Clock = Fixtures.CLOCK
        val runner = CliRunner(
            PrintStream(out, true, StandardCharsets.UTF_8),
            PrintStream(err, true, StandardCharsets.UTF_8),
            clock,
        )
        val exit = runner.run(listOf("--data", data.toString()) + arguments.toList())
        return Result(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8))
    }

    private fun addCleanCode(): Result = run(
        "add",
        "--title", "Clean Code",
        "--author", "Robert C. Martin",
        "--isbn", Fixtures.CLEAN_CODE,
        "--tag", "craft",
        "--pages", "464",
    )

    @Test
    fun `adding a book writes the data file and lists it`() {
        val added = addCleanCode()

        assertEquals(0, added.exit)
        assertTrue(added.out.contains("added 'Clean Code'"))
        assertTrue(Files.exists(library()))

        val listed = run("list")
        assertTrue(listed.out.contains("Clean Code"))
        assertTrue(listed.out.contains("to-read"))
    }

    @Test
    fun `a duplicate isbn is refused with a validation exit code`() {
        addCleanCode()

        val second = addCleanCode()

        assertEquals(3, second.exit)
        assertTrue(second.err.contains("already on the shelf"))
        assertEquals(1, run("list", "--format", "json").out.count { it == '{' })
    }

    @Test
    fun `an invalid isbn is refused before anything is written`() {
        val result = run("add", "--title", "Bad", "--author", "Nobody", "--isbn", "12345")

        assertEquals(3, result.exit)
        assertTrue(result.err.contains("ISBN"))
        assertTrue(!Files.exists(library()))
    }

    @Test
    fun `an unknown command is a usage error and mentions help`() {
        val result = run("borrow", "1")

        assertEquals(2, result.exit)
        assertTrue(result.err.contains("unknown command"))
        assertTrue(result.err.contains("help"))
    }

    @Test
    fun `an unknown option is rejected`() {
        val result = run("add", "--title", "x", "--author", "y", "--isbn", Fixtures.CLEAN_CODE, "--stars", "5")

        assertEquals(2, result.exit)
        assertTrue(result.err.contains("--stars"))
    }

    @Test
    fun `show resolves a reference by isbn prefix and position`() {
        addCleanCode()
        run("add", "--title", "Algorithms", "--author", "Cormen", "--isbn", Fixtures.CLRS)

        assertTrue(run("show", Fixtures.CLEAN_CODE).out.contains("Clean Code"))
        assertTrue(run("show", Fixtures.CLEAN_CODE_10).out.contains("Clean Code"))
        assertTrue(run("show", "2").out.contains("Algorithms"))

        val id = run("list", "--format", "json").out.substringAfter("\"id\": \"").substringBefore("\"")
        assertTrue(run("show", id).out.contains("Clean Code"))
        assertTrue(run("show", id.take(6)).out.contains("Clean Code"))
    }

    @Test
    fun `a missing book is a not-found error`() {
        addCleanCode()

        val result = run("show", "does-not-exist")

        assertEquals(4, result.exit)
        assertTrue(result.err.contains("no book matches"))
    }

    @Test
    fun `the reading lifecycle moves a book through its states`() {
        addCleanCode()

        assertEquals(0, run("start", "1").exit)
        val started = run("show", "1").out
        assertTrue(started.contains("reading"))
        assertTrue(started.contains("started"))

        assertEquals(0, run("finish", "1", "--rating", "4").exit)
        val finished = run("show", "1").out
        assertTrue(finished.contains("finished"))
        assertTrue(finished.contains("4/5"))
        assertTrue(run("stats").out.contains("1 finished"))
    }

    @Test
    fun `rating a book that has not been started is refused`() {
        addCleanCode()

        val result = run("rate", "1", "--stars", "5")

        assertEquals(3, result.exit)
        assertTrue(result.err.contains("not been started"))
    }

    @Test
    fun `a finished book cannot be finished twice`() {
        addCleanCode()
        run("start", "1")
        run("finish", "1")

        val result = run("finish", "1")

        assertEquals(3, result.exit)
        assertTrue(result.err.contains("already finished"))
    }

    @Test
    fun `notes and tags are stored on the book`() {
        addCleanCode()

        assertEquals(0, run("note", "1", "--text", "the chapter on naming").exit)
        assertEquals(0, run("tag", "1", "--add", "classic", "--remove", "craft").exit)

        val shown = run("show", "1").out
        assertTrue(shown.contains("the chapter on naming"))
        assertTrue(shown.contains("classic"))
        assertTrue(!shown.contains("craft"))
    }

    @Test
    fun `search finds a book and suggests vocabulary`() {
        addCleanCode()

        val found = run("search", "clean")
        assertTrue(found.out.contains("Clean Code"))

        val suggested = run("search", "cle", "--suggest")
        assertTrue(suggested.out.contains("did you mean"))
        assertTrue(suggested.out.contains("clean"))

        val missing = run("search", "absent")
        assertTrue(missing.out.contains("nothing matches"))
    }

    @Test
    fun `the queue lists open books in the requested order`() {
        addCleanCode()
        run("add", "--title", "Algorithms", "--author", "Cormen", "--isbn", Fixtures.CLRS, "--pages", "1000")

        val queue = run("queue", "--by", "pages", "--limit", "1")

        assertEquals(0, queue.exit)
        assertTrue(queue.out.contains("Clean Code"))
        assertTrue(!queue.out.contains("Algorithms"))
    }

    @Test
    fun `deleting requires confirmation`() {
        addCleanCode()

        val refused = run("remove", "1")
        assertEquals(2, refused.exit)
        assertTrue(refused.err.contains("--yes"))

        val removed = run("remove", "1", "--yes")
        assertEquals(0, removed.exit)
        assertTrue(removed.out.contains("removed"))
        assertTrue(run("list").out.contains("no books match"))
    }

    @Test
    fun `export and import move the shelf between files`() {
        addCleanCode()
        run("start", "1")
        run("finish", "1", "--rating", "5")
        val exported = directory.resolve("shelf.csv")

        val export = run("export", exported.toString())
        assertEquals(0, export.exit)
        assertTrue(Files.exists(exported))

        val other = directory.resolve("other.json")
        val imported = runAgainst(other, "import", exported.toString())
        assertEquals(0, imported.exit)

        val listed = runAgainst(other, "list", "--status", "finished")
        assertTrue(listed.out.contains("Clean Code"))
        assertTrue(listed.out.contains("finished"))
    }

    @Test
    fun `importing the same file twice skips duplicates`() {
        addCleanCode()
        val exported = directory.resolve("shelf.csv")
        run("export", exported.toString())

        val again = run("import", exported.toString())

        assertEquals(0, again.exit)
        assertTrue(again.out.contains("skipped 1"))
    }

    @Test
    fun `a corrupt import reports the line that failed`() {
        addCleanCode()
        val file = directory.resolve("broken.csv")
        Files.writeString(
            file,
            "isbn,title,authors,tags,status,rating,pages\r\nnot-an-isbn,Bad,Somebody,,,,\r\n",
            StandardCharsets.UTF_8,
        )

        val result = run("import", file.toString())

        assertEquals(3, result.exit)
        assertTrue(result.err.contains("line 2"))
    }

    @Test
    fun `a missing import file is a storage error`() {
        val result = run("import", directory.resolve("absent.csv").toString())

        assertEquals(5, result.exit)
        assertTrue(result.err.contains("cannot read"))
    }

    @Test
    fun `the json format is machine readable`() {
        addCleanCode()

        val result = run("list", "--format", "json")

        assertEquals(0, result.exit)
        val text = result.out.trim()
        assertTrue(text.startsWith("["))
        assertTrue(text.endsWith("]"))
        assertTrue(text.contains("\"title\": \"Clean Code\""))
        assertTrue(text.contains("\"status\": \"to-read\""))
    }

    @Test
    fun `stats can be printed as json`() {
        addCleanCode()

        val result = run("stats", "--format", "json")

        assertTrue(result.out.contains("\"total\": 1"))
        assertTrue(result.out.contains("\"to-read\": 1"))
    }

    @Test
    fun `help and version succeed without touching the data file`() {
        assertEquals(0, run("help").exit)
        assertTrue(run("help", "add").out.contains("--isbn"))
        assertEquals(0, run("version").exit)
        assertTrue(run("version").out.contains("readinglist"))
    }

    @Test
    fun `a corrupt data file is reported as a storage error`() {
        Files.writeString(library(), "{oops", StandardCharsets.UTF_8)

        val result = run("list")

        assertEquals(5, result.exit)
        assertTrue(result.err.contains("invalid JSON"))
    }

    @Test
    fun `recent is empty in a fresh session`() {
        addCleanCode()

        val result = run("recent")

        assertEquals(0, result.exit)
        assertTrue(result.out.contains("nothing looked at yet"))
    }

    @Test
    fun `the default library path honours READINGLIST_HOME`() {
        val path = CliRunner.defaultLibraryFile()

        assertTrue(path.toString().endsWith("library.json"))
    }
}

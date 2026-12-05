package nuist.setu.readinglist.cli

import nuist.setu.readinglist.domain.AppException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArgumentsTest {

    @Test
    fun `an option takes the following token as its value`() {
        val arguments = RawArguments.parse(listOf("add", "--title", "Clean Code"))

        assertEquals("Clean Code", arguments.value("title"))
        assertEquals(listOf("add"), arguments.positionals)
    }

    @Test
    fun `an option can carry its value after an equals sign`() {
        val arguments = RawArguments.parse(listOf("--title=Clean Code"))

        assertEquals("Clean Code", arguments.value("title"))
        assertTrue(arguments.positionals.isEmpty())
    }

    @Test
    fun `a repeated option keeps every value`() {
        val arguments = RawArguments.parse(listOf("--author", "Martin", "--author", "Feathers"))

        assertEquals(listOf("Martin", "Feathers"), arguments.values("author"))
        assertEquals("Feathers", arguments.value("author"))
    }

    @Test
    fun `an option followed by another option is treated as a flag`() {
        val arguments = RawArguments.parse(listOf("query", "--suggest"))

        assertTrue(arguments.has("suggest"))
        assertEquals(listOf("query"), arguments.positionals)
    }

    @Test
    fun `two dashes end the options`() {
        val arguments = RawArguments.parse(listOf("--title", "A", "--", "--not-an-option"))

        assertEquals(listOf("--not-an-option"), arguments.positionals)
        assertEquals("A", arguments.value("title"))
    }

    @Test
    fun `a short alias becomes the long flag`() {
        val arguments = RawArguments.parse(listOf("-h"))

        assertTrue("help" in arguments.flags)
    }

    @Test
    fun `an unknown short flag is rejected`() {
        assertFailsWith<AppException.Usage> { RawArguments.parse(listOf("-z")) }
    }

    @Test
    fun `a missing required option is reported by name`() {
        val arguments = RawArguments.parse(listOf("add"))

        val failure = assertFailsWith<AppException.Usage> { arguments.require("title") }

        assertTrue(failure.message!!.contains("--title"))
    }

    @Test
    fun `integer options are converted and validated`() {
        val arguments = RawArguments.parse(listOf("--limit", "10"))

        assertEquals(10, arguments.integer("limit"))
        assertNull(arguments.integer("pages"))
        assertEquals(5, arguments.integer("pages", 5))
        assertFailsWith<AppException.Usage> { RawArguments.parse(listOf("--limit", "ten")).integer("limit") }
    }

    @Test
    fun `unknown options are reported against the command`() {
        val arguments = RawArguments.parse(listOf("--titel", "x", "--yes"))

        val failure = assertFailsWith<AppException.Usage> {
            arguments.rejectUnknown(setOf("title"), setOf("help"), "add")
        }

        assertTrue(failure.message!!.contains("--titel"))
        assertTrue(failure.message!!.contains("add"))
    }

    @Test
    fun `unknown flags are reported separately`() {
        val arguments = RawArguments.parse(listOf("--suggest"))

        val failure = assertFailsWith<AppException.Usage> {
            arguments.rejectUnknown(emptySet(), emptySet(), "list")
        }

        assertTrue(failure.message!!.contains("flag"))
    }

    @Test
    fun `an option without a name is rejected`() {
        assertFailsWith<AppException.Usage> { RawArguments.parse(listOf("--=value")) }
    }
}

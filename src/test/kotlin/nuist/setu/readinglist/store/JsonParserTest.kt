package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class JsonParserTest {

    private fun parse(text: String): JsonValue = JsonParser(text).parse()

    @Test
    fun `parses an object with every value type`() {
        val value = parse(
            """{"name":"shelf","count":12,"open":true,"missing":null,"tags":["a","b"]}""",
        )

        val obj = value as JsonValue.JsonObject
        assertEquals("shelf", (obj["name"] as JsonValue.JsonString).value)
        assertEquals(12, (obj["count"] as JsonValue.JsonNumber).value)
        assertEquals(true, (obj["open"] as JsonValue.JsonBoolean).value)
        assertEquals(JsonValue.JsonNull, obj["missing"])
        assertEquals(2, (obj["tags"] as JsonValue.JsonArray).values.size)
    }

    @Test
    fun `parses nested objects and arrays`() {
        val value = parse("""{"books":[{"id":"a","notes":[{"text":"x"}]}]}""")

        val books = ((value as JsonValue.JsonObject)["books"] as JsonValue.JsonArray).values
        assertEquals(1, books.size)
        val book = books.first() as JsonValue.JsonObject
        assertTrue(book["notes"] is JsonValue.JsonArray)
    }

    @Test
    fun `decodes escape sequences`() {
        val value = parse("""{"text":"line\nbreak\ttab\"quote\\slash\u00e9"}""")

        assertEquals(
            "line\nbreak\ttab\"quote\\slashé",
            ((value as JsonValue.JsonObject)["text"] as JsonValue.JsonString).value,
        )
    }

    @Test
    fun `rejects trailing content`() {
        val failure = assertFailsWith<AppException.Storage> { parse("""{"a":1} extra""") }

        assertTrue(failure.message!!.contains("trailing"))
    }

    @Test
    fun `rejects an unterminated string`() {
        assertFailsWith<AppException.Storage> { parse("""{"a":"unterminated}""") }
    }

    @Test
    fun `rejects an invalid escape`() {
        assertFailsWith<AppException.Storage> { parse("""{"a":"\q"}""") }
    }

    @Test
    fun `rejects a trailing comma`() {
        assertFailsWith<AppException.Storage> { parse("""{"a":1,}""") }
    }

    @Test
    fun `rejects an unquoted field name`() {
        assertFailsWith<AppException.Storage> { parse("""{a:1}""") }
    }

    @Test
    fun `rejects a fractional number`() {
        assertFailsWith<AppException.Storage> { parse("""{"a":1.5}""") }
    }

    @Test
    fun `rejects an out of range number`() {
        assertFailsWith<AppException.Storage> { parse("""{"a":99999999999999999999}""") }
    }

    @Test
    fun `rejects an empty document`() {
        assertFailsWith<AppException.Storage> { parse("   ") }
    }

    @Test
    fun `rejects an unknown literal`() {
        assertFailsWith<AppException.Storage> { parse("tru") }
    }

    @Test
    fun `rejects a truncated unicode escape`() {
        assertFailsWith<AppException.Storage> { parse("""{"a":"\u12"}""") }
    }

    @Test
    fun `renders values back to text`() {
        val value = JsonValue.JsonObject(
            linkedMapOf(
                "a" to JsonValue.JsonString("x\"y"),
                "b" to JsonValue.JsonArray(listOf(JsonValue.JsonNumber(1))),
                "c" to JsonValue.JsonObject(emptyMap()),
                "d" to JsonValue.JsonArray(emptyList()),
                "e" to JsonValue.JsonBoolean(false),
            ),
        )

        val text = value.toJsonText()

        assertTrue(text.contains("\"a\": \"x\\\"y\""))
        assertTrue(text.contains("\"d\": []"))
        assertEquals(value, parse(text))
    }
}

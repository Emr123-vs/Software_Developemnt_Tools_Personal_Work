package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException

/** A minimal JSON model: enough for the library file, no third-party dependency. */
sealed interface JsonValue {

    data class JsonString(val value: String) : JsonValue

    data class JsonNumber(val value: Long) : JsonValue

    data class JsonBoolean(val value: Boolean) : JsonValue

    data object JsonNull : JsonValue

    data class JsonArray(val values: List<JsonValue>) : JsonValue

    data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue {
        operator fun get(key: String): JsonValue? = fields[key]
    }
}

/** Renders a [JsonValue] as pretty-printed JSON with two-space indentation. */
fun JsonValue.toJsonText(): String = render() + "\n"

private fun JsonValue.render(indent: Int = 0): String = when (this) {
    is JsonValue.JsonNull -> "null"
    is JsonValue.JsonBoolean -> value.toString()
    is JsonValue.JsonNumber -> value.toString()
    is JsonValue.JsonString -> quote(value)
    is JsonValue.JsonArray -> renderArray(values, indent)
    is JsonValue.JsonObject -> renderObject(fields, indent)
}

private fun renderArray(values: List<JsonValue>, indent: Int): String {
    if (values.isEmpty()) return "[]"
    val pad = "  ".repeat(indent + 1)
    val body = values.joinToString(",\n$pad") { it.render(indent + 1) }
    return "[\n$pad$body\n${"  ".repeat(indent)}]"
}

private fun renderObject(fields: Map<String, JsonValue>, indent: Int): String {
    if (fields.isEmpty()) return "{}"
    val pad = "  ".repeat(indent + 1)
    val body = fields.entries.joinToString(",\n$pad") { (key, value) ->
        "${quote(key)}: ${value.render(indent + 1)}"
    }
    return "{\n$pad$body\n${"  ".repeat(indent)}}"
}

private fun quote(text: String): String = buildString {
    append('"')
    text.forEach { character ->
        when (character) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (character < ' ') {
                append("\\u").append(character.code.toString(16).padStart(4, '0'))
            } else {
                append(character)
            }
        }
    }
    append('"')
}

/**
 * A recursive-descent JSON parser for the small subset used by the library file.
 *
 * It is deliberately strict: trailing commas, unquoted keys and unterminated strings are
 * reported as storage errors rather than repaired, because silently rewriting a corrupt
 * file is how data disappears.
 */
class JsonParser(private val text: String) {

    private var position = 0

    fun parse(): JsonValue {
        skipWhitespace()
        val value = parseValue()
        skipWhitespace()
        if (position != text.length) fail("unexpected trailing content")
        return value
    }

    private fun parseValue(): JsonValue {
        if (position >= text.length) fail("unexpected end of input")
        return when (val character = text[position]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> JsonValue.JsonString(parseString())
            't' -> parseLiteral("true", JsonValue.JsonBoolean(true))
            'f' -> parseLiteral("false", JsonValue.JsonBoolean(false))
            'n' -> parseLiteral("null", JsonValue.JsonNull)
            else -> if (character == '-' || character.isDigit()) {
                parseNumber()
            } else {
                fail("unexpected character '$character'")
            }
        }
    }

    private fun parseObject(): JsonValue.JsonObject {
        expect('{')
        skipWhitespace()
        val fields = LinkedHashMap<String, JsonValue>()
        if (peek() == '}') {
            position++
            return JsonValue.JsonObject(fields)
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') fail("expected a quoted field name")
            val key = parseString()
            skipWhitespace()
            expect(':')
            skipWhitespace()
            fields[key] = parseValue()
            skipWhitespace()
            when (peek()) {
                ',' -> position++
                '}' -> {
                    position++
                    return JsonValue.JsonObject(fields)
                }
                else -> fail("expected ',' or '}' in object")
            }
        }
    }

    private fun parseArray(): JsonValue.JsonArray {
        expect('[')
        skipWhitespace()
        val values = ArrayList<JsonValue>()
        if (peek() == ']') {
            position++
            return JsonValue.JsonArray(values)
        }
        while (true) {
            skipWhitespace()
            values.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> position++
                ']' -> {
                    position++
                    return JsonValue.JsonArray(values)
                }
                else -> fail("expected ',' or ']' in array")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val builder = StringBuilder()
        while (true) {
            if (position >= text.length) fail("unterminated string")
            when (val character = text[position++]) {
                '"' -> return builder.toString()
                '\\' -> builder.append(parseEscape())
                else -> {
                    if (character < ' ') fail("unescaped control character in string")
                    builder.append(character)
                }
            }
        }
    }

    private fun parseEscape(): Char {
        if (position >= text.length) fail("unterminated escape sequence")
        return when (val escaped = text[position++]) {
            '"' -> '"'
            '\\' -> '\\'
            '/' -> '/'
            'b' -> '\b'
            'f' -> '\u000C'
            'n' -> '\n'
            'r' -> '\r'
            't' -> '\t'
            'u' -> parseUnicodeEscape()
            else -> fail("invalid escape sequence '\\$escaped'")
        }
    }

    private fun parseUnicodeEscape(): Char {
        if (position + 4 > text.length) fail("truncated unicode escape")
        val hex = text.substring(position, position + 4)
        position += 4
        return hex.toIntOrNull(16)?.toChar() ?: fail("invalid unicode escape '\\u$hex'")
    }

    private fun parseNumber(): JsonValue.JsonNumber {
        val start = position
        if (peek() == '-') position++
        while (position < text.length && text[position].isDigit()) position++
        if (position == start || (position == start + 1 && text[start] == '-')) {
            fail("invalid number")
        }
        if (atFractionOrExponent()) {
            fail("only integers are supported in the library file")
        }
        val digits = text.substring(start, position)
        val value = digits.toLongOrNull() ?: fail("number '$digits' is out of range")
        return JsonValue.JsonNumber(value)
    }

    /** True when the number under the cursor carries a fraction or an exponent. */
    private fun atFractionOrExponent(): Boolean {
        if (position >= text.length) return false
        val character = text[position]
        return character == '.' || character == 'e' || character == 'E'
    }

    private fun parseLiteral(literal: String, value: JsonValue): JsonValue {
        if (!text.startsWith(literal, position)) fail("expected '$literal'")
        position += literal.length
        return value
    }

    private fun peek(): Char = if (position < text.length) text[position] else '\u0000'

    private fun expect(expected: Char) {
        if (peek() != expected) fail("expected '$expected'")
        position++
    }

    private fun skipWhitespace() {
        while (position < text.length && text[position].isWhitespace()) position++
    }

    private fun fail(message: String): Nothing {
        throw AppException.Storage("invalid JSON at offset $position: $message")
    }
}

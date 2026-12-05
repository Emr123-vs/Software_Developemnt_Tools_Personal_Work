package nuist.setu.readinglist.domain

/**
 * An ISBN-10 or ISBN-13, normalised to its digits plus the trailing check character.
 *
 * Parsing performs the full checksum test rather than a shape test: a reading list that
 * accepts `978-0-306-40615-8` (one digit away from a valid ISBN) is worse than useless
 * because the error only shows up when the book is looked up elsewhere.
 */
@JvmInline
value class Isbn private constructor(val digits: String) {

    val isIsbn13: Boolean get() = digits.length == ISBN_13_LENGTH

    /**
     * The thirteen-digit form of this ISBN, converted when it was given as ISBN-10.
     *
     * The same book has two ISBNs, so a shelf that matched them literally would accept the
     * same title twice — once with each form. Comparison and duplicate detection therefore
     * both go through this conversion.
     */
    fun asIsbn13(): String {
        if (isIsbn13) return digits
        val body = PREFIX_978 + digits.take(9)
        val sum = body.mapIndexed { position, character ->
            val weight = if (position % 2 == 0) 1 else ISBN_13_WEIGHT
            weight * character.digitToInt()
        }.sum()
        return body + ((10 - sum % 10) % 10)
    }

    /** Human-readable form with the conventional hyphen groups omitted but the check digit kept. */
    fun formatted(): String = if (isIsbn13) {
        "${digits.substring(0, 3)}-${digits.substring(3, 4)}-${digits.substring(4, 6)}-" +
            "${digits.substring(6, 12)}-${digits.substring(12)}"
    } else {
        "${digits.substring(0, 1)}-${digits.substring(1, 3)}-${digits.substring(3, 9)}-${digits.substring(9)}"
    }

    override fun toString(): String = formatted()

    companion object {
        const val ISBN_10_LENGTH = 10
        const val ISBN_13_LENGTH = 13
        private const val ISBN_10_WEIGHT = 10
        private const val ISBN_13_WEIGHT = 3
        private const val PREFIX_978 = "978"
        private const val PREFIX_979 = "979"

        /** Parses [raw], stripping hyphens and spaces, and throws [AppException.Invalid] on failure. */
        fun parse(raw: String): Isbn {
            val cleaned = raw.filterNot { it == '-' || it == ' ' || it == '_' }
            if (cleaned.isEmpty()) {
                throw AppException.Invalid("ISBN must not be empty")
            }
            val body = cleaned.dropLast(1)
            if (body.any { !it.isDigit() }) {
                throw AppException.Invalid("ISBN '$raw' contains characters other than digits")
            }
            val check = cleaned.last().uppercaseChar()
            return when (cleaned.length) {
                ISBN_10_LENGTH -> parseIsbn10(raw, body, check)
                ISBN_13_LENGTH -> parseIsbn13(raw, body, check)
                else -> throw AppException.Invalid(
                    "ISBN '$raw' has ${cleaned.length} characters; expected 10 or 13",
                )
            }
        }

        private fun parseIsbn10(raw: String, body: String, check: Char): Isbn {
            if (check != 'X' && !check.isDigit()) {
                throw AppException.Invalid("ISBN-10 '$raw' has an invalid check character '$check'")
            }
            val digits = body + check
            val sum = digits.mapIndexed { position, character ->
                val value = if (character == 'X') 10 else character.digitToInt()
                (ISBN_10_WEIGHT - position) * value
            }.sum()
            if (sum % 11 != 0) {
                throw AppException.Invalid("ISBN-10 '$raw' fails the checksum test")
            }
            return Isbn(digits)
        }

        private fun parseIsbn13(raw: String, body: String, check: Char): Isbn {
            if (!check.isDigit()) {
                throw AppException.Invalid("ISBN-13 '$raw' has an invalid check character '$check'")
            }
            val prefix = body.take(3)
            if (prefix != PREFIX_978 && prefix != PREFIX_979) {
                throw AppException.Invalid("ISBN-13 '$raw' must start with 978 or 979, not '$prefix'")
            }
            val sum = body.mapIndexed { position, character ->
                val weight = if (position % 2 == 0) 1 else ISBN_13_WEIGHT
                weight * character.digitToInt()
            }.sum()
            val expected = (10 - sum % 10) % 10
            if (expected != check.digitToInt()) {
                throw AppException.Invalid(
                    "ISBN-13 '$raw' fails the checksum test (expected check digit $expected)",
                )
            }
            return Isbn(body + check)
        }
    }
}

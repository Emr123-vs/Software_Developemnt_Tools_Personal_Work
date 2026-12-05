package nuist.setu.readinglist.cli

import nuist.setu.readinglist.domain.AppException

/**
 * A tolerant-but-strict tokeniser for the command line.
 *
 * It understands `--name value`, `--name=value`, repeated options, `--` as an end-of-options
 * marker and short aliases for the common flags. It does not know which options a command
 * accepts; that check lives in [CommandParser] so that a typo such as `--titel` is reported
 * against the command rather than silently ignored.
 */
class RawArguments private constructor(
    val options: Map<String, List<String>>,
    val flags: Set<String>,
    val positionals: List<String>,
    val doubleDash: Boolean,
) {

    fun has(name: String): Boolean = name in options || name in flags

    fun value(name: String): String? = options[name]?.lastOrNull()

    fun values(name: String): List<String> = options[name].orEmpty()

    fun require(name: String): String = value(name)
        ?: throw AppException.Usage("option --$name is required")

    fun integer(name: String, default: Int? = null): Int? {
        val raw = value(name) ?: return default
        return raw.toIntOrNull() ?: throw AppException.Usage("option --$name expects a whole number, got '$raw'")
    }

    fun rejectUnknown(allowedOptions: Set<String>, allowedFlags: Set<String>, command: String) {
        val unknownOptions = options.keys - allowedOptions
        if (unknownOptions.isNotEmpty()) {
            throw AppException.Usage(
                "unknown option(s) for '$command': ${unknownOptions.sorted().joinToString { "--$it" }}",
            )
        }
        val unknownFlags = flags - allowedFlags
        if (unknownFlags.isNotEmpty()) {
            throw AppException.Usage(
                "unknown flag(s) for '$command': ${unknownFlags.sorted().joinToString { "--$it" }}",
            )
        }
    }

    companion object {

        private val SHORT_ALIASES = mapOf(
            "h" to "help",
            "v" to "version",
            "q" to "quiet",
        )

        /**
         * Options that never take a value. Without this list the tokeniser could not tell
         * `search cle --suggest` (a flag) from `add --title Clean` (an option and its value),
         * because both look the same until the next token is inspected.
         */
        private val FLAG_NAMES = setOf("suggest", "yes", "help", "version", "quiet")
        private const val PREFIX = "--"

        fun parse(tokens: List<String>): RawArguments {
            val options = LinkedHashMap<String, MutableList<String>>()
            val flags = LinkedHashSet<String>()
            val positionals = ArrayList<String>()
            var index = 0
            var afterDoubleDash = false
            while (index < tokens.size) {
                val token = tokens[index]
                when {
                    afterDoubleDash -> positionals.add(token)
                    token == PREFIX -> afterDoubleDash = true
                    token.startsWith(PREFIX) -> {
                        val body = token.substring(PREFIX.length)
                        if (body.isEmpty()) throw AppException.Usage("empty option '--'")
                        val name = body.substringBefore('=')
                        if (name.isEmpty()) throw AppException.Usage("option '$token' has no name")
                        val inlineValue = body.substringAfter('=', "").takeIf { '=' in body }
                        when {
                            inlineValue != null -> options.getOrPut(name) { ArrayList() }.add(inlineValue)
                            name in FLAG_NAMES -> flags.add(name)
                            else -> {
                                val next = tokens.getOrNull(index + 1)
                                if (next != null && !next.startsWith(PREFIX)) {
                                    options.getOrPut(name) { ArrayList() }.add(next)
                                    index++
                                } else {
                                    flags.add(name)
                                }
                            }
                        }
                    }
                    token.startsWith("-") && token.length > 1 -> {
                        val alias = SHORT_ALIASES[token.substring(1)]
                            ?: throw AppException.Usage("unknown flag '$token'")
                        flags.add(alias)
                    }
                    else -> positionals.add(token)
                }
                index++
            }
            return RawArguments(options, flags, positionals, afterDoubleDash)
        }
    }
}

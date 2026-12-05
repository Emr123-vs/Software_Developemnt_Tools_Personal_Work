package nuist.setu.readinglist.domain

/** Process exit codes. Keeping them in one place makes the CLI contract testable. */
enum class ExitCode(val code: Int) {
    OK(0),
    USAGE(2),
    VALIDATION(3),
    NOT_FOUND(4),
    STORE(5),
}

/**
 * Every failure that the CLI is expected to report to the user is one of these.
 * Unexpected exceptions are deliberately *not* converted: they indicate a defect
 * and must surface as a stack trace during development.
 */
sealed class AppException(message: String, val exitCode: ExitCode, cause: Throwable? = null) :
    Exception(message, cause) {

    /** The command line itself was malformed: unknown command, missing option, bad flag. */
    class Usage(detail: String, cause: Throwable? = null) : AppException(detail, ExitCode.USAGE, cause)

    /** The request was understood but the value was rejected by the domain rules. */
    class Invalid(detail: String, cause: Throwable? = null) : AppException(detail, ExitCode.VALIDATION, cause)

    /** The referenced book does not exist, or a prefix resolves to more than one book. */
    class NotFound(detail: String, cause: Throwable? = null) : AppException(detail, ExitCode.NOT_FOUND, cause)

    /** Reading or writing the library file failed. */
    class Storage(detail: String, cause: Throwable? = null) :
        AppException(detail, ExitCode.STORE, cause)
}

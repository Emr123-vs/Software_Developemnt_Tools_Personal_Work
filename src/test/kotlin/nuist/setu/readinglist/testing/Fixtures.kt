package nuist.setu.readinglist.testing

import nuist.setu.readinglist.domain.BookId
import nuist.setu.readinglist.domain.Library
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

/** Shared values for the tests: a frozen clock and a deterministic id sequence. */
object Fixtures {

    val NOW: Instant = Instant.parse("2026-01-15T09:30:00Z")
    val LATER: Instant = Instant.parse("2026-02-01T18:00:00Z")
    val CLOCK: Clock = Clock.fixed(NOW, ZoneOffset.UTC)

    const val CLEAN_CODE = "9780132350884"
    const val CLEAN_CODE_10 = "0132350882"
    const val CLRS = "9780262033848"
    const val DESIGN_PATTERNS = "9780201633610"
    const val C_PROGRAMMING = "9780131103627"

    /** A library whose ids are `book-1`, `book-2`, … so that assertions can name them. */
    fun library(clock: Clock = CLOCK): Library {
        val counter = AtomicInteger()
        return Library(clock) { BookId("book-${counter.incrementAndGet()}") }
    }
}

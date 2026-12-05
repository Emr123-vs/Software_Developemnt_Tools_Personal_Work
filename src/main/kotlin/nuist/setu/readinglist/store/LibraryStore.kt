package nuist.setu.readinglist.store

import nuist.setu.readinglist.domain.AppException
import nuist.setu.readinglist.domain.Book
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** The persistence port. Implementations move bytes; they know nothing about the domain. */
interface LibraryStore {
    fun load(): List<Book>

    fun save(books: List<Book>)

    val location: String
}

/**
 * Stores the shelf as a single JSON document.
 *
 * Writes go to a sibling temporary file and are then moved into place, so a crash halfway
 * through a save leaves the previous collection intact rather than a truncated one.
 */
class JsonFileStore(private val path: Path) : LibraryStore {

    override val location: String get() = path.toAbsolutePath().toString()

    override fun load(): List<Book> {
        if (!Files.exists(path)) return emptyList()
        return try {
            LibraryCodec.decode(Files.readString(path, StandardCharsets.UTF_8))
        } catch (exception: IOException) {
            throw AppException.Storage("cannot read $location: ${exception.message}", exception)
        }
    }

    override fun save(books: List<Book>) {
        val parent: Path = path.toAbsolutePath().parent ?: Path.of(".")
        try {
            if (!Files.exists(parent)) Files.createDirectories(parent)
            val temporary = Files.createTempFile(parent, ".reading-list-", ".json")
            try {
                Files.writeString(temporary, LibraryCodec.encode(books), StandardCharsets.UTF_8)
                moveIntoPlace(temporary)
            } finally {
                Files.deleteIfExists(temporary)
            }
        } catch (exception: IOException) {
            throw AppException.Storage("cannot write $location: ${exception.message}", exception)
        }
    }

    private fun moveIntoPlace(temporary: Path) {
        try {
            Files.move(
                temporary,
                path,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (exception: AtomicMoveNotSupportedException) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

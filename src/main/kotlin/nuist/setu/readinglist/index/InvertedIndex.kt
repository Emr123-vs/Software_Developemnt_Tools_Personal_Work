package nuist.setu.readinglist.index

import nuist.setu.readinglist.domain.BookId

/** Splits free text into lower-case tokens used by the index and the trie. */
object Tokenizer {

    private val TOKEN = Regex("[\\p{L}\\p{N}]+")
    private const val MIN_TOKEN_LENGTH = 2

    fun tokenize(text: String): List<String> = TOKEN.findAll(text.lowercase())
        .map { it.value }
        .filter { it.length >= MIN_TOKEN_LENGTH }
        .toList()

    fun tokensOf(text: String): Set<String> = tokenize(text).toSet()
}

/**
 * An inverted index from token to the set of books that contain it.
 *
 * Purpose: `search` must stay usable as the shelf grows. A linear scan over every book
 * would re-tokenise the whole library on each query; the index tokenises once per write
 * and turns a query into a handful of set intersections. The book-to-token map is kept
 * alongside the postings so that a book can be removed without scanning every posting list.
 */
class InvertedIndex {

    private val postings: MutableMap<String, MutableSet<BookId>> = HashMap()
    private val tokensByBook: MutableMap<BookId, Set<String>> = HashMap()

    val size: Int get() = postings.size

    fun index(id: BookId, text: String) {
        unindex(id)
        val tokens = Tokenizer.tokensOf(text)
        if (tokens.isEmpty()) return
        tokensByBook[id] = tokens
        tokens.forEach { token ->
            postings.getOrPut(token) { LinkedHashSet() }.add(id)
        }
    }

    fun unindex(id: BookId) {
        val tokens = tokensByBook.remove(id) ?: return
        tokens.forEach { token ->
            val bucket = postings[token] ?: return@forEach
            bucket.remove(id)
            if (bucket.isEmpty()) postings.remove(token)
        }
    }

    /** Returns the books containing [term], or an empty set when the term is unknown. */
    fun lookup(term: String): Set<BookId> {
        val normalised = Tokenizer.tokenize(term).firstOrNull() ?: return emptySet()
        return postings[normalised]?.toSet() ?: emptySet()
    }

    /** Intersects the postings of every term, so a multi-word query narrows rather than widens. */
    fun search(terms: Collection<String>): Set<BookId> {
        val normalised = terms.flatMap { Tokenizer.tokenize(it) }.toSet()
        var result: Set<BookId>? = null
        for (term in normalised) {
            val bucket = postings[term] ?: return emptySet()
            result = result?.intersect(bucket) ?: bucket
            if (result.isEmpty()) break
        }
        return result ?: emptySet()
    }

    fun tokensFor(id: BookId): Set<String> = tokensByBook[id] ?: emptySet()

    fun clear() {
        postings.clear()
        tokensByBook.clear()
    }
}

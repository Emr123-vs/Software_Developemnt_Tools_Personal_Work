package nuist.setu.readinglist.index

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrieTest {

    @Test
    fun `completions are returned in lexicographic order`() {
        val trie = Trie()
        trie.insertAll(listOf("reading", "reader", "read", "reap"))

        assertEquals(listOf("read", "reader", "reading"), trie.completions("rea", 3))
        assertEquals(listOf("read", "reader"), trie.completions("rea", 2))
    }

    @Test
    fun `a prefix with no matches returns nothing`() {
        val trie = Trie()
        trie.insert("reading")

        assertTrue(trie.completions("zz").isEmpty())
        assertEquals(listOf("reading"), trie.completions("readin"))
    }

    @Test
    fun `contains recognises whole words only`() {
        val trie = Trie()
        trie.insert("reading")

        assertTrue(trie.contains("reading"))
        assertFalse(trie.contains("read"))
    }

    @Test
    fun `inserting the same word twice does not grow the tree`() {
        val trie = Trie()
        trie.insert("reading")
        trie.insert("reading")

        assertEquals(1, trie.size)
    }

    @Test
    fun `removing a word keeps words that share its prefix`() {
        val trie = Trie()
        trie.insertAll(listOf("read", "reading"))

        trie.remove("read")

        assertFalse(trie.contains("read"))
        assertTrue(trie.contains("reading"))
        assertEquals(listOf("reading"), trie.completions("rea", 5))
    }

    @Test
    fun `removing the last word prunes its empty nodes`() {
        val trie = Trie()
        trie.insert("reading")

        trie.remove("reading")

        assertEquals(0, trie.size)
        assertTrue(trie.completions("r", 5).isEmpty())
    }

    @Test
    fun `removing an unknown word is harmless`() {
        val trie = Trie()
        trie.insert("reading")

        trie.remove("absent")

        assertEquals(1, trie.size)
    }

    @Test
    fun `a limit of zero returns nothing`() {
        val trie = Trie()
        trie.insert("reading")

        assertTrue(trie.completions("read", 0).isEmpty())
    }

    @Test
    fun `blank words are ignored`() {
        val trie = Trie()
        trie.insert("   ")
        trie.insert("")

        assertEquals(0, trie.size)
    }

    @Test
    fun `clear empties the trie`() {
        val trie = Trie()
        trie.insert("reading")

        trie.clear()

        assertEquals(0, trie.size)
        assertTrue(trie.completions("r", 1).isEmpty())
    }
}

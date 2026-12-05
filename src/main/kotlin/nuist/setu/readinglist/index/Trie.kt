package nuist.setu.readinglist.index

/**
 * A prefix tree over the tokens of the shelf, used to suggest completions for a query.
 *
 * Purpose: the inverted index answers "which books contain this term"; it cannot answer
 * "which terms start with this fragment". A trie walks the fragment once and then collects
 * the subtree, which keeps `search --suggest` proportional to the number of matches rather
 * than to the size of the vocabulary.
 */
class Trie {

    private class Node {
        val children: MutableMap<Char, Node> = HashMap()
        var terminal: Boolean = false
    }

    private val root = Node()
    private var wordCount = 0

    val size: Int get() = wordCount

    fun insert(word: String) {
        val normalised = normalize(word) ?: return
        var node = root
        normalised.forEach { character ->
            node = node.children.getOrPut(character) { Node() }
        }
        if (!node.terminal) {
            node.terminal = true
            wordCount++
        }
    }

    fun insertAll(words: Iterable<String>) {
        words.forEach { insert(it) }
    }

    fun remove(word: String) {
        val normalised = normalize(word) ?: return
        val path = ArrayList<Pair<Node, Char>>(normalised.length)
        var node = root
        for (character in normalised) {
            val next = node.children[character] ?: return
            path.add(node to character)
            node = next
        }
        if (!node.terminal) return
        node.terminal = false
        wordCount--
        prunePath(path)
    }

    /** Walks back up the path of [word], removing nodes that no longer lead to a word. */
    private fun prunePath(path: List<Pair<Node, Char>>) {
        for (index in path.indices.reversed()) {
            val (parent, character) = path[index]
            val child = parent.children[character] ?: return
            if (child.terminal || child.children.isNotEmpty()) return
            parent.children.remove(character)
        }
    }

    fun clear() {
        root.children.clear()
        wordCount = 0
    }

    fun contains(word: String): Boolean {
        val normalised = normalize(word) ?: return false
        var node = root
        for (character in normalised) {
            node = node.children[character] ?: return false
        }
        return node.terminal
    }

    /** Returns at most [limit] words starting with [prefix], in lexicographic order. */
    fun completions(prefix: String, limit: Int = 5): List<String> {
        if (limit <= 0) return emptyList()
        val normalised = normalize(prefix) ?: return emptyList()
        var node = root
        for (character in normalised) {
            node = node.children[character] ?: return emptyList()
        }
        val collected = ArrayList<String>(limit)
        collect(node, StringBuilder(normalised), collected, limit)
        return collected
    }

    private fun collect(node: Node, builder: StringBuilder, sink: MutableList<String>, limit: Int) {
        if (sink.size >= limit) return
        if (node.terminal) sink.add(builder.toString())
        node.children.keys.sorted().forEach { character ->
            if (sink.size >= limit) return
            builder.append(character)
            collect(node.children.getValue(character), builder, sink, limit)
            builder.setLength(builder.length - 1)
        }
    }

    private fun normalize(word: String): String? {
        val trimmed = word.trim().lowercase()
        return trimmed.ifEmpty { null }
    }
}

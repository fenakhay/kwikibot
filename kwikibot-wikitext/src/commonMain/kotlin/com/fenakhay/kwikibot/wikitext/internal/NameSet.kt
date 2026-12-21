package com.fenakhay.kwikibot.wikitext.internal

/**
 * A set of tag names that can be asked about a stretch of text without copying it out.
 *
 * Every `<` on a page is checked against the wiki's tag names, often more than once. Cutting the name out and
 * lowercasing it would allocate two strings each time, so names are grouped by length and first letter and a
 * lookup compares the text in place against the one or two names that could match. Names that begin outside
 * ASCII share one group for each length. An empty name is kept in [names] but never found, as no tag has one.
 */
internal class NameSet(names: Collection<String>) {

    /**
     * The names, lower-cased a letter at a time and each once, in the order [indexOf] numbers them. Each
     * keeps its length, as `İ` would not if the whole name were lower-cased.
     */
    val names: List<String> =
        names.map { name -> CharArray(name.length) { name[it].lowercaseChar() }.concatToString() }.distinct()

    private val longest: Int = this.names.maxOfOrNull { it.length } ?: 0

    /**
     * The indexes of the names of each length and first letter, at `length * GROUPS + first letter`, or at
     * `length * GROUPS + ASCII` for a first letter outside ASCII.
     */
    private val buckets: Array<IntArray?> =
        arrayOfNulls<IntArray>((longest + 1) * GROUPS).also { table ->
            for ([key, group] in
                this.names.indices
                    .filter { this.names[it].isNotEmpty() }
                    .groupBy { keyOf(this.names[it].length, this.names[it][0]) }) {
                table[key] = group.toIntArray()
            }
        }

    /** Where the name between [from] and [to] is in [names], compared ignoring case, or -1. */
    fun indexOf(text: CharSequence, from: Int, to: Int): Int {
        val length = to - from
        val bucket = (if (length in 1..longest) buckets[keyOf(length, text[from])] else null) ?: return -1
        for (index in bucket) {
            if (text.regionMatches(from, names[index], 0, length, ignoreCase = true)) return index
        }
        return -1
    }

    /** Whether the text between [from] and [to] is one of the names, compared ignoring case. */
    fun contains(text: CharSequence, from: Int, to: Int): Boolean = indexOf(text, from, to) >= 0

    /** Whether [name] is one of the names, compared ignoring case. */
    operator fun contains(name: String): Boolean = contains(name, 0, name.length)

    /**
     * Where the names of [length] whose first letter is [first] are kept. Two letters equal ignoring case, as
     * [regionMatches] compares them, are the same once upper-cased and lower-cased again, so they share a
     * key; an ASCII letter needs only lower-casing for it.
     */
    private fun keyOf(length: Int, first: Char): Int {
        val folded = if (first.code < ASCII) first.lowercaseChar() else first.uppercaseChar().lowercaseChar()
        return length * GROUPS + minOf(folded.code, ASCII)
    }

    private companion object {
        const val ASCII = 128

        /** A group for each ASCII first letter, and one for the rest. */
        const val GROUPS = ASCII + 1
    }
}

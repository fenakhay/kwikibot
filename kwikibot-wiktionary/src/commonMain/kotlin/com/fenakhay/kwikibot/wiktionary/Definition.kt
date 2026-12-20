package com.fenakhay.kwikibot.wiktionary

/**
 * One definition line, `# a volcanic rock`, with the lines under it.
 *
 * @property text the definition, without its `#` marks.
 * @property depth how deep it is: 1 for `#`, 2 for a subsense `##`.
 * @property examples its usage examples, `#:` lines, without their marks.
 * @property quotations its quotations, `#*` lines, without their marks.
 */
public data class Definition(
    val text: String,
    val depth: Int,
    val examples: List<String> = emptyList(),
    val quotations: List<String> = emptyList(),
) {
    internal companion object {
        /** The definitions in a part-of-speech section's [content], each line read once. */
        fun read(content: String): List<Definition> {
            val found = mutableListOf<Definition>()
            for (line in content.lines()) {
                if (!line.startsWith("#")) continue
                val marks = line.takeWhile { it == '#' }.length
                val rest = line.drop(marks)
                val example = rest.startsWith(':')
                val beneath = example || rest.startsWith('*')
                val text = rest.drop(if (beneath) 1 else 0).trimStart(':', '*').trim()
                val last = found.lastOrNull()
                when {
                    beneath && last != null && marks >= last.depth ->
                        found[found.lastIndex] =
                            if (example) last.copy(examples = last.examples + text)
                            else last.copy(quotations = last.quotations + text)
                    beneath -> Unit
                    text.isNotEmpty() -> found += Definition(text, marks)
                }
            }
            return found
        }
    }
}

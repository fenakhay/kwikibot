package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.ParseOptions

/**
 * A whole parameter value read for inline modifiers: one term, or several cut by a [Split].
 *
 * @property items the terms, in order.
 * @param separators the text between its terms, as written.
 * @property split how the value was cut, or `null` for a value read as one term.
 * @param valueProblems what reading it found wrong between its terms.
 * @param options the wiki's parse options, to read it again with after an edit.
 */
public class ModifiedValue
internal constructor(
    public val items: List<ModifiedTerm>,
    private val separators: List<String>,
    public val split: Split?,
    internal val valueProblems: List<InlineProblem>,
    private val options: ParseOptions,
) {
    /** The term at [index]. */
    public operator fun get(index: Int): ModifiedTerm = items[index]

    /** How many terms it holds. */
    public val size: Int
        get() = items.size

    /**
     * Why Wiktionary reads no inline modifiers in this value at all, or `null` when it reads them: a template
     * that finds HTML at the top of a value, outside any modifier, takes the whole value as one term, and
     * shows its angle brackets as they are. The [items] still hold what the text says.
     */
    public val ignoredByWiktionary: String?
        get() = valueProblems.firstOrNull { it.message.startsWith(IGNORED) }?.message

    /** How it breaks Wiktionary's rules for writing modifiers, in its terms and between them. */
    public val problems: List<InlineProblem>
        get() = valueProblems + items.flatMap { it.problems }

    /** This value with the term at [index] replaced by [term], every other byte as it was. */
    public fun with(index: Int, term: ModifiedTerm): ModifiedValue =
        reread(
            items.mapIndexed { at, item -> if (at == index) escaped(term.serialize()) else item.serialize() }
        )

    /** This value with [term] after its last one, cut from it as [split] cuts. */
    public fun plus(term: ModifiedTerm): ModifiedValue {
        val cut = requireNotNull(split) { "a value read as one term cannot take another" }
        return InlineModifiers.parse(serialize() + cut.written + escaped(term.serialize()), split, options)
    }

    /** The value as it is written. */
    public fun serialize(): String = buildString {
        items.forEachIndexed { index, item ->
            if (index > 0) append(separators[index - 1])
            append(item.serialize())
        }
    }

    /** [serialize]. */
    override fun toString(): String = serialize()

    private fun reread(texts: List<String>): ModifiedValue {
        val text = buildString {
            texts.forEachIndexed { index, item ->
                if (index > 0) append(separators[index - 1])
                append(item)
            }
        }
        return InlineModifiers.parse(text, split, options)
    }

    private fun escaped(text: String): String =
        if (split == Split.Comma) ModifierScanner.escapeCommas(text) else text

    internal companion object {
        const val IGNORED = "Wiktionary reads no inline modifiers in this value"
    }
}

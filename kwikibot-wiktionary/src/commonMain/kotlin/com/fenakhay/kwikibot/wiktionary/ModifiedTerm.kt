package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.ParseOptions

/**
 * One term and the inline modifiers after it: `Изабе́лла<tr:Izabɛ́lla><t:Isabelle>`.
 *
 * Reading leaves the text as it was: [serialize] gives back what was read, byte for byte, and an edit changes
 * only what it names. Text Wiktionary would reject, such as words between two modifiers, is kept where it is
 * and reported in [problems].
 *
 * @param pieces its text, stretch by stretch.
 * @property range where it is in the text of the value it was read from.
 * @param parseProblems what reading it found wrong.
 * @param options the wiki's parse options, to read it again with after an edit.
 */
public class ModifiedTerm
internal constructor(
    internal val pieces: List<Piece>,
    public val range: IntRange,
    private val parseProblems: List<InlineProblem>,
    private val options: ParseOptions,
) {
    /** The term, before its modifiers, markup and all. */
    public val term: Markup
        get() = (pieces.firstOrNull() as? Piece.Term)?.markup ?: Markup(emptyList())

    /** The term as it is written. */
    public val termText: String
        get() = term.serialize()

    /** Its modifiers, in the order they are written. */
    public val modifiers: List<InlineModifier>
        get() = pieces.mapNotNull { (it as? Piece.Modifier)?.modifier }

    /** How it breaks Wiktionary's rules for writing modifiers, wherever its own text says so. */
    public val problems: List<InlineProblem>
        get() = parseProblems

    /** The value of the first modifier with [prefix], as written, or `null`; a flag's is the empty string. */
    public operator fun get(prefix: String): String? =
        modifiers.firstOrNull { it.prefix == prefix }?.let { it.text ?: "" }

    /** Every modifier with [prefix], in order. */
    public fun all(prefix: String): List<InlineModifier> = modifiers.filter { it.prefix == prefix }

    /** Whether it has a modifier, or a flag, with [prefix]. */
    public fun has(prefix: String): Boolean = modifiers.any { it.prefix == prefix }

    /** This term with the first modifier with [prefix] set to [value], or one added after the others. */
    public fun with(prefix: String, value: String?): ModifiedTerm {
        val added = InlineModifier.of(prefix, value)
        val at = pieces.indexOfFirst { (it as? Piece.Modifier)?.modifier?.prefix == prefix }
        return if (at < 0) plus(added)
        else reread(pieces.toMutableList().apply { this[at] = Piece.Modifier(added) })
    }

    /** This term with [modifier] added after its other modifiers, even if it has one with the same prefix. */
    public fun plus(modifier: InlineModifier): ModifiedTerm {
        val last = pieces.indexOfLast { it is Piece.Modifier }.let { if (it < 0) 0 else it }
        return reread(pieces.toMutableList().apply { add(last + 1, Piece.Modifier(modifier)) })
    }

    /** This term with `<[prefix]:[value]>` added after its other modifiers. */
    public fun plus(prefix: String, value: String?): ModifiedTerm = plus(InlineModifier.of(prefix, value))

    /** This term without its modifiers with [prefix]. */
    public fun without(prefix: String): ModifiedTerm =
        reread(pieces.filterNot { (it as? Piece.Modifier)?.modifier?.prefix == prefix })

    /** This term with its term, the text before its modifiers, written as [text]. */
    public fun withTerm(text: String): ModifiedTerm =
        reread(listOf(Piece.Other(ModifierScanner.plain(text))) + pieces.drop(1))

    /** The term and its modifiers as they are written. */
    public fun serialize(): String = pieces.joinToString("") { it.text }

    /** [serialize]. */
    override fun toString(): String = serialize()

    private fun reread(edited: List<Piece>): ModifiedTerm =
        InlineModifiers.parseTerm(edited.joinToString("") { it.text }, options)

    /** One stretch of a term's text. */
    internal sealed interface Piece {
        val text: String

        class Term(val markup: Markup) : Piece {
            override val text: String = markup.serialize()
        }

        class Modifier(val modifier: InlineModifier) : Piece {
            override val text: String = modifier.serialize()
        }

        class Other(override val text: String) : Piece
    }

    /** Building terms. */
    public companion object {
        /** The term [term] with [modifiers], `prefix to value`, in order; a `null` value is a flag. */
        public fun of(term: String, vararg modifiers: Pair<String, String?>): ModifiedTerm =
            InlineModifiers.parseTerm(
                ModifierScanner.plain(term) +
                    modifiers.joinToString("") { [prefix, value] ->
                        InlineModifier.of(prefix, value).serialize()
                    }
            )
    }
}

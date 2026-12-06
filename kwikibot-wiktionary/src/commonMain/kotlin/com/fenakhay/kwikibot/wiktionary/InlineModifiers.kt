package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.TextNode

/**
 * How a value holding several terms is cut into them, as a template that takes a list in one parameter cuts
 * it.
 */
public sealed class Split {
    internal abstract fun length(units: List<ScanUnit>, at: Int): Int

    internal abstract val written: String

    /**
     * Wiktionary's comma, as `Module:parse utilities` splits on it: a comma followed by whitespace is part of
     * a term (`Strasbourg, France`), and so is one written `\,`.
     */
    public data object Comma : Split() {
        override val written: String = ","

        override fun length(units: List<ScanUnit>, at: Int): Int {
            if (units[at].char != ',') return 0
            val before = units.getOrNull(at - 1)
            val after = units.getOrNull(at + 1)
            val escaped = before?.char == '\\'
            val spaced = after?.char?.isWhitespace() == true
            return if (escaped || spaced) 0 else 1
        }
    }

    /** Every occurrence of [delimiter], such as `//` or a space, in the value's text. */
    public data class On(val delimiter: String) : Split() {
        init {
            require(delimiter.isNotEmpty()) { "a delimiter cannot be empty" }
        }

        override val written: String
            get() = delimiter

        override fun length(units: List<ScanUnit>, at: Int): Int =
            if (delimiter.indices.all { units.getOrNull(at + it)?.char == delimiter[it] }) delimiter.length
            else 0
    }

    /** The ways to split. */
    public companion object {
        /** [Comma]. */
        public val COMMA: Split
            get() = Comma

        /** Splitting on every [delimiter]. */
        public fun on(delimiter: String): Split = On(delimiter)
    }
}

/**
 * One character of a value's text, or one node that is never looked into.
 *
 * @property char the character, or `null` for a node.
 * @property node the node, or `null` for a character.
 * @property offset where it starts in the value's text.
 * @property text the character, or the node, as it is written.
 */
internal class ScanUnit(val char: Char?, val node: Node?, val offset: Int, val text: String) {
    val length: Int
        get() = text.length
}

/** How sure a problem is to break the template. */
public enum class Severity {
    /** Wiktionary's module stops with an error on it. */
    ERROR,

    /** Wiktionary reads it without complaint, but most likely not as the editor meant. */
    WARNING,
}

/**
 * Something wrong with how inline modifiers are written, at [range] in the text of the value it is in.
 *
 * @property message what is wrong, worded as Wiktionary words its own errors.
 * @property range where it is, in the value's text.
 * @property severity whether Wiktionary stops on it or reads past it.
 */
public data class InlineProblem(val message: String, val range: IntRange, val severity: Severity)

/**
 * One inline modifier, `<t:a cat>`, or a flag with no value, such as `{{desc}}`'s `<inh>`.
 *
 * @property prefix what it sets: `t`, `tr`, `q`.
 * @property value what it sets it to, markup and all, or `null` for a flag.
 * @property range where it is in the text of the value it was read from.
 */
public class InlineModifier
internal constructor(
    public val prefix: String,
    public val value: Markup?,
    public val range: IntRange,
    private val written: String,
) {
    /** The value as it is written, or `null` for a flag. */
    public val text: String?
        get() = value?.serialize()

    /** Whether it is a flag, `<inh>`, with no value. */
    public val isFlag: Boolean
        get() = value == null

    /**
     * The modifiers written inside its value in doubled brackets, as `<<name:bendo>>` in
     * `<ref:{{R:it:DiPI|bendo}}<<name:bendo>>>`.
     */
    public val subModifiers: List<InlineModifier>
        get() = value?.let { ModifierScanner.subModifiers(it) }.orEmpty()

    /** The first sub-modifier with [prefix], as text, or `null`. */
    public fun sub(prefix: String): String? = subModifiers.firstOrNull { it.prefix == prefix }?.text

    /** Its value without its sub-modifiers, as text: `{{R:it:DiPI|bendo}}` for the reference above. */
    public val main: String?
        get() = value?.let { ModifierScanner.withoutSubModifiers(it) }

    /** The modifier as it is written: `<t:a cat>`. */
    public fun serialize(): String = written

    /** [serialize]. */
    override fun toString(): String = written

    /** Building modifiers. */
    public companion object {
        /**
         * The modifier `<[prefix]:[value]>`, or the flag `<[prefix]>` when [value] is `null`. A `<` or `>` in
         * [value] that would end it early is written `&lt;` or `&gt;`, as Wiktionary asks.
         *
         * @throws IllegalArgumentException if [prefix] is not letters, digits, `+`, `_` and `-`.
         */
        public fun of(prefix: String, value: String?): InlineModifier {
            require(prefix.isNotEmpty() && prefix.all(ModifierScanner::isPrefixChar)) {
                "'$prefix' cannot be a modifier prefix"
            }
            val text = if (value == null) "<$prefix>" else "<$prefix:${ModifierScanner.balanced(value)}>"
            return ModifierScanner.single(text)
        }
    }
}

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

/**
 * Reads inline modifiers, as
 * [Wiktionary:Inline modifiers](https://en.wiktionary.org/wiki/Wiktionary:Inline_modifiers) describes them,
 * in a value a caller picks: nothing here knows which template or parameter takes them, or which prefixes one
 * allows (see [ModifierSpec] for that).
 *
 * ```
 * val value = InlineModifiers.parse("Изабе́лла<tr:Izabɛ́lla><t:Isabelle>")
 * value[0].termText  // Изабе́лла
 * value[0]["t"]      // Isabelle
 * InlineModifiers.parse("a<t:x>,b<q:rare>", Split.COMMA).items.map { it.termText }  // [a, b]
 * ```
 *
 * It reads the wikitext as the wiki's parser does, so a template, a link, a comment, an entity or an HTML tag
 * in a value is one piece that is never cut and never mistaken for a modifier: `[[a,b]]` and `{{m|x|a,b}}`
 * hold no separator, and `<sup>` is no modifier. Anything else written in angle brackets is a modifier, a
 * flag, or a mistake, which is kept in place and reported in [ModifiedValue.problems].
 */
public object InlineModifiers {
    /** [value], cut by [split] if given, read with the wiki's [options]. */
    public fun parse(
        value: String,
        split: Split? = null,
        options: ParseOptions = ParseOptions.DEFAULT,
    ): ModifiedValue = ModifierScanner(Wikitext.parse(value, options), split, options).value()

    /** [value], a parameter's value as the page has it, cut by [split] if given. */
    public fun parse(
        value: Markup,
        split: Split? = null,
        options: ParseOptions = ParseOptions.DEFAULT,
    ): ModifiedValue = ModifierScanner(value, split, options).value()

    /** [value] as one term and its modifiers. */
    public fun parseTerm(value: String, options: ParseOptions = ParseOptions.DEFAULT): ModifiedTerm =
        parse(value, null, options).items.single()

    /** [value] as one term and its modifiers. */
    public fun parseTerm(value: Markup, options: ParseOptions = ParseOptions.DEFAULT): ModifiedTerm =
        parse(value, null, options).items.single()
}

/**
 * The scanner behind [InlineModifiers]: one pass over a value's units to pair its brackets, one to cut it
 * into terms, and one over each term to read its modifiers.
 */
internal class ModifierScanner(markup: Markup, private val split: Split?, private val options: ParseOptions) {
    internal val units: List<ScanUnit> = units(markup.nodes)
    private val closing: IntArray = pairs(units)

    fun value(): ModifiedValue {
        val bounds = mutableListOf<IntRange>()
        val separators = mutableListOf<String>()
        var start = 0
        var at = 0
        while (at < units.size) {
            val jump = closing[at]
            val cut = if (jump < 0 && split != null && units[at].node == null) split.length(units, at) else 0
            when {
                jump >= 0 -> at = jump + 1
                cut > 0 -> {
                    bounds += start until at
                    separators += text(at, at + cut)
                    at += cut
                    start = at
                }
                else -> at++
            }
        }
        bounds += start until units.size
        val problems = mutableListOf<InlineProblem>()
        val items = bounds.mapIndexed { index, range -> term(range, last = index == bounds.lastIndex) }
        ignoredBecause()?.let { problems += it }
        return ModifiedValue(items, separators, split, problems, options)
    }

    private fun term(range: IntRange, last: Boolean): ModifiedTerm {
        val pieces = mutableListOf<ModifiedTerm.Piece>()
        val problems = mutableListOf<InlineProblem>()
        var at = range.first
        var mark = at
        var inTerm = true
        while (at <= range.last) {
            val close = closing[at]
            if (close >= 0 && units[at].char == '<') {
                if (inTerm) {
                    pieces += ModifiedTerm.Piece.Term(markup(mark, at))
                    inTerm = false
                } else if (at > mark) {
                    extraneous(mark, at, problems, trailing = false)
                    pieces += ModifiedTerm.Piece.Other(text(mark, at))
                }
                pieces += modifier(at, close, problems)
                at = close + 1
                mark = at
            } else {
                at = if (close >= 0) close + 1 else at + 1
            }
        }
        if (inTerm) pieces += ModifiedTerm.Piece.Term(markup(mark, range.last + 1))
        else if (range.last + 1 > mark) {
            extraneous(mark, range.last + 1, problems, trailing = last)
            pieces += ModifiedTerm.Piece.Other(text(mark, range.last + 1))
        }
        unclosed(range, problems)
        return ModifiedTerm(pieces, offsets(range.first, range.last + 1), problems, options)
    }

    private fun modifier(open: Int, close: Int, problems: MutableList<InlineProblem>): ModifiedTerm.Piece {
        var at = open + 1
        while (at < close && units[at].char?.let(::isPrefixChar) == true) at++
        val prefix = text(open + 1, at)
        val written = text(open, close + 1)
        val range = offsets(open, close + 1)
        return when {
            prefix.isNotEmpty() && at == close ->
                ModifiedTerm.Piece.Modifier(InlineModifier(prefix, null, range, written))
            prefix.isNotEmpty() && units[at].char == ':' ->
                ModifiedTerm.Piece.Modifier(InlineModifier(prefix, markup(at + 1, close), range, written))
            else -> {
                if (!looksLikeHtml(open, close))
                    problems += InlineProblem("Modifier $written lacks a prefix", range, Severity.ERROR)
                ModifiedTerm.Piece.Other(written)
            }
        }
    }

    /**
     * Reports the text between or after modifiers, as Wiktionary sees it: without its comments, which the
     * wiki takes out before a module reads the value, and without the blank end of a value, which it trims.
     */
    private fun extraneous(from: Int, to: Int, problems: MutableList<InlineProblem>, trailing: Boolean) {
        val seen = (from until to).filter { units[it].node !is Comment }.joinToString("") { units[it].text }
        if (seen.isEmpty() || trailing && seen.isBlank()) return
        problems += InlineProblem("Extraneous text '$seen' after modifier", offsets(from, to), Severity.ERROR)
    }

    private fun unclosed(range: IntRange, problems: MutableList<InlineProblem>) {
        var at = range.first
        while (at <= range.last) {
            val close = closing[at]
            if (close < 0 && units[at].char == '<' && startsModifier(at)) {
                problems +=
                    InlineProblem(
                        "'<' is never closed, so Wiktionary reads it as part of the term",
                        offsets(at, at + 1),
                        Severity.WARNING,
                    )
            }
            at = if (close >= 0) close + 1 else at + 1
        }
    }

    /** Whether the unclosed `<` at [at] starts what looks like a modifier: a prefix and a colon, as `<t:`. */
    private fun startsModifier(at: Int): Boolean {
        var next = at + 1
        while (next < units.size && units[next].char?.let(::isPrefixChar) == true) next++
        return next > at + 1 && units.getOrNull(next)?.char == ':'
    }

    /**
     * Whether [node] is an HTML tag the wiki allows, which a module sees as HTML: not `''`, not an extension
     * tag.
     */
    private fun isHtml(node: Node?): Boolean =
        node is Tag &&
            node.wikiMarkup == null &&
            options.htmlTags.any { it.equals(node.name, ignoreCase = true) }

    /** The top-level runs written in doubled brackets, `<<…>>`, as the indexes of their outer brackets. */
    private fun doubled(): List<Pair<Int, Int>> {
        val found = mutableListOf<Pair<Int, Int>>()
        var at = 0
        while (at < units.size) {
            val close = closing[at]
            if (isDoubled(at, close)) {
                found += at to close
            }
            at = if (close >= 0) close + 1 else at + 1
        }
        return found
    }

    /**
     * Why Wiktionary takes the whole value as one term, as `term_contains_top_level_html` decides, or `null`.
     */
    private fun ignoredBecause(): InlineProblem? {
        var at = 0
        while (at < units.size) {
            val unit = units[at]
            val close = closing[at]
            when {
                isHtml(unit.node) ->
                    return InlineProblem(
                        "${ModifiedValue.IGNORED}: it has a <${(unit.node as Tag).name}> tag outside any " +
                            "modifier",
                        offsets(at, at + 1),
                        Severity.WARNING,
                    )
                close >= 0 && unit.char == '<' && looksLikeHtml(at, close) ->
                    return InlineProblem(
                        "${ModifiedValue.IGNORED}: ${text(at, close + 1)} looks like HTML to it",
                        offsets(at, close + 1),
                        Severity.WARNING,
                    )
                close >= 0 -> at = close + 1
                else -> at++
            }
        }
        return null
    }

    /** Whether the run from [open] to [close] is written in doubled brackets, `<<…>>`. */
    private fun isDoubled(open: Int, close: Int): Boolean {
        val outer = close >= 0 && units[open].char == '<'
        return outer && units.getOrNull(open + 1)?.char == '<' && closing.getOrNull(open + 1) == close - 1
    }

    /** Whether [char] is one Wiktionary's HTML test takes as part of a tag name. */
    private fun isWordChar(char: Char?): Boolean =
        char != null && (char.isLetterOrDigit() || char == '_' || char == '-')

    /** Whether the bracketed run at [open] matches `<[%w_-]*[^%w_-:>]`, Wiktionary's test for an HTML tag. */
    private fun looksLikeHtml(open: Int, close: Int): Boolean {
        var at = open + 1
        while (at < close && isWordChar(units[at].char)) at++
        if (at >= close) return false
        val next = units[at].char
        return next == null || next != ':'
    }

    internal fun text(from: Int, to: Int): String = buildString {
        for (at in from until to) append(units[at].text)
    }

    private fun markup(from: Int, to: Int): Markup {
        val nodes = mutableListOf<Node>()
        val run = StringBuilder()
        for (at in from until to) {
            val node = units[at].node
            if (node == null) run.append(units[at].text)
            else {
                if (run.isNotEmpty()) nodes += TextNode(run.toString()).also { run.clear() }
                nodes += node
            }
        }
        if (run.isNotEmpty()) nodes += TextNode(run.toString())
        return Markup(nodes)
    }

    private fun offsets(from: Int, to: Int): IntRange {
        val start = units.getOrNull(from)?.offset ?: units.lastOrNull()?.let { it.offset + it.length } ?: 0
        val end = units.getOrNull(to - 1)?.let { it.offset + it.length } ?: start
        return start until end
    }

    internal companion object {
        fun isPrefixChar(char: Char): Boolean =
            char in 'a'..'z' ||
                char in 'A'..'Z' ||
                char in '0'..'9' ||
                char == '+' ||
                char == '_' ||
                char == '-'

        /** The units of [nodes]: a character for each character of text, and each other node as one. */
        fun units(nodes: List<Node>): List<ScanUnit> {
            val units = mutableListOf<ScanUnit>()
            var offset = 0
            for (node in nodes) {
                if (node is TextNode) {
                    node.text.forEach { units += ScanUnit(it, null, offset++, it.toString()) }
                } else {
                    val written = node.serialize()
                    units += ScanUnit(null, node, offset, written)
                    offset += written.length
                }
            }
            return units
        }

        /**
         * For each `<` and `[` of text, the index of the `>` or `]` that closes it, or -1: brackets nest, and
         * one closed in the wrong order is text, as Wiktionary's balanced runs take it.
         */
        fun pairs(units: List<ScanUnit>): IntArray {
            val closing = IntArray(units.size) { -1 }
            val open = ArrayDeque<Int>()
            units.forEachIndexed { at, unit ->
                when (unit.char) {
                    '<',
                    '[' -> open.addLast(at)
                    '>',
                    ']' -> {
                        val wanted = if (unit.char == '>') '<' else '['
                        val top = open.lastOrNull()
                        if (top != null && units[top].char == wanted) closing[open.removeLast()] = at
                    }
                }
            }
            return closing
        }

        /** The modifiers in [value] written in doubled brackets: `<<name:x>>`. */
        fun subModifiers(value: Markup): List<InlineModifier> {
            val scanner = ModifierScanner(value, null, ParseOptions.DEFAULT)
            return scanner.doubled().mapNotNull { [open, close] ->
                (scanner.modifier(open + 1, close - 1, mutableListOf()) as? ModifiedTerm.Piece.Modifier)
                    ?.modifier
            }
        }

        /** [value] as text without its doubled-bracket sub-modifiers. */
        fun withoutSubModifiers(value: Markup): String {
            val scanner = ModifierScanner(value, null, ParseOptions.DEFAULT)
            val doubled = scanner.doubled()
            return buildString {
                var at = 0
                for ([open, close] in doubled) {
                    append(scanner.text(at, open))
                    at = close + 1
                }
                append(scanner.text(at, scanner.units.size))
            }
        }

        /**
         * [text] with each `<` and `>` that has no partner written as an entity, so it cannot end a modifier.
         */
        fun balanced(text: String): String {
            val units = units(Wikitext.parse(text).nodes)
            val closing = pairs(units)
            val closed = closing.filter { it >= 0 }.toSet()
            return buildString {
                units.forEachIndexed { at, unit ->
                    when {
                        unit.char == '<' && closing[at] < 0 -> append("&lt;")
                        unit.char == '>' && at !in closed -> append("&gt;")
                        else -> append(unit.text)
                    }
                }
            }
        }

        /** [text] with each comma Wiktionary would cut at written `\,`. */
        fun escapeCommas(text: String): String {
            val units = units(Wikitext.parse(text).nodes)
            val closing = pairs(units)
            return buildString {
                var at = 0
                while (at < units.size) {
                    val close = closing[at]
                    if (close >= 0) {
                        for (inner in at..close) append(units[inner].text)
                        at = close + 1
                    } else {
                        if (units[at].node == null && Split.Comma.length(units, at) > 0) append('\\')
                        append(units[at].text)
                        at++
                    }
                }
            }
        }

        /**
         * [text] with every `<` and `>` of its text written as an entity, so none of it reads as a modifier.
         */
        fun plain(text: String): String =
            units(Wikitext.parse(text).nodes).joinToString("") {
                when (it.char) {
                    '<' -> "&lt;"
                    '>' -> "&gt;"
                    else -> it.text
                }
            }

        /** The modifier written exactly as [text], which must be one. */
        fun single(text: String): InlineModifier = InlineModifiers.parseTerm(text).modifiers.single()
    }
}

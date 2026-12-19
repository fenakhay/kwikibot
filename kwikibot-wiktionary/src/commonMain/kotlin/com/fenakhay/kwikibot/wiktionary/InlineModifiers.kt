package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.TextNode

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

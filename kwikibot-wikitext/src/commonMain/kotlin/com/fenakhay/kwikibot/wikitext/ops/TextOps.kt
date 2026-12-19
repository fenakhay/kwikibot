package com.fenakhay.kwikibot.wikitext.ops

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.TextScope
import com.fenakhay.kwikibot.wikitext.internal.NodeStack
import com.fenakhay.kwikibot.wikitext.internal.Rebuild
import com.fenakhay.kwikibot.wikitext.internal.TagNames
import com.fenakhay.kwikibot.wikitext.internal.children
import com.fenakhay.kwikibot.wikitext.node.Argument
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.ExternalLink
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.node.TextNode
import com.fenakhay.kwikibot.wikitext.node.WikiLink

/**
 * Replaces text matching [pattern], leaving markup alone.
 *
 * The replacement runs only on text nodes [scope] allows, so a rename that should not touch template
 * parameters or the inside of a `<nowiki>` block does not, without anyone writing a regex to describe where
 * those are.
 *
 * ```
 * code.replaceText(Regex("colour"), "color")            // prose only
 * code.replaceText(Regex("colour"), "color", TextScope.EVERYWHERE)
 * ```
 */
public fun Markup.replaceText(
    pattern: Regex,
    replacement: String,
    scope: TextScope = TextScope.PROSE,
): Markup = replaceText(pattern, scope) { replacement }

/** Replaces text matching [pattern], computing each replacement from the match. */
public fun Markup.replaceText(
    pattern: Regex,
    scope: TextScope = TextScope.PROSE,
    replacement: (MatchResult) -> String,
): Markup = TextReplacement(pattern, scope, replacement).rebuild(this)

/** Whether any text this [scope] allows matches [pattern]. */
public fun Markup.containsText(pattern: Regex, scope: TextScope = TextScope.PROSE): Boolean =
    textIn(scope).any { pattern.containsMatchIn(it) }

/** The text this [scope] allows, node by node. */
public fun Markup.textIn(scope: TextScope): List<String> = buildList {
    val pending = NodeStack().apply { push(nodes) }
    while (true) {
        when (val node = pending.next() ?: break) {
            is TextNode -> add(node.text)
            is Comment -> if (scope.comments) add(node.contents)
            else -> node.scoped(scope).asReversed().forEach { pending.push(it.nodes) }
        }
    }
}

/**
 * The text [scope] allows replaced, node by node, in the order it is written, and nothing else touched.
 *
 * A link's target, a template, a heading, an attribute and a comment are text to replace only when [scope]
 * says so, and the inside of a raw tag only when it says so too. An external link's URL never is.
 *
 * Some text is a link target without being written as one: the `link=` of a file link, each file a
 * `<gallery>` line names, and all of an `<imagemap>` but its links. Those are left alone too unless [scope]
 * allows link targets, while a file's caption is prose like any other.
 */
private class TextReplacement(
    private val pattern: Regex,
    private val scope: TextScope,
    private val replacement: (MatchResult) -> String,
) : Rebuild(settles = true, chooses = true) {

    override fun before(node: Node): Any? {
        if (scope.linkTargets) return DESCEND
        return when (node) {
            is WikiLink if node.text != null && isFile(node.title) ->
                node.copy(text = guarded(node.text, eachLineNamesAFile = false))

            is Tag if node.contents != null && enters(node) && node.name.lowercase() == GALLERY ->
                node.copy(contents = guarded(node.contents, eachLineNamesAFile = true))

            is Tag if node.contents != null && enters(node) && node.name.lowercase() == IMAGEMAP ->
                node.copy(
                    contents = Markup(node.contents.nodes.map { if (it is TextNode) it else inner(it) })
                )

            else -> DESCEND
        }
    }

    /**
     * [markup] with its prose replaced and its link targets kept: each `|`-separated part that starts with
     * `link=`, and with [eachLineNamesAFile] the part before the first `|` of each line.
     */
    private fun guarded(markup: Markup, eachLineNamesAFile: Boolean): Markup {
        var keeping = eachLineNamesAFile || startsWithLink(markup)
        val nodes =
            markup.nodes.map { node ->
                if (node !is TextNode) return@map if (keeping) node else inner(node)
                val text = buildString {
                    var start = 0
                    while (true) {
                        val end =
                            node.text.indexOfAny(charArrayOf('|', '\n'), start).let {
                                if (it < 0) node.text.length else it
                            }
                        val part = node.text.substring(start, end)
                        append(if (keeping) part else replaced(part) ?: part)
                        if (end == node.text.length) break
                        val separator = node.text[end]
                        append(separator)
                        keeping =
                            if (separator == '\n') eachLineNamesAFile
                            else node.text.substring(end + 1).trimStart().startsWith(LINK, ignoreCase = true)
                        start = end + 1
                    }
                }
                if (text == node.text) node else TextNode(text)
            }
        return Markup(nodes)
    }

    private fun startsWithLink(markup: Markup): Boolean {
        val first = markup.nodes.firstOrNull()
        return first is TextNode && first.text.trimStart().startsWith(LINK, ignoreCase = true)
    }

    /** [node] rebuilt on its own: a node is rebuilt into one node here, never into none. */
    private fun inner(node: Node): Node = rebuild(Markup(listOf(node))).nodes.single()

    private fun isFile(title: String): Boolean =
        title.trimStart(':').substringBefore(':', "").trim().lowercase() in FILE_NAMESPACES

    override fun enters(node: Node): Boolean =
        when (node) {
            is Template -> scope.templates
            is Heading -> scope.headings
            is Tag -> (!node.isRaw && !node.name.equals(CODE, ignoreCase = true)) || scope.rawTags
            else -> true
        }

    /** Rewriting a link's target silently repoints the link at a different page, so it is opt-in. */
    override fun visits(node: Node, slot: Int): Boolean =
        when (node) {
            is WikiLink -> slot > 0 || scope.linkTargets
            is ExternalLink -> slot > 0
            is Tag -> slot == 0 || scope.tagAttributes
            is Argument -> slot > 0 || scope.templates
            else -> true
        }

    override fun rebuilt(original: Node, node: Node): Node =
        when (node) {
            is TextNode -> {
                val text = replaced(node.text)
                if (text == null) node else TextNode(text)
            }
            is Comment -> {
                val contents = if (scope.comments) replaced(node.contents) else null
                if (contents == null) node else node.copy(contents = contents)
            }
            else -> node
        }

    /** [text] with [pattern] replaced, or `null` when that changes nothing. */
    private fun replaced(text: String): String? = pattern.replace(text, replacement).takeIf { it != text }
}

/**
 * The wikicode inside this node, one with something nested in it or an entity, that [scope] allows reading.
 */
private fun Node.scoped(scope: TextScope): List<Markup> =
    when (this) {
        is Template -> if (scope.templates) children() else emptyList()
        is WikiLink -> listOfNotNull(text, target.takeIf { scope.linkTargets })
        is Heading -> if (scope.headings) listOf(title) else emptyList()
        is Tag -> scopedInTag(scope)
        is ExternalLink -> listOfNotNull(title)
        is Argument -> listOfNotNull(name.takeIf { scope.templates }, default)
        else -> children()
    }

/** The wikicode inside this tag, its attributes included, that [scope] allows reading. */
private fun Tag.scopedInTag(scope: TextScope): List<Markup> =
    when {
        isRaw && !scope.rawTags -> emptyList()
        scope.tagAttributes -> children()
        else -> listOfNotNull(contents)
    }

/**
 * Whether this tag's contents are not prose for a text operation, as the parser found or a caller built it.
 */
private val Tag.isRaw: Boolean
    get() = TagNames.isRaw(this)

private const val GALLERY = "gallery"
private const val IMAGEMAP = "imagemap"
private const val LINK = "link="
private val FILE_NAMESPACES = ParseOptions.DEFAULT.fileNamespaces.map { it.lowercase() }.toSet()

/** `<code>`, whose contents are code to display, not prose: [mapNodes] leaves it alone too. */
private const val CODE = "code"

package com.fenakhay.kwikibot.bot.fix

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.log.LogDetails
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.node.TextNode
import com.fenakhay.kwikibot.wikitext.node.WikiLink
import kotlinx.coroutines.flow.firstOrNull

/** What [RedirectFixer.examine] decides for one redirect. */
public sealed interface RedirectFix {

    /**
     * Point the redirect at [target] by saving [text].
     *
     * @property target an existing page that is not a redirect, with the section to point at, if any.
     * @property text the redirect's text, pointing at [target].
     * @property bypassed the redirect it pointed at, when it was a double redirect.
     * @property movedFrom the missing page whose move led to [target], when it was a broken redirect.
     */
    public data class Retarget(
        val target: Title.Local,
        val text: String,
        val bypassed: Title.Local?,
        val movedFrom: Title.Local?,
    ) : RedirectFix

    /** The redirect leads to [missing], which does not exist and was not moved: it is for deletion. */
    public data class Broken(val missing: Title.Local) : RedirectFix

    /** Nothing is to be done with the redirect, for [reason]. */
    public data class Leave(val reason: String) : RedirectFix
}

/**
 * Works out where a redirect should point, for a bot that fixes double and broken redirects.
 *
 * A redirect is followed to the end of its chain, not one step, so that a double redirect is never pointed at
 * a missing page and a broken one never at a redirect: fixing either kind gives the answer fixing the other
 * would, and two bots fixing them do not undo each other. A missing page that was moved is followed to where
 * it went. A chain that comes back on itself, leaves the wiki or runs longer than [maxHops] is left alone, as
 * is a section the page at the end does not have.
 *
 * A broken redirect is left alone when it holds more than a redirect, text or links that deleting it would
 * lose, and when it points at a user page, which may show the user's global page from Meta.
 *
 * ```
 * val fixer = RedirectFixer(wiki)
 * when (val fix = fixer.examine(page)) {
 *     is RedirectFix.Retarget -> Edit(fix.text, "Fixing a redirect")
 *     is RedirectFix.Broken, is RedirectFix.Leave -> null
 * }
 * ```
 *
 * @param wiki the wiki the redirects are on.
 * @param maxHops how many pages of a chain are read before giving up on it.
 */
public class RedirectFixer(private val wiki: Wiki, private val maxHops: Int = DEFAULT_HOPS) {

    /** What to do with [redirect], read from the wiki now. */
    public suspend fun examine(redirect: PageContent): RedirectFix {
        val target = redirect.redirectTarget ?: return RedirectFix.Leave("not a redirect")
        val first = target as? Title.Local ?: return RedirectFix.Leave(OFF_WIKI)
        return when (val chain = Walk(redirect.title.page(), first).run()) {
            is Chain.Stuck -> RedirectFix.Leave(chain.reason)
            is Chain.Missing -> broken(redirect, chain.page)
            is Chain.Ends -> retarget(redirect, first.page(), chain)
        }
    }

    /**
     * Whether [redirect] was left behind when its page was moved, as most redirects are. A redirect fixed
     * past one that was not, made by hand, may need fixing back if that one is turned into a page again.
     */
    public suspend fun wasLeftByMove(redirect: Title.Local): Boolean = movedTo(redirect.page()) != null

    /**
     * Whether saving [text] on [page] would bring back what its last edit replaced: two bots fixing the same
     * redirect differently undo each other's edits this way, and a person had better look.
     */
    public suspend fun wouldUndoLastEdit(page: PageContent, text: String): Boolean {
        val last = wiki.revisions.history(page.ref, limit = 1).firstOrNull()
        val before = last?.parentId?.let { wiki.revisions.contentAt(it) }
        return before?.text == text
    }

    /**
     * Whether [page] holds more than its redirect: text, links or headings, beyond the categories, templates
     * and comments a redirect may carry.
     */
    public fun holdsMoreThanRedirect(page: PageContent): Boolean {
        val rest = page.text.lineSequence().dropWhile { it.isBlank() }.drop(1).joinToString("\n")
        return Wikitext.parse(rest).nodes.any { isContent(it) }
    }

    private fun broken(redirect: PageContent, missing: Title.Local): RedirectFix =
        when {
            missing.namespace == Namespace.USER ->
                RedirectFix.Leave("it points at a user page, which may be the user's global one")
            holdsMoreThanRedirect(redirect) -> RedirectFix.Leave("it holds more than a redirect")
            else -> RedirectFix.Broken(missing)
        }

    private suspend fun retarget(redirect: PageContent, first: Title.Local, chain: Chain.Ends): RedirectFix {
        val fragment = chain.fragment
        if (chain.page == first) return RedirectFix.Leave("its target is not a redirect")
        if (fragment != null && !hasAnchor(chain.page, fragment)) {
            return RedirectFix.Leave("${wiki.namespaces.format(chain.page)} has no section $fragment")
        }
        val target = chain.page.copy(fragment = fragment)
        val text = pointedAt(redirect.text, target)
        return if (text == null || text == redirect.text) RedirectFix.Leave("no link to change")
        else RedirectFix.Retarget(target, text, chain.bypassed, chain.movedFrom)
    }

    /** [text] with its redirect pointing at [target], or `null` when it has no link to point. */
    private fun pointedAt(text: String, target: Title.Local): String? {
        val code = Wikitext.parse(text)
        val link = code.wikilinks().firstOrNull() ?: return null
        val forced = target.namespace == Namespace.CATEGORY || target.namespace == Namespace.FILE
        val written = buildString {
            if (forced) append(':')
            append(wiki.namespaces.format(target.page()))
            target.fragment?.let { append('#').append(it) }
        }
        return code.replace(link, link.copy(target = Markup.of(written))).serialize()
    }

    /** Whether [page] has a heading or an element that [fragment] links to. */
    private suspend fun hasAnchor(page: Title.Local, fragment: String): Boolean {
        val anchor = fragment.replace(' ', '_')
        val ref = wiki.ref(page)
        return wiki.renderer.sections(ref).any { it.anchor == anchor } ||
            "id=\"${escaped(anchor)}\"" in wiki.renderer.render(ref)
    }

    /** Where [page] was last moved to, or `null` when it never was. */
    private suspend fun movedTo(page: Title.Local): Title.Local? {
        val entry = wiki.logs.events(type = MOVE, page = wiki.ref(page), limit = 1).firstOrNull()
        return (entry?.details as? LogDetails.Move)?.target
    }

    private fun isContent(node: Node): Boolean =
        when (node) {
            is TextNode -> node.text.isNotBlank()
            is Comment,
            is Template -> false
            is WikiLink -> (wiki.parse(node.title) as? Title.Local)?.namespace != Namespace.CATEGORY
            else -> true
        }

    /** One redirect's chain, read a page at a time. */
    private inner class Walk(start: Title.Local, private val first: Title.Local) {
        private val seen = mutableSetOf(start)
        private var current = first.page()
        private var fragment = first.fragment
        private var bypassed: Title.Local? = null
        private var movedFrom: Title.Local? = null

        suspend fun run(): Chain {
            repeat(maxHops) {
                step()?.let {
                    return it
                }
            }
            return Chain.Stuck("more than $maxHops redirects in a row")
        }

        /** Reads the next page of the chain, giving where the chain ends once it does. */
        private suspend fun step(): Chain? {
            if (!seen.add(current)) return Chain.Stuck("a redirect loop")
            val content = wiki.pages.content(wiki.ref(current))
            val next = content?.redirectTarget
            return when {
                content == null -> moved()
                next == null -> Chain.Ends(current, fragment, bypassed, movedFrom)
                next !is Title.Local -> Chain.Stuck(OFF_WIKI)
                else -> {
                    if (bypassed == null && current == first.page()) bypassed = current
                    fragment = fragment ?: next.fragment
                    current = next.page()
                    null
                }
            }
        }

        private suspend fun moved(): Chain? {
            val destination = movedTo(current) ?: return Chain.Missing(current)
            movedFrom = movedFrom ?: current
            current = destination.page()
            return null
        }
    }

    /** Where a chain came to. */
    private sealed interface Chain {
        data class Ends(
            val page: Title.Local,
            val fragment: String?,
            val bypassed: Title.Local?,
            val movedFrom: Title.Local?,
        ) : Chain

        data class Missing(val page: Title.Local) : Chain

        data class Stuck(val reason: String) : Chain
    }

    /** What a redirect fixer needs to know. */
    public companion object {
        /** How many pages of a chain are read unless told otherwise. */
        public const val DEFAULT_HOPS: Int = 10

        private const val MOVE = "move"
        private const val OFF_WIKI = "it does not point at a page on this wiki"

        private fun Title.Local.page(): Title.Local = copy(fragment = null)

        private fun escaped(anchor: String): String =
            anchor.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
    }
}

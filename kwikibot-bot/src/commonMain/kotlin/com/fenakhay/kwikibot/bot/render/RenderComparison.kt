package com.fenakhay.kwikibot.bot.render

import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.ParseProperty
import com.fenakhay.kwikibot.client.service.RenderRequest
import com.fenakhay.kwikibot.client.service.TemplateSandbox
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.render.ParsedPage
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull

/**
 * Renders pages twice, with the wiki's templates and modules and with those in [sandbox], and says what
 * changes: categories, errors, Lua time and the HTML.
 *
 * Every module in the sandbox stands in for the wiki's at once, so modules that `require` each other are
 * tested together, as they will be once saved. Both renders parse the page's current wikitext fresh, so a
 * stale copy in the parser cache does not show up as a change.
 *
 * ```
 * val sandbox = TemplateSandbox(prefixes = listOf("User:Me/sandbox"))
 * RenderComparison(wiki, sandbox).compare(wiki.lists.transclusions(wiki.ref("Module:links"))).collect { … }
 * ```
 *
 * @param wiki the wiki to render on, which needs the TemplateSandbox extension.
 * @param sandbox the templates and modules to try: under prefixes, and one given as text.
 */
public class RenderComparison(private val wiki: Wiki, private val sandbox: TemplateSandbox) {

    /** How [ref] renders each way, or `null` when there is no such page. */
    public suspend fun compare(ref: PageRef): RenderDifference? {
        val content = wiki.pages.content(ref) ?: return null
        val request = RenderRequest(text = content.text, context = ref, properties = PROPERTIES)
        val before = wiki.renderer.parse(request)
        val after = wiki.renderer.parse(request.copy(sandbox = sandbox))
        val [errorsBefore, errorsAfter] = listOf(errors(before.html), errors(after.html))
        val [categoriesBefore, categoriesAfter] = listOf(categories(before), categories(after))
        return RenderDifference(
            ref = ref,
            categoriesAdded = categoriesAfter - categoriesBefore.toSet(),
            categoriesRemoved = categoriesBefore - categoriesAfter.toSet(),
            errorsAdded = errorsAfter - errorsBefore.toSet(),
            errorsRemoved = errorsBefore - errorsAfter.toSet(),
            diff = htmlDiff(before.html.orEmpty(), after.html.orEmpty(), wiki.namespaces.format(ref.title)),
            luaTimeBefore = before.limitReport?.luaTime,
            luaTimeAfter = after.limitReport?.luaTime,
        )
    }

    /** How each of [pages] renders each way, skipping those that do not exist, in order. */
    public fun compare(pages: Flow<PageRef>): Flow<RenderDifference> = pages.mapNotNull { compare(it) }

    private fun categories(page: ParsedPage): List<String> = page.categories.map { it.title.text }.distinct()

    /** Saving templates and modules where a sandbox can find them. */
    public companion object {
        private val PROPERTIES =
            setOf(ParseProperty.TEXT, ParseProperty.CATEGORIES, ParseProperty.LIMIT_REPORT)
        private val COMMENT = Regex("""<!--[\s\S]*?-->""")
        private val ERROR =
            Regex(
                """<(strong|span|div|p)\b[^>]*\bclass="[^"]*\b(?:error|scribunto-error)\b[^"]*"[^>]*>""" +
                    """([\s\S]*?)</\1>"""
            )
        private val TAG = Regex("<[^>]+>")
        private val MODULE = Namespace(MODULE_NAMESPACE)
        private const val MODULE_NAMESPACE = 828
        private const val DIFF_CONTEXT = 1
        private const val MOST_DIFF_LINES = 200

        /** The model a Lua module is saved with outside the Module namespace. */
        public const val SCRIBUNTO: String = "Scribunto"

        /**
         * Saves each of [modules], a page and the text to try for it, as a copy under [prefix] that a sandbox
         * with that prefix reads in its place: `Module:links` as `<prefix>/Module:links`. A module is saved
         * as Lua, which needs the `editcontentmodel` right outside the Module namespace.
         *
         * @return what the wiki made of each save, in the order of [modules].
         */
        public suspend fun upload(
            wiki: Wiki,
            prefix: String,
            modules: Map<Title.Local, String>,
            summary: String = "Sandbox copy for kwikibot compare-render",
        ): List<EditOutcome> = modules.map { [title, text] ->
            wiki.pages.edit(wiki.ref("$prefix/${wiki.namespaces.format(title)}")) {
                this.text = text
                this.summary = summary
                bot = false
                if (title.namespace == MODULE) contentModel = SCRIBUNTO
            }
        }

        /** The errors [html] shows, as their text, each once. */
        internal fun errors(html: String?): List<String> =
            ERROR.findAll(html.orEmpty())
                .map { it.groupValues[2].replace(TAG, "").replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .toList()

        /** A diff of two renders of a page, a tag to a line, without the comments the parser adds. */
        internal fun htmlDiff(before: String, after: String, title: String): String {
            val [old, new] = listOf(before, after).map { it.replace(COMMENT, "").replace(">", ">\n") }
            if (old == new) return ""
            val lines = Diffs.unified(old, new, title, DIFF_CONTEXT).lines()
            return if (lines.size <= MOST_DIFF_LINES) lines.joinToString("\n")
            else
                (lines.take(MOST_DIFF_LINES) + "… (${lines.size - MOST_DIFF_LINES} more lines)").joinToString(
                    "\n"
                )
        }
    }
}

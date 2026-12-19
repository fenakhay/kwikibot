package com.fenakhay.kwikibot.bot.render

import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.time.Duration

/**
 * How one page renders with the sandboxed templates and modules, against how it renders with the wiki's own.
 *
 * @property ref the page.
 * @property categoriesAdded the categories the sandbox puts the page in that the wiki's own do not.
 * @property categoriesRemoved the categories it takes the page out of.
 * @property errorsAdded the errors, a Lua error among them, the page shows only with the sandbox.
 * @property errorsRemoved the errors it shows only without.
 * @property diff a unified diff of the page's HTML, empty when it renders the same.
 * @property luaTimeBefore how long its Lua took with the wiki's modules, when the wiki said.
 * @property luaTimeAfter how long it took with the sandbox's.
 */
public data class RenderDifference(
    val ref: PageRef,
    val categoriesAdded: List<String>,
    val categoriesRemoved: List<String>,
    val errorsAdded: List<String>,
    val errorsRemoved: List<String>,
    val diff: String,
    val luaTimeBefore: Duration? = null,
    val luaTimeAfter: Duration? = null,
) {
    /** Whether the page renders any differently. */
    public val changed: Boolean
        get() = diff.isNotEmpty() || categoriesAdded.isNotEmpty() || categoriesRemoved.isNotEmpty()

    /** Whether the sandbox gives the page an error it did not have. */
    public val broken: Boolean
        get() = errorsAdded.isNotEmpty()
}

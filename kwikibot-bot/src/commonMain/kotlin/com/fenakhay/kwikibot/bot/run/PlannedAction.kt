package com.fenakhay.kwikibot.bot.run

/**
 * What an [actionRun] would do to one page: a [description] for people, which a dry run lists and a run that
 * acts reports, and the work itself, which only a run that acts calls.
 *
 * ```
 * PlannedAction("delete ${wiki.namespaces.format(page.title)}") { wiki.pages.delete(page, "Empty category") }
 * ```
 *
 * @property description what it does, `delete Category:Empty`.
 * @property perform does it. A [com.fenakhay.kwikibot.model.WikiError], [IllegalArgumentException] or
 *   [IllegalStateException] it throws fails the page; one that says the account was refused stops the run.
 */
public class PlannedAction(public val description: String, public val perform: suspend () -> Unit) {
    /** [description]. */
    override fun toString(): String = description
}

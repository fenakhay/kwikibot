package com.fenakhay.kwikibot.bindings.bot

/**
 * One page a plain run could not do.
 *
 * @property title the page's title.
 * @property kind `"refused"` when the wiki refused the edit, `"failed"` when the wiki could not serve the
 *   page.
 * @property detail what went wrong.
 */
public data class RunProblem(val title: String, val kind: String, val detail: String)

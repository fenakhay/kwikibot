package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.model.WikiError

/**
 * A change to a page that is not an edit, such as a move, a deletion, a protection or an upload, for [act] to
 * make once `--save` allows it.
 *
 * @property description what it does, as a person reads it before letting it happen: `delete Sandbox`.
 * @property perform makes the change. A [WikiError] it throws fails the page, and one that says the account
 *   or the wiki can go no further stops the run.
 */
public class PageAction(public val description: String, public val perform: suspend () -> Unit)

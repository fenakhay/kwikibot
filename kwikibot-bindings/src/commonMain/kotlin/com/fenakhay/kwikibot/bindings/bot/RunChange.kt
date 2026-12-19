package com.fenakhay.kwikibot.bindings.bot

import com.fenakhay.kwikibot.model.RevisionId

/**
 * One page a plain run changed, or would change.
 *
 * @property title the page's title.
 * @property diff the change as a unified diff, empty when the run did not keep the texts.
 * @property revision the revision saved, or `null` when the run did not save it.
 */
public data class RunChange(val title: String, val diff: String, val revision: RevisionId?)

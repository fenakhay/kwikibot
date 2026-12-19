package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.value.EntityId

/**
 * A sitelink the write would add is already on [other]: a page can be linked from one item only.
 *
 * Usually the two items are about the same thing, and the answer is a merge rather than a second link.
 */
public class SiteLinkConflict(
    code: String,
    info: String,
    module: String?,
    messageKey: String,
    other: EntityId?,
) : EntityConflict(code, info, module, messageKey, other)

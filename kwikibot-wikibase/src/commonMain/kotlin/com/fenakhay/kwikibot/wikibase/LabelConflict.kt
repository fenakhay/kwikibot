package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.value.EntityId

/**
 * A label the write would set clashes with [other]'s: an item's label and description together, or a
 * property's label alone, have to be unique in a language.
 */
public class LabelConflict(
    code: String,
    info: String,
    module: String?,
    messageKey: String,
    other: EntityId?,
) : EntityConflict(code, info, module, messageKey, other)

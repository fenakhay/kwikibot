package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.value.EntityId

/** One hit from an entity search: enough to choose between candidates, not the whole entity. */
public data class EntityMatch(
    /** The entity found. */
    val id: EntityId,
    /** Its label in the language searched, absent where it has none. */
    val label: String?,
    /** Its description, which is what usually separates two candidates. */
    val description: String?,
)

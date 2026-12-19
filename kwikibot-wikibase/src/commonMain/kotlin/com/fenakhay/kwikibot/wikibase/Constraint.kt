package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.value.EntityId

/** A constraint, as a property's `property constraint` statement defines it. */
public data class Constraint(
    /** The id of the statement on the property that defines the constraint, `P31$…`. */
    val id: String,
    /** The item for the constraint's type, `Q21503250` for a type constraint. */
    val type: EntityId,
    /** The type's label in the wiki's language, absent when the repository gave none. */
    val typeLabel: String?,
    /**
     * Where the constraint is defined, as the repository writes the link: often without a scheme, as
     * `//www.wikidata.org/wiki/Property:P31#P31$…`.
     */
    val link: String?,
)

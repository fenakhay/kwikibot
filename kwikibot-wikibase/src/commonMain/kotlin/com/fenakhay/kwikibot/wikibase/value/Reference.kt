package com.fenakhay.kwikibot.wikibase.value

/** A source cited for a statement. */
public data class Reference(
    /** The snaks that make up the citation, such as a URL and a retrieval date. */
    val snaks: List<Snak>
) {
    /** The snaks for one property of this reference. */
    public operator fun get(property: EntityId): List<Snak> = snaks.filter { it.property == property }
}

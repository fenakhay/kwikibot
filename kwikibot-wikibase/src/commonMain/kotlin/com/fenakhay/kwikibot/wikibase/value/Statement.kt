package com.fenakhay.kwikibot.wikibase.value

/** One statement on an entity: what it says, how strongly, with what qualifications and sources. */
public data class Statement(
    /** What the statement asserts. */
    val mainSnak: Snak,
    /** Wikibase's id for it, absent for a statement not yet saved. */
    val id: String? = null,
    /** How much weight it carries against others for the same property. */
    val rank: Rank = Rank.NORMAL,
    /** Conditions on the assertion: a point in time, a place, a determination method. */
    val qualifiers: List<Snak> = emptyList(),
    /** The sources cited for it. */
    val references: List<Reference> = emptyList(),
) {
    /** The property this statement is about. */
    val property: EntityId
        get() = mainSnak.property

    /** The value, or `null` when the statement says there is none or that it is unknown. */
    val value: DataValue?
        get() = (mainSnak as? Snak.Value)?.value

    /** The qualifiers for one property. */
    public fun qualifiers(property: EntityId): List<Snak> = qualifiers.filter { it.property == property }
}

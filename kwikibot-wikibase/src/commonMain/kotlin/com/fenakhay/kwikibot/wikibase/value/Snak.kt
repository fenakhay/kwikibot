package com.fenakhay.kwikibot.wikibase.value

/**
 * One property-value assertion.
 *
 * Wikibase distinguishes three things a statement can say about a property: a value, that there is no value,
 * and that there is a value but it is unknown. Collapsing the last two into `null` loses the difference
 * between "has no children" and "children not recorded".
 */
public sealed interface Snak {

    /** The property this snak is about. */
    public val property: EntityId

    /** The property has this value. */
    public data class Value(
        /** The property being asserted. */
        override val property: EntityId,
        /** What it is asserted to be. */
        val value: DataValue,
        /** The property's declared datatype, when the response carried it. */
        val dataType: String? = null,
    ) : Snak

    /** The property has no value, stated deliberately. */
    public data class NoValue(override val property: EntityId) : Snak

    /** The property has a value, but it is not known. */
    public data class SomeValue(override val property: EntityId) : Snak
}

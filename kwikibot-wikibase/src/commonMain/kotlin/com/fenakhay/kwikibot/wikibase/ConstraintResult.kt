package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.value.EntityId

/** What a check of one constraint on one snak of a statement found. */
public data class ConstraintResult(
    /** The statement checked, by its GUID. */
    val statementId: String,
    /** The statement's own property, the one its main snak has. */
    val property: EntityId,
    /** Where on the statement the snak checked is. */
    val place: ConstraintPlace,
    /** The property of the snak checked, whose constraint this is: [property] itself for the main snak. */
    val snakProperty: EntityId,
    /** What the check found. */
    val status: ConstraintStatus,
    /** The constraint checked. */
    val constraint: Constraint,
    /**
     * What is wrong, as plain text: the repository's message with its markup taken out and its entities
     * decoded. Absent when there is nothing to say, as for [ConstraintStatus.COMPLIANCE].
     */
    val message: String?,
)

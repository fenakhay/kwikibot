package com.fenakhay.kwikibot.bindings.wikibase

import com.fenakhay.kwikibot.wikibase.ConstraintStatus
import com.fenakhay.kwikibot.wikibase.EntityService
import com.fenakhay.kwikibot.wikibase.SavedForm
import com.fenakhay.kwikibot.wikibase.SavedSense
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Statement

/** The statuses a constraint check reports: [statuses], or [ConstraintStatus.DEFAULT] unless given. */
public fun constraintStatusesOf(statuses: Collection<ConstraintStatus>?): Set<ConstraintStatus> =
    if (statuses == null) ConstraintStatus.DEFAULT else statuses.toSet()

/** Merges the item [from] into [into], overwriting none of the conflicting parts unless told. */
public suspend fun EntityService.mergeItemsWithDefaults(
    from: String,
    into: String,
    ignoreConflicts: Collection<String>? = null,
    summary: String? = null,
) {
    mergeItems(EntityId(from), EntityId(into), ignoreConflicts?.toSet().orEmpty(), summary.orEmpty())
}

/**
 * Adds a form spelled [representations] to [lexeme], with no grammatical feature nor statement unless given.
 */
public suspend fun EntityService.addFormWithDefaults(
    lexeme: String,
    representations: Map<String, String>,
    grammaticalFeatures: Collection<String>? = null,
    statements: Map<EntityId, List<Statement>>? = null,
    baseRevision: Long? = null,
): SavedForm =
    addForm(
        EntityId(lexeme),
        representations,
        grammaticalFeatures?.map(::EntityId).orEmpty(),
        statements.orEmpty(),
        baseRevision,
    )

/**
 * Changes the form [form]: merging [representations] and removing [removeRepresentations], none unless given,
 * and replacing its grammatical features only when given.
 */
public suspend fun EntityService.editFormWithDefaults(
    form: String,
    representations: Map<String, String>? = null,
    grammaticalFeatures: Collection<String>? = null,
    removeRepresentations: Collection<String>? = null,
    baseRevision: Long? = null,
): SavedForm =
    editForm(
        EntityId(form),
        representations.orEmpty(),
        grammaticalFeatures?.map(::EntityId),
        removeRepresentations?.toSet().orEmpty(),
        baseRevision,
    )

/** Adds a sense meaning [glosses] to [lexeme], with no statement unless given. */
public suspend fun EntityService.addSenseWithDefaults(
    lexeme: String,
    glosses: Map<String, String>,
    statements: Map<EntityId, List<Statement>>? = null,
    baseRevision: Long? = null,
): SavedSense = addSense(EntityId(lexeme), glosses, statements.orEmpty(), baseRevision)

/** Changes the sense [sense]: merging [glosses] and removing [removeGlosses], none unless given. */
public suspend fun EntityService.editSenseWithDefaults(
    sense: String,
    glosses: Map<String, String>? = null,
    removeGlosses: Collection<String>? = null,
    baseRevision: Long? = null,
): SavedSense = editSense(EntityId(sense), glosses.orEmpty(), removeGlosses?.toSet().orEmpty(), baseRevision)

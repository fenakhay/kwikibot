import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.bindings.wikibase.addFormWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.addSenseWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.constraintStatusesOf
import com.fenakhay.kwikibot.bindings.wikibase.editFormWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.editSenseWithDefaults
import com.fenakhay.kwikibot.bindings.wikibase.mergeItemsWithDefaults
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.wikibase.Constraint as ClientConstraint
import com.fenakhay.kwikibot.wikibase.ConstraintResult as ClientConstraintResult
import com.fenakhay.kwikibot.wikibase.ConstraintStatus as ClientConstraintStatus
import com.fenakhay.kwikibot.wikibase.EntityEdit
import com.fenakhay.kwikibot.wikibase.EntityMatch as ClientEntityMatch
import com.fenakhay.kwikibot.wikibase.EntityService as ClientEntityService
import com.fenakhay.kwikibot.wikibase.SavedForm as ClientSavedForm
import com.fenakhay.kwikibot.wikibase.SavedSense as ClientSavedSense
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.wikibase
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/** What `wbgetentities` accepts in one request. */
@JsExport public const val ENTITY_BATCH_SIZE: Int = ClientEntityService.BATCH_SIZE

/** How many hits `wiki.entities.search` asks for unless told otherwise. */
@JsExport public const val ENTITY_SEARCH_LIMIT: Int = ClientEntityService.SEARCH_LIMIT

/**
 * The parts of an entity an edit sets. Everything is optional and what is left out is left alone, because
 * `wbeditentity` merges, unless [clear] says otherwise.
 */
@JsExport
public external interface EntityEditOptions {
    /** Labels to set, by language code. */
    public val labels: Record<String, String>?

    /** Descriptions to set, by language code. */
    public val descriptions: Record<String, String>?

    /** Aliases to set, by language code. Replaces the language entirely. */
    public val aliases: Record<String, Array<String>>?

    /** Sitelinks to set, by wiki database name. */
    public val siteLinks: Record<String, EntitySiteLink>?

    /** Statements to add or replace, by property. */
    public val statements: Record<String, Array<Claim>>?

    /** The edit summary. Wikibase prepends its own to it. */
    public val summary: String?

    /** Whether to flag the edit as a bot's; `true` unless given. */
    public val bot: Boolean?

    /** The revision the edit was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?

    /** Replace the entity with what this edit sets, deleting everything else on it. `false` unless given. */
    public val clear: Boolean?

    /** A lexeme's lemmas to set, by language code. Only a lexeme has them, and a blank one rejects. */
    public val lemmas: Record<String, String>?

    /** The item for the language a lexeme's word belongs to, such as `"Q1860"`. Only a lexeme has one. */
    public val lexemeLanguage: String?

    /** The item for a lexeme's part of speech, such as `"Q1084"`. Only a lexeme has one. */
    public val lexicalCategory: String?
}

/** The options of `addForm`. */
@JsExport
public external interface AddFormOptions {
    /** The items that make it this form, such as plural or genitive. None unless given. */
    public val grammaticalFeatures: Array<String>?

    /** Statements about the form, by property, none of them with an id. None unless given. */
    public val statements: Record<String, Array<Claim>>?

    /** The revision of the lexeme the form was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

/** The options of `editForm`. What is left out is left alone. */
@JsExport
public external interface EditFormOptions {
    /** Spellings to set, by language code. */
    public val representations: Record<String, String>?

    /** The form's grammatical features in full, replacing its own. */
    public val grammaticalFeatures: Array<String>?

    /** The languages whose spelling to remove. */
    public val removeRepresentations: Array<String>?

    /** The revision of the lexeme the change was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

/** The options of `addSense`. */
@JsExport
public external interface AddSenseOptions {
    /** Statements about the sense, by property, none of them with an id. None unless given. */
    public val statements: Record<String, Array<Claim>>?

    /** The revision of the lexeme the sense was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

/** The options of `editSense`. What is left out is left alone. */
@JsExport
public external interface EditSenseOptions {
    /** Glosses to set, by language code. */
    public val glosses: Record<String, String>?

    /** The languages whose gloss to remove. */
    public val removeGlosses: Array<String>?

    /** The revision of the lexeme the change was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?
}

/** The options of `checkConstraints` and `checkStatementConstraints`. */
@JsExport
public external interface CheckConstraintsOptions {
    /**
     * What to report, `["violation", "warning", "suggestion", "bad-parameters"]` unless given, which is what
     * is wrong. An empty list, or `"unknown"`, rejects before anything is sent.
     */
    public val statuses: Array<ConstraintStatus>?
}

/** A constraint, as a property's `property constraint` statement defines it. */
@JsExport
public class Constraint internal constructor(private val constraint: ClientConstraint) {

    /** The id of the statement on the property that defines it, such as `"P31$…"`. */
    public val id: String
        get() = constraint.id

    /** The item for its type, such as `"Q21503250"` for a type constraint. */
    public val type: String
        get() = constraint.type.value

    /** The type's label in the wiki's language, or `null`. */
    public val typeLabel: String?
        get() = constraint.typeLabel

    /** Where it is defined, as the repository writes the link, often without a scheme, or `null`. */
    public val link: String?
        get() = constraint.link
}

/** What a check of one constraint on one snak of a statement found. */
@JsExport
public class ConstraintResult internal constructor(private val result: ClientConstraintResult) {

    /** The statement checked, by its id. */
    public val statementId: String
        get() = result.statementId

    /** The statement's own property. */
    public val property: String
        get() = result.property.value

    /** Where on the statement the snak checked is: `"main"`, `"qualifier"` or `"reference"`. */
    public val place: ConstraintPlace
        get() = result.place.argumentName().unsafeCast<ConstraintPlace>()

    /** The property of the snak checked, whose constraint this is: `property` itself for the main snak. */
    public val snakProperty: String
        get() = result.snakProperty.value

    /** What the check found, `"unknown"` for a status this package does not know. */
    public val status: ConstraintStatus
        get() = result.status.argumentName().unsafeCast<ConstraintStatus>()

    /** The constraint checked. */
    public val constraint: Constraint
        get() = Constraint(result.constraint)

    /** What is wrong, as plain text, or `null` when there is nothing to say. */
    public val message: String?
        get() = result.message
}

/** A lexeme's form as a write saved it, with the revision the write made. */
@JsExport
public class SavedForm internal constructor(private val saved: ClientSavedForm) {

    /** The form as the repository has it now, its id included. */
    public val form: LexemeForm
        get() = LexemeForm(saved.form)

    /** The lexeme's revision after the write, for the next write's `baseRevision`. */
    public val revision: Double
        get() = saved.revision.toDouble()
}

/** A lexeme's sense as a write saved it, with the revision the write made. */
@JsExport
public class SavedSense internal constructor(private val saved: ClientSavedSense) {

    /** The sense as the repository has it now, its id included. */
    public val sense: LexemeSense
        get() = LexemeSense(saved.sense)

    /** The lexeme's revision after the write, for the next write's `baseRevision`. */
    public val revision: Double
        get() = saved.revision.toDouble()
}

/** Reading and writing a Wikibase repository's entities. Reached as `wiki.entities`. */
@JsExport
public class EntityService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    private val entities: ClientEntityService
        get() = wiki.wikibase()

    /** The entity [id], such as `"Q42"`, or `null` when there is none. */
    public fun entity(id: String): Promise<Entity?> = scope.promise {
        entities.entity(EntityId(id))?.let(::Entity)
    }

    /**
     * The entities [ids] names, by id, in as few requests as the wiki allows. An id that does not exist is
     * left out.
     */
    public fun entities(ids: Array<String>): Promise<Record<String, Entity>> = scope.promise {
        entities
            .entities(ids.map(::EntityId))
            .entries
            .associate { [id, entity] -> id.value to entity }
            .toRecord(::Entity)
    }

    /**
     * The entities about [titles] on the wiki with database name [site], each with the title asked for. A
     * title no entity is about is left out.
     */
    public fun forPages(site: String, titles: Array<String>): Promise<Array<EntityOfPage>> = scope.promise {
        entities
            .forPages(site, titles.toList())
            .map { [title, entity] -> EntityOfPage(title, Entity(entity)) }
            .toTypedArray()
    }

    /**
     * Searches entities by label and alias in [language]. [kind] is `"item"`, `"property"`, `"lexeme"`,
     * `"form"` or `"sense"`; the wiki does not search `"mediainfo"`, and asking for it or `"unknown"`
     * rejects.
     */
    public fun search(
        query: String,
        language: String = "en",
        kind: EntitySearchKind = "item".unsafeCast<EntitySearchKind>(),
        limit: Int = ENTITY_SEARCH_LIMIT,
    ): Promise<Array<EntityMatch>> = scope.promise {
        entities
            .search(query, language, entityKindOf(kind.unsafeCast<String>()), limit)
            .map(::EntityMatch)
            .toTypedArray()
    }

    /**
     * Applies [options] to the existing entity [id], and answers with it as saved.
     *
     * Lemmas, a language or a lexical category on an entity that is not a lexeme reject before anything is
     * sent.
     */
    public fun edit(id: String, options: EntityEditOptions): Promise<Entity> = scope.promise {
        Entity(entities.edit(EntityId(id)) { apply(options) })
    }

    /**
     * Creates an entity of [kind] with what [options] sets, and answers with it. [kind] is `"item"`,
     * `"property"`, `"lexeme"`, `"form"`, `"sense"` or `"mediainfo"`.
     *
     * A lexeme needs `lemmas`, `lexemeLanguage` and `lexicalCategory`, and without any of them rejects before
     * anything is sent.
     */
    public fun create(kind: NewEntityKind, options: EntityEditOptions): Promise<Entity> = scope.promise {
        Entity(entities.create(entityKindOf(kind.unsafeCast<String>())) { apply(options) })
    }

    /**
     * Adds [statement] to the entity [target], or replaces the one whose id it carries, and answers with it
     * as saved. [baseRevision] is the revision it was computed from, so the repository can detect a conflict.
     */
    public fun setStatement(
        target: String,
        statement: Claim,
        summary: String = "",
        baseRevision: Double? = null,
    ): Promise<Claim> = scope.promise {
        Claim(entities.setStatement(EntityId(target), statement.statement, summary, baseRevision?.toLong()))
    }

    /** Removes the statements with the ids [statementIds]. */
    public fun removeStatements(
        statementIds: Array<String>,
        summary: String = "",
        baseRevision: Double? = null,
    ): Promise<Unit> = scope.promiseVoid {
        entities.removeStatements(statementIds.toList(), summary, baseRevision?.toLong())
    }

    /**
     * Merges the item [from] into the item [into], leaving the first as a redirect. [ignoreConflicts] says
     * which conflicting parts to overwrite rather than refuse on: `"description"`, `"sitelink"`,
     * `"statement"`.
     */
    public fun mergeItems(
        from: String,
        into: String,
        ignoreConflicts: Array<MergeConflict>? = null,
        summary: String = "",
    ): Promise<Unit> = scope.promiseVoid {
        entities.mergeItemsWithDefaults(from, into, ignoreConflicts?.map { it.unsafeCast<String>() }, summary)
    }

    /** Merges the lexeme [from] into the lexeme [into]. */
    public fun mergeLexemes(from: String, into: String, summary: String = ""): Promise<Unit> =
        scope.promiseVoid {
            entities.mergeLexemes(EntityId(from), EntityId(into), summary)
        }

    /** Points the empty entity [from] at the entity [to] as a redirect. */
    public fun redirect(from: String, to: String): Promise<Unit> = scope.promiseVoid {
        entities.redirect(EntityId(from), EntityId(to))
    }

    /**
     * Parses [values] the way Wikibase would, without saving anything. [dataType] is the Wikibase type name:
     * `"time"`, `"globe-coordinate"`, `"quantity"`.
     */
    public fun parseValues(dataType: String, values: Array<String>): Promise<Array<DataValue>> =
        scope.promise {
            entities.parseValues(dataType, values.toList()).map(::DataValue).toTypedArray()
        }

    /**
     * Adds a form spelled [representations], by language code, to the lexeme [lexeme], and answers with it
     * and the lexeme's new revision. Rejects with `"missing-extension"` on a wiki without WikibaseLexeme, and
     * before sending anything when there is nothing to add or a representation is blank.
     */
    public fun addForm(
        lexeme: String,
        representations: Record<String, String>,
        options: AddFormOptions? = null,
    ): Promise<SavedForm> = scope.promise {
        val saved =
            entities.addFormWithDefaults(
                lexeme,
                representations.toMap(),
                options?.grammaticalFeatures?.asList(),
                options?.statements?.let(::statementsOf),
                options?.baseRevision?.toLong(),
            )
        SavedForm(saved)
    }

    /**
     * Changes the form [form], such as `"L1-F2"`, as [options] says, and answers with it. Representations
     * merge, while grammatical features given replace the form's own.
     */
    public fun editForm(form: String, options: EditFormOptions): Promise<SavedForm> = scope.promise {
        val saved =
            entities.editFormWithDefaults(
                form,
                options.representations?.toMap(),
                options.grammaticalFeatures?.asList(),
                options.removeRepresentations?.asList(),
                options.baseRevision?.toLong(),
            )
        SavedForm(saved)
    }

    /** Removes the form [form] from its lexeme, and answers with the lexeme's new revision. */
    public fun removeForm(form: String, baseRevision: Double? = null): Promise<Double> = scope.promise {
        entities.removeForm(EntityId(form), baseRevision?.toLong()).toDouble()
    }

    /**
     * Adds a sense meaning [glosses], by language code, to the lexeme [lexeme], and answers with it and the
     * lexeme's new revision.
     */
    public fun addSense(
        lexeme: String,
        glosses: Record<String, String>,
        options: AddSenseOptions? = null,
    ): Promise<SavedSense> = scope.promise {
        val saved =
            entities.addSenseWithDefaults(
                lexeme,
                glosses.toMap(),
                options?.statements?.let(::statementsOf),
                options?.baseRevision?.toLong(),
            )
        SavedSense(saved)
    }

    /**
     * Changes the glosses of the sense [sense], such as `"L1-S1"`, as [options] says, and answers with it.
     */
    public fun editSense(sense: String, options: EditSenseOptions): Promise<SavedSense> = scope.promise {
        val saved =
            entities.editSenseWithDefaults(
                sense,
                options.glosses?.toMap(),
                options.removeGlosses?.asList(),
                options.baseRevision?.toLong(),
            )
        SavedSense(saved)
    }

    /** Removes the sense [sense] from its lexeme, and answers with the lexeme's new revision. */
    public fun removeSense(sense: String, baseRevision: Double? = null): Promise<Double> = scope.promise {
        entities.removeSense(EntityId(sense), baseRevision?.toLong()).toDouble()
    }

    /**
     * Checks every statement on the entities [ids] against its properties' constraints, and answers with what
     * was found, by entity: an empty list when nothing was, and for an entity that does not exist.
     *
     * Only what the repository has saved can be checked, so a bot checks after it saves, or checks existing
     * data. Rejects with `"missing-extension"` on a wiki without WikibaseQualityConstraints.
     */
    public fun checkConstraints(
        ids: Array<String>,
        options: CheckConstraintsOptions? = null,
    ): Promise<Record<String, Array<ConstraintResult>>> = scope.promise {
        entities
            .checkConstraints(ids.map(::EntityId), statusesOf(options))
            .entries
            .associate { [id, results] -> id.value to results }
            .toRecord(::resultsOf)
    }

    /**
     * Checks the statements [statementIds], such as `"Q42$…"`, against their properties' constraints, and
     * answers with what was found, by statement. A statement that does not exist is left out.
     */
    public fun checkStatementConstraints(
        statementIds: Array<String>,
        options: CheckConstraintsOptions? = null,
    ): Promise<Record<String, Array<ConstraintResult>>> = scope.promise {
        entities.checkStatementConstraints(statementIds.toList(), statusesOf(options)).toRecord(::resultsOf)
    }
}

private fun statusesOf(options: CheckConstraintsOptions?): Set<ClientConstraintStatus> =
    constraintStatusesOf(
        options?.statuses?.map { enumArgument<ClientConstraintStatus>("statuses", it.unsafeCast<String>()) }
    )

private fun resultsOf(results: List<ClientConstraintResult>): Array<ConstraintResult> =
    results.map(::ConstraintResult).toTypedArray()

/** One entity found for a page, with the title it was asked for. */
@JsExport
public class EntityOfPage
internal constructor(
    /** The title as it was asked for. */
    public val title: String,
    /** The entity about it. */
    public val entity: Entity,
)

/** One hit from an entity search: enough to choose between candidates. */
@JsExport
public class EntityMatch internal constructor(private val match: ClientEntityMatch) {

    /** The entity found. */
    public val id: String
        get() = match.id.value

    /** Its label in the language searched, or `null`. */
    public val label: String?
        get() = match.label

    /** Its description, which is what usually separates two candidates, or `null`. */
    public val description: String?
        get() = match.description
}

/** What kind of entity [id] is from its prefix, as `Entity.type` says it. */
@JsExport
public fun entityKind(id: String): EntityKind = EntityId(id).kind.argumentName().unsafeCast<EntityKind>()

/** The kind [name] spells, as `Entity.type` spells it. */
private fun entityKindOf(name: String): EntityId.Kind = enumArgument("kind", name)

private fun EntityEdit.apply(options: EntityEditOptions) {
    options.labels?.let { labels = it.toMap() }
    options.descriptions?.let { descriptions = it.toMap() }
    options.aliases?.let { aliases = it.toMap().mapValues { [_, values] -> values.toList() } }
    options.siteLinks?.let { siteLinks = it.toMap().mapValues { [_, link] -> link.parsed() } }
    options.statements?.let { statements = statementsOf(it) }
    options.summary?.let { summary = it }
    options.bot?.let { bot = it }
    options.baseRevision?.let { baseRevision = it.toLong() }
    options.clear?.let { clear = it }
    options.lemmas?.let { lemmas = it.toMap() }
    options.lexemeLanguage?.let { lexemeLanguage = EntityId(it) }
    options.lexicalCategory?.let { lexicalCategory = EntityId(it) }
}

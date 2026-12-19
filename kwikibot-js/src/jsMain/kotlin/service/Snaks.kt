import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Reference as ParsedReference
import com.fenakhay.kwikibot.wikibase.value.Snak as ParsedSnak
import com.fenakhay.kwikibot.wikibase.value.Statement

/** That [property] has [value], of [dataType] when it is known. */
@JsExport
public fun valueSnak(property: String, value: DataValue, dataType: String? = null): Snak =
    Snak(ParsedSnak.Value(EntityId(property), value.data, dataType))

/** That [property] deliberately has no value. */
@JsExport public fun noValueSnak(property: String): Snak = Snak(ParsedSnak.NoValue(EntityId(property)))

/** That [property] has a value which is not known. */
@JsExport public fun someValueSnak(property: String): Snak = Snak(ParsedSnak.SomeValue(EntityId(property)))

/** [reference] as the facade reports it. */
internal fun referenceOf(reference: ParsedReference): Reference =
    Reference(reference.snaks.map(::Snak).toTypedArray())

/**
 * A statement [mainSnak] makes, not saved yet: give it to `wiki.entities.setStatement`, or an edit's
 * `statements`.
 */
@JsExport
public fun claim(mainSnak: Snak, options: ClaimOptions? = null): Claim =
    Claim(statementOf(mainSnak.snak, options, Statement(mainSnak.snak)))

/** [base] with its [mainSnak] and what [options] gives. */
internal fun statementOf(mainSnak: ParsedSnak, options: ClaimOptions?, base: Statement): Statement =
    Statement(
        mainSnak = mainSnak,
        id = if (options == null || options.id === undefined) base.id else options.id,
        rank = enumOf("rank", options?.rank) ?: base.rank,
        qualifiers =
            if (options == null || options.qualifiers === undefined) base.qualifiers
            else options.qualifiers?.map { it.snak }.orEmpty(),
        references =
            if (options == null || options.references === undefined) base.references
            else options.references?.map { it.reference }.orEmpty(),
    )

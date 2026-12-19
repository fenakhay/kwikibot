import com.fenakhay.kwikibot.wikibase.EntityEncoder
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Snak as ParsedSnak
import com.fenakhay.kwikibot.wikibase.value.Statement

/** One statement of an entity. */
@JsExport
public class Claim internal constructor(internal val statement: Statement) {

    /** The statement's id, or `null` for one not saved yet. */
    public val id: String?
        get() = statement.id

    /** The property it is about, such as `"P31"`. */
    public val property: String
        get() = statement.property.value

    /** `"preferred"`, `"normal"` or `"deprecated"`. */
    public val rank: StatementRank
        get() = statement.rank.name.lowercase().unsafeCast<StatementRank>()

    /** `"value"`, or `"somevalue"` for an unknown value, or `"novalue"` for a stated absence. */
    public val snakType: SnakKind
        get() =
            when (statement.mainSnak) {
                is ParsedSnak.Value -> "value"
                is ParsedSnak.SomeValue -> "somevalue"
                is ParsedSnak.NoValue -> "novalue"
            }.unsafeCast<SnakKind>()

    /** The property's data type, such as `"wikibase-item"`, when the wiki gave it. */
    public val dataType: String?
        get() = (statement.mainSnak as? ParsedSnak.Value)?.dataType

    /** The value as Wikibase writes it, `{ type, value }`, or `null` for `somevalue` and `novalue`. */
    public val value: Record<String, JsonValue>?
        get() =
            (statement.mainSnak as? ParsedSnak.Value)?.let { plainOf(EntityEncoder.encodeValue(it.value)) }

    /** The whole statement as Wikibase writes it, qualifiers and references included. */
    public fun toJSON(): Record<String, JsonValue> = plainOf(EntityEncoder.encodeStatement(statement))

    /** What the statement asserts. */
    public val mainSnak: Snak
        get() = Snak(statement.mainSnak)

    /** The value as its own type, or `null` for `somevalue` and `novalue`. */
    public val dataValue: DataValue?
        get() = statement.value?.let(::DataValue)

    /** The conditions on the assertion. */
    public val qualifiers: Array<Snak>
        get() = statement.qualifiers.map(::Snak).toTypedArray()

    /** The sources cited for it. */
    public val references: Array<Reference>
        get() = statement.references.map(::referenceOf).toTypedArray()

    /** The qualifiers for [property]. */
    public fun qualifiersFor(property: String): Array<Snak> =
        statement.qualifiers(EntityId(property)).map(::Snak).toTypedArray()

    /** This statement with what [options] gives in place of what it had. */
    public fun copy(options: ClaimOptions): Claim = Claim(statementOf(statement.mainSnak, options, statement))

    /** This statement asserting [snak] instead. */
    public fun withMainSnak(snak: Snak): Claim = Claim(statement.copy(mainSnak = snak.snak))
}

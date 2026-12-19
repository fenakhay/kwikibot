import com.fenakhay.kwikibot.wikibase.EntityEncoder
import com.fenakhay.kwikibot.wikibase.value.Snak as ParsedSnak

/**
 * One property-value assertion: that [property] has a value, that it has none, or that it has one not known.
 */
@JsExport
public class Snak internal constructor(internal val snak: ParsedSnak) {

    /** `"value"`, `"somevalue"` for an unknown value, or `"novalue"` for a stated absence. */
    public val kind: SnakKind
        get() =
            when (snak) {
                is ParsedSnak.Value -> "value"
                is ParsedSnak.SomeValue -> "somevalue"
                is ParsedSnak.NoValue -> "novalue"
            }.unsafeCast<SnakKind>()

    /** The property it is about, such as `"P31"`. */
    public val property: String
        get() = snak.property.value

    /** What the property is asserted to be, or `null` unless a `"value"`. */
    public val value: DataValue?
        get() = (snak as? ParsedSnak.Value)?.value?.let(::DataValue)

    /** The property's declared data type, on a `"value"` when the response carried it. */
    public val dataType: String?
        get() = (snak as? ParsedSnak.Value)?.dataType

    /** The snak as Wikibase writes it. */
    public fun toJSON(): Record<String, JsonValue> = plainOf(EntityEncoder.encodeSnak(snak))
}

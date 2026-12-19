import com.fenakhay.kwikibot.client.model.SparqlValue as Binding

/** What a variable is bound to. */
@JsExport
public class SparqlValue internal constructor(private val binding: Binding) {

    /**
     * `"uri"`, `"literal"` or `"bnode"`, or what else the service calls it, as older ones `"typed-literal"`.
     */
    public val type: SparqlValueType
        get() = binding.type.unsafeCast<SparqlValueType>()

    /** The URI, the literal's text, or the blank node's label. */
    public val value: String
        get() = binding.value

    /** The literal's language, or `null`. */
    public val language: String?
        get() = binding.language

    /** The literal's data type, or `null`. */
    public val dataType: String?
        get() = binding.dataType

    /** The Wikibase entity id when the value is one's URI, such as `"Q42"`, or `null`. */
    public val entityId: String?
        get() = binding.entityId
}

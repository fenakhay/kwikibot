import com.fenakhay.kwikibot.client.model.SparqlValue as Binding

/** One row of a SPARQL result. */
@JsExport
public class SparqlRow internal constructor(private val bindings: Map<String, Binding>) {

    /** The variables bound in this row. */
    public val names: Array<String>
        get() = bindings.keys.toTypedArray()

    /** What variable [name], without its `?`, is bound to, or `null` when it is unbound in this row. */
    public fun get(name: String): SparqlValue? = bindings[name]?.let(::SparqlValue)
}

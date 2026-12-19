import com.fenakhay.kwikibot.client.model.SparqlAuth as ClientSparqlAuth

/** How a query service is told who is asking. */
@JsExport
public class SparqlAuth internal constructor(auth: ClientSparqlAuth) {

    init {
        keepSecret(this, hideFields(auth))
    }

    internal val auth: ClientSparqlAuth
        get() = secretOf(this)

    /** `"none"`, what a public endpoint wants, or `"cookie"`. */
    public val kind: SparqlAuthKind
        get() =
            when (auth) {
                is ClientSparqlAuth.None -> "none"
                is ClientSparqlAuth.Cookie -> "cookie"
            }.unsafeCast<SparqlAuthKind>()

    /** The cookie's name, or `null` unless a `"cookie"`. */
    public val name: String?
        get() = (auth as? ClientSparqlAuth.Cookie)?.name

    /** The token the cookie holds, or `null` unless a `"cookie"`. */
    public val value: String?
        get() = (auth as? ClientSparqlAuth.Cookie)?.value
}

import com.fenakhay.kwikibot.bindings.connect.userAgent
import com.fenakhay.kwikibot.client.model.SparqlClient
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import io.ktor.client.engine.HttpClientEngine
import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise

/** Wikidata's query service. */
@JsExport public const val WIKIDATA_QUERY_SERVICE: String = SparqlClient.WIKIDATA

/**
 * The rows a SPARQL `SELECT` [query] gives at [endpoint], Wikidata's query service unless another is named,
 * asked as the tool whose operator [contact] reaches.
 */
@JsExport
public fun sparql(
    query: String,
    contact: String,
    endpoint: String = SparqlClient.WIKIDATA,
): Promise<Array<SparqlRow>> = sparql(query, contact, endpoint, engine = null)

/** [sparql], through [engine], or the platform's own when it is `null`. */
@OptIn(DelicateCoroutinesApi::class)
internal fun sparql(
    query: String,
    contact: String,
    endpoint: String,
    engine: HttpClientEngine?,
): Promise<Array<SparqlRow>> = GlobalScope.promise {
    withoutLoggingBanner()
    WikiHttpClient.create(engine = engine).use { http ->
        SparqlClient(http, userAgent(contact), endpoint).select(query).map(::SparqlRow).toTypedArray()
    }
}

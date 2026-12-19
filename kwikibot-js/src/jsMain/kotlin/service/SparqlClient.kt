import com.fenakhay.kwikibot.client.model.SparqlClient as ClientSparqlClient
import io.ktor.client.HttpClient
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.promise

/** Runs SPARQL queries against a query service. */
@JsExport
public class SparqlClient
internal constructor(private val client: ClientSparqlClient, private val http: HttpClient) {

    private val scope = CoroutineScope(SupervisorJob())

    init {
        hideFields(this)
        inspectedAs(this, "SparqlClient")
    }

    /** The rows a `SELECT` [query] gives. Rejects with what the service said when it refuses the query. */
    public fun select(query: String): Promise<Array<SparqlRow>> = scope.promise {
        client.select(query).map(::SparqlRow).toTypedArray()
    }

    /** The entity ids, such as `"Q42"`, the [variable] of a `SELECT` [query] is bound to. */
    public fun entityIds(query: String, variable: String = "item"): Promise<Array<String>> = scope.promise {
        client.entityIds(query, variable).toTypedArray()
    }

    /**
     * The rows a `SELECT` [query] gives, one at a time, read from a table of tab-separated values kept until
     * the walk ends rather than parsed whole. In a browser and in Node it is kept in memory.
     */
    public fun selectStreamed(query: String): AsyncIterable<SparqlRow> = flow {
        client.selectStreamed(query) { rows -> for (row in rows) emit(row) }
    }
        .toAsyncIterable(scope, ::SparqlRow)

    /**
     * Ends what is still being fetched and releases the connections. A walk of `selectStreamed` still going
     * rejects, as does a query, since a table cut short is not the answer.
     */
    public fun close() {
        scope.cancel()
        http.close()
    }
}

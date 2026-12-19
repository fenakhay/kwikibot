import com.fenakhay.kwikibot.bindings.events.eventStreamsWithDefaults
import com.fenakhay.kwikibot.bindings.sparql.sparqlClientWithDefaults
import com.fenakhay.kwikibot.client.model.EventStreams as ClientEventStreams
import com.fenakhay.kwikibot.client.model.SparqlAuth as ClientSparqlAuth
import com.fenakhay.kwikibot.client.model.SparqlClient as ClientSparqlClient
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import io.ktor.client.engine.HttpClientEngine

/** Wikimedia Commons' query service, which needs a token: see `sparqlAuthWcqs`. */
@JsExport public const val COMMONS_QUERY_SERVICE: String = ClientSparqlClient.COMMONS

/** Lingua Libre's own query service. */
@JsExport public const val LINGUA_LIBRE_QUERY_SERVICE: String = ClientSparqlClient.LINGUA_LIBRE

/** Wikimedia's public event stream, which needs no credentials. */
@JsExport public const val WIKIMEDIA_EVENT_STREAMS: String = ClientEventStreams.WIKIMEDIA

/** No credentials, which is what a public endpoint wants. */
@JsExport public fun sparqlAuthNone(): SparqlAuth = SparqlAuth(ClientSparqlAuth.None)

/** A cookie called [name] holding [value], which is how Wikimedia's query services carry an OAuth token. */
@JsExport
public fun sparqlAuthCookie(name: String, value: String): SparqlAuth =
    SparqlAuth(ClientSparqlAuth.Cookie(name, value))

/** The Commons Query Service's cookie, holding the OAuth [token]. */
@JsExport public fun sparqlAuthWcqs(token: String): SparqlAuth = SparqlAuth(ClientSparqlAuth.wcqs(token))

/**
 * Makes a client for a query service, asking as the tool whose operator [contact] reaches. A query service is
 * a server of its own, with its own limits and no session, so it is separate from any wiki. Close it when
 * done.
 */
@JsExport
public fun sparqlClient(contact: String, options: SparqlClientOptions? = null): SparqlClient =
    sparqlClient(contact, options, engine = null)

/** [sparqlClient], through [engine], or the platform's own when it is `null`. */
internal fun sparqlClient(
    contact: String,
    options: SparqlClientOptions?,
    engine: HttpClientEngine?,
): SparqlClient {
    withoutLoggingBanner()
    val http = WikiHttpClient.create(engine = engine)
    val client =
        sparqlClientWithDefaults(
            http,
            contact,
            options?.userAgent?.agent,
            options?.endpoint,
            options?.auth?.auth,
            options?.retry?.let(::retryOf),
        )
    return SparqlClient(client, http)
}

/**
 * Makes a client for the live feed of changes across Wikimedia's wikis, asking as the tool whose operator
 * [contact] reaches. Close it when done.
 */
@JsExport
public fun eventStreams(contact: String, options: EventStreamsOptions? = null): EventStreams =
    eventStreams(contact, options, engine = null)

/** [eventStreams], through [engine], or the platform's own when it is `null`. */
internal fun eventStreams(
    contact: String,
    options: EventStreamsOptions?,
    engine: HttpClientEngine?,
): EventStreams {
    withoutLoggingBanner()
    val http = WikiHttpClient.create(engine = engine)
    val streams =
        eventStreamsWithDefaults(
            http,
            contact,
            options?.userAgent?.agent,
            options?.retry?.let(::retryOf),
            options?.baseUrl,
        )
    return EventStreams(streams, http)
}

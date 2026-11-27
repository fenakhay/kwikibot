package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.identifyAs
import com.fenakhay.kwikibot.net.transport.HostBoundCookies
import com.fenakhay.kwikibot.net.transport.boundedText
import com.fenakhay.kwikibot.net.transport.transportFailure
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRedirect
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * One cell of a SPARQL result.
 *
 * The type is kept because it decides what the value means: a URI is an entity, a literal is text, and
 * reading one as the other is how a query result turns into the wrong edit.
 */
public data class SparqlValue(
    /** The value itself: a URI, a literal, or a blank-node label. */
    val value: String,
    /** `uri`, `literal` or `bnode`. */
    val type: String,
    /** The language of a literal, when it has one. */
    val language: String? = null,
    /** The datatype URI of a typed literal. */
    val dataType: String? = null,
) {
    /**
     * The entity id at the end of a Wikidata URI, or `null` if this is not one.
     *
     * `http://www.wikidata.org/entity/Q42` is how a query returns an item, and `Q42` is what every other part
     * of this library wants.
     */
    public val entityId: String?
        get() = value.takeIf { type == "uri" && ENTITY_URI.containsMatchIn(it) }?.substringAfterLast('/')

    private companion object {
        val ENTITY_URI = Regex("""/entity/[QPL]\d+$""")
    }
}

/** One row of a SPARQL result, by variable name. */
public typealias SparqlRow = Map<String, SparqlValue>

/**
 * How a query service is told who is asking.
 *
 * Wikidata's service is public, but Commons' is not: it answers anonymous queries with an error page rather
 * than a challenge, so a missing token looks exactly like a query that found nothing.
 */
public sealed interface SparqlAuth {

    /** No credentials, which is what a public endpoint wants. */
    public data object None : SparqlAuth

    /** A cookie, which is how the Wikimedia query services carry an OAuth token. */
    public data class Cookie(
        /** The cookie name the service reads. */
        val name: String,
        /** The token itself. */
        val value: String,
    ) : SparqlAuth {
        /** The cookie with its token hidden, so a log line that prints it does not print the token. */
        override fun toString(): String = "Cookie(name=$name, value=[redacted])"
    }

    /** The services whose cookie name is worth knowing here rather than at every call site. */
    public companion object {

        /**
         * The Commons Query Service, authenticated with an OAuth token.
         *
         * The cookie name is not something a caller should have to know, and getting it wrong fails the same
         * silent way an absent token does.
         */
        public fun wcqs(token: String): SparqlAuth = Cookie("wcqsOauth", token)
    }
}

/**
 * Runs SPARQL queries against a Wikibase query service.
 *
 * Separate from [Wiki] because a query service is a different server with different limits: it has its own
 * timeout, its own rate limiting, and no session. Wikidata's is public and needs no credentials, but does
 * require an identifying user agent.
 *
 * ```
 * val rows = SparqlClient(client, userAgent).select(
 *     "SELECT ?item WHERE { ?item wdt:P31 wd:Q7889 } LIMIT 10",
 * )
 * rows.mapNotNull { it["item"]?.entityId }
 * ```
 */
public class SparqlClient(
    private val client: HttpClient,
    private val userAgent: UserAgent,
    private val endpoint: String = WIKIDATA,
    private val auth: SparqlAuth = SparqlAuth.None,
    private val retry: RetryPolicy = RetryPolicy(),
) : AutoCloseable {

    /**
     * Lets go of what this client made for itself: the client with a cookie jar of its own that [auth] asks
     * for. The [client] it was given stays open, since it is the caller's.
     */
    override fun close() {
        if (http !== client) http.close()
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The client the endpoint actually needs.
     *
     * A cookie-authenticated service does not answer the first request. Commons' answers `307` and sets a
     * short-lived session cookie on the redirect, so a caller has to follow it *and* keep what it was given.
     * Ktor does neither by default: redirects are followed only for `GET` and `HEAD`, and cookies are not
     * stored at all, so a POSTed query comes back as an empty `307` body that reads exactly like a rejected
     * query.
     *
     * The long-lived token goes into the same jar rather than onto the request, because the cookie plugin
     * replaces the header with whatever the jar holds. It is sent over HTTPS only, and the jar keeps a cookie
     * only for the host that set it, so no host along the redirects can plant one for the endpoint.
     */
    private val http =
        when (val credentials = auth) {
            is SparqlAuth.None -> client
            is SparqlAuth.Cookie ->
                client.config {
                    install(HttpRedirect) { checkHttpMethod = false }
                    install(HttpCookies) {
                        storage = HostBoundCookies()
                        default {
                            addCookie(
                                Url(endpoint),
                                Cookie(credentials.name, credentials.value, path = "/", secure = true),
                            )
                        }
                    }
                }
        }

    /**
     * Runs a SELECT query and returns its rows.
     *
     * POSTed rather than sent as a query string: a real query is longer than many proxies allow in a URL, and
     * truncating one produces a query that is still valid and answers something else.
     *
     * The service answers a bad query with an HTML error page, so a body that is not JSON is the query being
     * wrong rather than the library being wrong.
     *
     * @throws WikiError.Api if the service rejects the query, with what it said.
     */
    public suspend fun select(query: String): List<SparqlRow> {
        val body = fetch(query)

        val parsed = runCatching {
            json.parseToJsonElement(body).jsonObject
        }
            .getOrElse {
                throw WikiError.Api(
                    "sparqlfailed",
                    "the query service did not return results: ${body.take(ERROR_EXCERPT)}",
                    "sparql",
                )
            }

        val bindings =
            parsed.obj("results")?.array("bindings")
                ?: throw WikiError.Api("sparqlfailed", "no results block in the response", "sparql")

        return bindings.objects().map { row ->
            row.keys
                .mapNotNull { name ->
                    val cell = row.obj(name) ?: return@mapNotNull null
                    name to
                        SparqlValue(
                            value = cell.string("value").orEmpty(),
                            type = cell.string("type").orEmpty(),
                            language = cell.string("xml:lang"),
                            dataType = cell.string("datatype"),
                        )
                }
                .toMap()
        }
    }

    /**
     * The entity ids one variable of a query yields.
     *
     * The common case by a wide margin: a query names a set of items, and what is wanted is `Q42`, not
     * `http://www.wikidata.org/entity/Q42`.
     */
    public suspend fun entityIds(query: String, variable: String = "item"): List<String> =
        select(query).mapNotNull { it[variable]?.entityId }

    /**
     * Runs a SELECT query and gives its rows to [use] one at a time.
     *
     * The answer is asked for in TSV and spooled to a temporary file as it arrives, then read back a line at
     * a time, so it is never held whole. The file is deleted before this returns.
     *
     * @param T whatever [use] makes of the rows, which is all that outlives this call.
     * @param query the SELECT to run.
     * @param use given the rows in the order the service returned them. The sequence is single-pass and is
     *   not valid once this returns.
     * @throws WikiError.Api if the service rejects the query, with what it said.
     */
    public suspend fun <T> selectStreamed(query: String, use: suspend (Sequence<SparqlRow>) -> T): T =
        spool("sparql").use { spooled ->
            fetchInto(spooled, query)

            val lines = spooled.lines().iterator()
            if (!lines.hasNext()) return@use use(emptySequence())

            val names = lines.next().split(TAB).map { it.trim().removePrefix("?") }

            use(lines.asSequence().map { line -> rowOf(names, line) })
        }

    /**
     * One TSV line as a row, matched up with the variables the header named, each written there as it was in
     * the query: `?item`.
     *
     * An unbound variable is an empty cell, and reads back as absent rather than as an empty value.
     */
    private fun rowOf(names: List<String>, line: String): SparqlRow {
        val cells = line.split(TAB)

        return names
            .withIndex()
            .mapNotNull { [index, name] ->
                val cell = cells.getOrNull(index)?.trim().orEmpty()
                if (cell.isEmpty()) null else name to termOf(cell)
            }
            .toMap()
    }

    /**
     * One TSV cell as a value.
     *
     * The service writes terms the way Turtle does: a URI in angle brackets, a literal in quotes with an
     * optional `@language` or `^^<datatype>`, a blank node as `_:something`. Anything else is taken as it
     * stands, which is what a bare number is.
     */
    private fun termOf(cell: String): SparqlValue =
        when {
            cell.startsWith("<") && cell.endsWith(">") ->
                SparqlValue(value = cell.substring(1, cell.length - 1), type = "uri")

            cell.startsWith("_:") -> SparqlValue(value = cell.removePrefix("_:"), type = "bnode")

            cell.startsWith("\"") -> {
                val close = cell.lastIndexOf('"')
                val text = unescape(cell.substring(1, close.coerceAtLeast(1)))
                val after = cell.substring((close + 1).coerceAtMost(cell.length))

                SparqlValue(
                    value = text,
                    type = "literal",
                    language = after.removePrefix("@").takeIf { after.startsWith("@") },
                    dataType =
                        after.removePrefix("^^").removeSurrounding("<", ">").takeIf {
                            after.startsWith("^^")
                        },
                )
            }

            else -> SparqlValue(value = cell, type = "literal")
        }

    /** The escapes the service writes inside a literal, undone. */
    private fun unescape(text: String): String =
        text
            .replace("\\t", "\t")
            .replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")

    /**
     * Writes the answer to [target], retrying while the service says it is busy.
     *
     * The body goes from the socket to the file in chunks and is never held as a string.
     *
     * TSV is asked for by header and by header only. A `format` parameter the service does not recognise is
     * not an error there: it stops honouring the header and answers in its own default, which is XML, and a
     * line-oriented reader takes that for rows. The service escapes tabs and newlines inside a literal, so a
     * line is one row.
     */
    private suspend fun fetchInto(target: Spool, query: String) {
        var attempt = 0

        while (true) {
            var filling = false
            val busy = runCatching {
                http
                    .preparePost(endpoint) {
                        identifyAs(userAgent)
                        header(HttpHeaders.Accept, "text/tab-separated-values")
                        setBody(FormDataContent(Parameters.build { append("query", query) }))
                    }
                    .execute { response ->
                        if (response.isBusy()) {
                            response.retryAfter() to true
                        } else {
                            filling = true
                            target.fill(response.bodyAsChannel())
                            null to false
                        }
                    }
            }
                .getOrElse { failure ->
                    if (filling || transportFailure(endpoint, failure) == null) throw failure
                    null to true
                }

            if (!busy.second) return

            if (attempt >= retry.maxRetries) {
                throw WikiError.Api(
                    "sparqlfailed",
                    "the query service stayed busy after ${retry.maxRetries} retries",
                    "sparql",
                )
            }

            attempt++
            delay(retry.delayFor(attempt, busy.first))
        }
    }

    /**
     * The body of a query response, retrying while the service says it is busy.
     *
     * A query service under load answers `429` with `Retry-After` rather than queueing, so a caller that does
     * not wait simply loses the query. Retrying here rather than in every caller also keeps the wait out of
     * the [select] contract: it either returns rows or raises.
     */
    private suspend fun fetch(query: String): String {
        var attempt = 0

        while (true) {
            val response = runCatching {
                post(query)
            }
                .getOrElse { failure ->
                    if (transportFailure(endpoint, failure) == null) throw failure
                    null
                }
            if (response != null && !response.isBusy()) return response.boundedText(endpoint)

            if (attempt >= retry.maxRetries) {
                throw WikiError.Api(
                    "sparqlfailed",
                    "the query service answered ${response?.status?.value ?: "nothing"} " +
                        "after ${retry.maxRetries} retries",
                    "sparql",
                )
            }

            attempt++
            delay(retry.delayFor(attempt, response?.retryAfter()))
        }
    }

    /**
     * POSTs the query.
     *
     * POSTed rather than sent as a query string: a real query is longer than many proxies allow in a URL, and
     * truncating one produces a query that is still valid and answers something else.
     */
    private suspend fun post(query: String): HttpResponse =
        http.submitForm(
            url = endpoint,
            formParameters =
                Parameters.build {
                    append("query", query)
                    append("format", "json")
                },
        ) {
            identifyAs(userAgent)
            header(HttpHeaders.Accept, "application/sparql-results+json")
        }

    /** Whether the service is asking to be tried again rather than answering. */
    private fun HttpResponse.isBusy(): Boolean =
        status == HttpStatusCode.TooManyRequests || status.value >= HttpStatusCode.InternalServerError.value

    /** The wait the service asked for, when it named one in seconds. */
    private fun HttpResponse.retryAfter(): Duration? =
        headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.seconds

    /** The public query endpoints, and the pacing they expect. */
    public companion object {
        /** Wikidata's public query service. */
        public const val WIKIDATA: String = "https://query.wikidata.org/sparql"

        /** Wikimedia Commons' query service, which needs a token — see [SparqlAuth.wcqs]. */
        public const val COMMONS: String = "https://commons-query.wikimedia.org/sparql"

        /** Lingua Libre's own Wikibase, where the recordings are described. */
        public const val LINGUA_LIBRE: String = "https://lingualibre.org/bigdata/namespace/wdq/sparql"

        /** How much of an unparseable body to quote back. Enough to recognise, not to drown in. */
        private const val ERROR_EXCERPT = 200

        /** What separates one TSV cell from the next. */
        private const val TAB = '\t'
    }
}

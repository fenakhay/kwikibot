package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.model.SparqlAuth
import com.fenakhay.kwikibot.client.model.SparqlClient
import com.fenakhay.kwikibot.client.model.spool
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.identifyAs
import com.fenakhay.kwikibot.net.transport.boundedText
import com.fenakhay.kwikibot.net.transport.excerpt
import com.fenakhay.kwikibot.net.transport.statusFailure
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.decode.strings
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.bot.source.ExternalSources")

/**
 * Page lists built somewhere other than the wiki.
 *
 * PetScan and PagePile are Toolforge tools that Wikimedia editors use to build a working list — "every
 * article in this category tree that has no image" — and then hand to a bot. Supporting them is how a bot
 * takes a list a person assembled rather than making the person describe it again in bot arguments. A query
 * service answers the same kind of question from structured data instead.
 *
 * These are separate from [PageSourceSpec] because they need an HTTP client and a user agent, and a source
 * spec is parsed before there is either.
 */
public object ExternalSources {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The pages a PetScan query returns.
     *
     * @param id the PSID of a saved query. A saved query rather than the parameters themselves, because a
     *   PetScan query has forty of them and a bot repeating one should repeat exactly the query a person
     *   checked.
     * @param client the HTTP client to fetch with. PetScan is not a wiki, so the wiki's own transport does
     *   not apply.
     * @param userAgent who to say is asking. Toolforge asks for this as the wikis do, and the wiki's own
     *   transport is not carrying this request.
     */
    public fun petScan(id: String, client: HttpClient, userAgent: UserAgent): PageSource =
        PageSource { wiki ->
            flow {
                wiki.filteringTitles("PetScan") { filter ->
                    val titles: suspend (Sequence<String>) -> Unit = { titles ->
                        titles.forEach { title -> filter.refOrSkip(title)?.let { emit(it) } }
                    }

                    titlesFrom(client, titles) {
                        method = HttpMethod.Get
                        identifyAs(userAgent)
                        parameter("psid", id)
                        parameter("format", "plain")
                        parameter("doit", "1")
                    }
                }
            }
        }

    /**
     * The pages a PetScan query returns, given the query itself rather than a saved one.
     *
     * A saved query is the better habit, but it cannot be built at run time — a bot that sweeps thirty
     * languages would need thirty saved queries kept in step with its configuration. The parameters are
     * PetScan's own; `format` and `doit` are supplied.
     *
     * POSTed rather than GET, because a real query carries category lists too long to put in a URL.
     */
    public fun petScan(
        parameters: Map<String, String>,
        client: HttpClient,
        userAgent: UserAgent,
    ): PageSource = PageSource { wiki ->
        flow {
            wiki.filteringTitles("PetScan") { filter ->
                withPetScanTitles(parameters, client, userAgent) { titles ->
                    titles.forEach { title -> filter.refOrSkip(title)?.let { emit(it) } }
                }
            }
        }
    }

    /**
     * The titles a PetScan query returns, as written.
     *
     * Separate from [petScan] because not every list of titles is a list of pages to edit. A bot that caches
     * "every entry this wiki has for German" wants the strings: resolving a million of them against the wiki
     * costs a title parse apiece, and silently drops the ones that fail to parse — which is the opposite of
     * what a cache of what exists should do.
     *
     * @param parameters PetScan's own parameters; `format` and `doit` are supplied.
     * @param client the HTTP client to fetch with.
     * @param userAgent who to say is asking.
     */
    public suspend fun petScanTitles(
        parameters: Map<String, String>,
        client: HttpClient,
        userAgent: UserAgent,
    ): List<String> = withPetScanTitles(parameters, client, userAgent) { titles -> titles.toList() }

    /**
     * The titles a PetScan query returns, given to [use] one at a time.
     *
     * The query is sent as `format=plain` and the answer is spooled to a temporary file as it arrives, then
     * read back a line at a time. The file is deleted before this returns.
     *
     * @param T whatever [use] makes of the titles, which is all that outlives this call.
     * @param parameters PetScan's own parameters; `format` and `doit` are supplied.
     * @param client the HTTP client to fetch with.
     * @param userAgent who to say is asking.
     * @param use given the titles in the order PetScan returned them. The sequence is single-pass and is not
     *   valid once this returns.
     */
    public suspend fun <T> withPetScanTitles(
        parameters: Map<String, String>,
        client: HttpClient,
        userAgent: UserAgent,
        use: suspend (Sequence<String>) -> T,
    ): T {
        val form = Parameters.build {
            parameters.forEach { [name, value] -> append(name, value) }
            append("format", "plain")
            append("doit", "1")
        }

        return titlesFrom(client, use) {
            method = HttpMethod.Post
            identifyAs(userAgent)
            setBody(FormDataContent(form))
        }
    }

    /**
     * Asks PetScan and reads the answer back a line at a time.
     *
     * The body is spooled as it arrives, to a temporary file where there is a filesystem, and is never held
     * as one string. The spool is let go of before this returns. An answer whose status says it failed is
     * raised as the [WikiError.Transport] it is, and one that neither succeeds nor fails, such as a redirect
     * the client does not follow, as [WikiError.Transport.Refused]. Neither is read as a list of titles.
     */
    private suspend fun <T> titlesFrom(
        client: HttpClient,
        use: suspend (Sequence<String>) -> T,
        request: HttpRequestBuilder.() -> Unit,
    ): T =
        spool("petscan").use { spooled ->
            client
                .prepareRequest(PETSCAN) { request() }
                .execute { response ->
                    if (!response.status.isSuccess()) {
                        throw statusFailure(PETSCAN, response, response.excerpt())
                            ?: WikiError.Transport.Refused(
                                response.status.value,
                                PETSCAN,
                                "PetScan answered ${response.status}",
                            )
                    }
                    spooled.fill(response.bodyAsChannel())
                }

            use(spooled.lines().mapNotNull { line -> line.trim().takeIf { it.isNotEmpty() } })
        }

    /**
     * The pages a SPARQL query names.
     *
     * The query must select page titles, not entity URIs: a query service answers about items, and what a bot
     * needs is the article. `?title` by default, since that is what a `schema:name` or `wikibase:title`
     * binding is usually called.
     *
     * @param query the SELECT to run.
     * @param client the HTTP client to ask with. A query service is not a wiki, so the wiki's own transport
     *   does not apply.
     * @param userAgent who to say is asking.
     * @param endpoint which query service to ask; see [SparqlClient.WIKIDATA] and its neighbours.
     * @param variable the result variable holding the title.
     * @param auth credentials, for a service that needs them — see [SparqlAuth.wcqs].
     */
    public fun sparql(
        query: String,
        client: HttpClient,
        userAgent: UserAgent,
        endpoint: String = SparqlClient.WIKIDATA,
        variable: String = "title",
        auth: SparqlAuth = SparqlAuth.None,
    ): PageSource = PageSource { wiki ->
        flow {
            wiki.filteringTitles("the query service") { filter ->
                SparqlClient(client, userAgent, endpoint, auth).use { sparql ->
                    sparql.selectStreamed(query) { rows ->
                        rows.forEach { row ->
                            val title = row[variable]?.value
                            if (title != null) filter.refOrSkip(title)?.let { emit(it) }
                        }
                    }
                }
            }
        }
    }

    /**
     * The pages of a PagePile.
     *
     * A pile is a saved, fixed list: it returns the same pages next week, which a category does not. An
     * answer whose status says it failed is raised as the [WikiError.Transport] it is.
     *
     * A pile belongs to one wiki, which it names. Its titles are read only on that wiki: on another they
     * would name other pages that happen to share them.
     *
     * @throws IllegalArgumentException if the pile names a wiki other than the one the run is on.
     */
    public fun pagePile(id: String, client: HttpClient, userAgent: UserAgent): PageSource =
        PageSource { wiki ->
            flow {
                val response =
                    client.get(PAGE_PILE) {
                        identifyAs(userAgent)
                        parameter("id", id)
                        parameter("action", "get_data")
                        parameter("format", "json")
                        parameter("doit", "1")
                    }
                val body =
                    if (response.status.isSuccess()) response.boundedText(PAGE_PILE) else response.excerpt()
                statusFailure(PAGE_PILE, response, body)?.let { throw it }

                val pile = pileWiki(body)
                require(pile == null || pile == wiki.id.dbName) {
                    "PagePile $id lists pages of $pile, and the run is on ${wiki.id.dbName}"
                }
                wiki.filteringTitles("PagePile") { filter ->
                    titlesFromPagePile(body).forEach { title ->
                        emit(filter.refOrSkip(title) ?: return@forEach)
                    }
                }
            }
        }

    /** The wiki a PagePile result says its pages are on, or `null` when it does not say. */
    internal fun pileWiki(body: String): String? = json.parseToJsonElement(body).jsonObject.string("wiki")

    /** Titles out of a PagePile result, passing over whatever in its list is not one. */
    internal fun titlesFromPagePile(body: String): List<String> =
        json.parseToJsonElement(body).jsonObject.array("pages").strings()

    /** Runs [block] with a filter for the titles of [source], and says how many it passed over. */
    private inline fun Wiki.filteringTitles(source: String, block: (TitleFilter) -> Unit) {
        val filter = TitleFilter(this, source)
        try {
            block(filter)
        } finally {
            filter.finish()
        }
    }

    /**
     * Takes the titles of one external list, and says what it passes over.
     *
     * An external list is unvalidated input and will contain titles this wiki rejects or that name another
     * project. Skipping them keeps one bad row from ending a long run, but a list that shrinks in silence
     * looks like a list that was short, so each of the first few is logged, and the total if there were more.
     */
    private class TitleFilter(private val wiki: Wiki, private val source: String) {
        private var dropped = 0

        /** A title the wiki accepts, or `null` if it does not. */
        fun refOrSkip(title: String): PageRef? =
            try {
                wiki.ref(title)
            } catch (e: WikiError.Page.BadTitle) {
                drop(title, e)
            } catch (e: WikiError.Page.OffWiki) {
                drop(title, e)
            }

        private fun drop(title: String, reason: WikiError): PageRef? {
            dropped++
            if (dropped <= LOGGED_TITLES)
                log.warn { displayable("Passing over '$title' from $source: ${reason.message}") }
            return null
        }

        fun finish() {
            if (dropped > LOGGED_TITLES) log.warn { "Passed over $dropped titles from $source in all" }
        }
    }

    private const val LOGGED_TITLES = 20
    private const val PETSCAN = "https://petscan.toolforge.org/"
    private const val PAGE_PILE = "https://pagepile.toolforge.org/api.php"
}

/**
 * Repeats a source, emitting only what it has not emitted before.
 *
 * The shape of a bot that watches a wiki rather than sweeping it: poll, act on what is new, wait, poll again.
 * The seen set is bounded on purpose: a bot watching a wiki for a month would otherwise hold a month of
 * titles, and the oldest of them can no longer come round again.
 *
 * The flow never ends on its own. Cancel the collecting coroutine to stop it.
 *
 * @param every how long to wait between rounds. Shorter than the wiki's own pace is pointless: recent changes
 *   does not update faster than edits arrive.
 * @param remember how many titles to keep in the seen set, which bounds what a long-running process
 *   accumulates.
 */
public fun PageSource.repeating(
    every: Duration = DEFAULT_INTERVAL,
    remember: Int = DEFAULT_MEMORY,
): PageSource = PageSource { wiki ->
    flow {
        val seen = ArrayDeque<PageKey>()
        val seenSet = mutableSetOf<PageKey>()

        while (true) {
            pages(wiki).collect { ref ->
                if (seenSet.add(ref.key)) {
                    seen.addLast(ref.key)
                    if (seen.size > remember) seenSet.remove(seen.removeFirst())
                    emit(ref)
                }
            }
            delay(every)
        }
    }
}

/** How long a repeating source waits between rounds. */
private val DEFAULT_INTERVAL = 1.minutes

/** How many pages a repeating source remembers having emitted. */
private const val DEFAULT_MEMORY = 5000

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.identifyAs
import com.fenakhay.kwikibot.net.transport.boundedText
import com.fenakhay.kwikibot.net.transport.excerpt
import com.fenakhay.kwikibot.net.transport.statusFailure
import com.fenakhay.kwikibot.net.transport.transportFailure
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Wikimedia's dumps of its wikis, as `dumps.wikimedia.org` publishes them: which dates there are, and which
 * files a release is made of and what each must hash to.
 *
 * ```
 * val dumps = WikimediaDumps(WikiHttpClient.create(), userAgent)
 * val release = dumps.latest("enwiktionary") ?: return
 * println("${release.date}: ${release.files.size} files, ${release.size} bytes")
 * ```
 *
 * A release only counts once Wikimedia says it is finished: a content export when its `SHA256SUMS` exists, a
 * legacy dump when its job in `dumpstatus.json` is done. Until then [release] gives `null`, and [latest]
 * gives the newest that is finished.
 *
 * What a release holds and what its files hash to always come from [server], even with a [mirror]: a mirror
 * only serves the files' bytes, which are then checked against the sums the server gave, so a mirror cannot
 * change what is downloaded. Wikimedia allows three connections at a time from one address and enforces its
 * user-agent policy on downloads, so [connections] stays within three and every request names [userAgent].
 *
 * @param client what to send requests through. Give it a client of its own rather than the one a bot edits
 *   through: a download holds a connection for minutes or hours, and on the JVM the engine's own limit on
 *   requests is shared by everything sent through it.
 * @param userAgent who to say is asking, which Wikimedia's user-agent policy requires.
 * @param retry how often to ask again, and how long to wait, while the server is busy or failing.
 * @param server where the dumps are published, Wikimedia's own unless given.
 * @param mirror a mirror to download files from, such as `https://dumps.wikimedia.your.org`, or `null` for
 *   [server]. A file the mirror does not have yet is downloaded from [server].
 * @param connections how many files to download at once, from 1 to [MAX_CONNECTIONS].
 */
public class WikimediaDumps(
    internal val client: HttpClient,
    internal val userAgent: UserAgent,
    internal val retry: RetryPolicy = RetryPolicy(),
    server: String = WIKIMEDIA,
    mirror: String? = null,
    public val connections: Int = DEFAULT_CONNECTIONS,
) {
    init {
        require(connections in 1..MAX_CONNECTIONS) {
            "connections has to be from 1 to $MAX_CONNECTIONS, Wikimedia's limit per address, " +
                "not $connections"
        }
    }

    /** Where the dumps are published. */
    public val server: String = server.trimEnd('/')

    /** Where files are downloaded from, when not from [server]. */
    public val mirror: String? = mirror?.trimEnd('/')

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The dates [wiki] has a release of [set] for, newest first, finished or not. None when the server has
     * nothing for that wiki.
     *
     * @param wiki the wiki's database name, `enwiktionary`.
     * @param set which dump.
     * @throws IllegalArgumentException when [wiki] is not a database name.
     */
    public suspend fun dates(wiki: String, set: DumpSet = DumpSet.Export.CURRENT): List<LocalDate> {
        Catalog.requireWiki(wiki)
        val listing =
            when (set) {
                is DumpSet.Export -> "other/${set.dataset}/$wiki/"
                is DumpSet.Legacy -> "$wiki/"
            }
        return Catalog.dates(text("$server/$listing") ?: return emptyList(), set)
    }

    /**
     * The release of [set] of [wiki] made on [date], or `null` while it is not finished or when there is
     * none.
     *
     * @throws IllegalArgumentException when [wiki] is not a database name, or the server lists a file whose
     *   name could reach outside its directory.
     */
    public suspend fun release(
        wiki: String,
        date: LocalDate,
        set: DumpSet = DumpSet.Export.CURRENT,
    ): DumpRelease? {
        Catalog.requireWiki(wiki)
        val directory = "$server/${directoryOf(wiki, set, date)}"
        val files =
            when (set) {
                is DumpSet.Export -> exportFiles(directory)
                is DumpSet.Legacy -> legacyFiles(directory, set)
            }
        return if (files.isNullOrEmpty()) null else DumpRelease(wiki, set, date, files)
    }

    /**
     * A content export's files, with their sizes when the listing shows them, or `null` until it is finished.
     */
    private suspend fun exportFiles(directory: String): List<DumpFile>? {
        val sums = text("$directory/$SHA256SUMS") ?: return null
        val listing =
            try {
                text("$directory/")
            } catch (_: WikiError) {
                null
            }
        return Catalog.checksums(sums, listing?.let(Catalog::sizes).orEmpty())
    }

    /** A legacy dump's files, or `null` until its job is done. */
    private suspend fun legacyFiles(directory: String, set: DumpSet.Legacy): List<DumpFile>? {
        val status = text("$directory/$STATUS") ?: return null
        val parsed = runCatching { json.parseToJsonElement(status).jsonObject }.getOrNull() ?: return null
        return Catalog.legacyFiles(parsed, set)
    }

    /**
     * The newest finished release of [set] of [wiki], or `null` when none of the newest few is finished.
     *
     * A month's release takes a week or more to appear, so the newest date is often not finished yet, and the
     * one before it is what there is.
     */
    public suspend fun latest(wiki: String, set: DumpSet = DumpSet.Export.CURRENT): DumpRelease? {
        for (date in dates(wiki, set).take(LATEST_TRIES)) {
            release(wiki, date, set)?.let {
                return it
            }
        }
        return null
    }

    /** Where to download [file] of [release] from: the mirror when there is one, unless [primary]. */
    internal fun urlOf(release: DumpRelease, file: DumpFile, primary: Boolean = false): String =
        "${if (primary) server else mirror ?: server}/${release.directory}/${file.name}"

    /**
     * The body at [url] as text, or `null` when the server has nothing there, asking again while it is busy
     * or failing.
     */
    private suspend fun text(url: String): String? {
        var attempt = 0
        while (true) {
            val answer = runCatching { fetch(url) }
            val failure =
                answer.exceptionOrNull()?.let {
                    it as? WikiError.Transport ?: transportFailure(url, it) ?: throw it
                } ?: return answer.getOrThrow()

            if (!failure.isTransient || attempt >= retry.maxRetries) throw failure

            attempt++
            delay(retry.delayFor(attempt, (failure as? WikiError.Transport.RateLimited)?.retryAfter))
        }
    }

    private suspend fun fetch(url: String): String? {
        val response =
            client.get(url) {
                identifyAs(userAgent)
                header(HttpHeaders.AcceptEncoding, IDENTITY)
            }
        return when {
            response.status.isSuccess() -> response.boundedText(url, MAX_LISTING_BYTES)
            response.status == HttpStatusCode.NotFound -> null
            else ->
                throw statusFailure(url, response, response.excerpt())
                    ?: unexpected(url, response.status.value)
        }
    }

    private fun unexpected(url: String, status: Int): WikiError =
        WikiError.Transport.Refused(status, url, "the dump server answered $status")

    /** The server and the limits Wikimedia sets on it. */
    public companion object {
        /** Wikimedia's dump server. */
        public const val WIKIMEDIA: String = "https://dumps.wikimedia.org"

        /** How many connections Wikimedia allows at once from one address. */
        public const val MAX_CONNECTIONS: Int = 3

        /** How many files are downloaded at once unless told otherwise, leaving one connection spare. */
        public const val DEFAULT_CONNECTIONS: Int = 2

        /** How many of the newest dates [latest] looks at for a finished release. */
        private const val LATEST_TRIES = 3

        /**
         * The most a listing, a `SHA256SUMS` or a `dumpstatus.json` may hold; the largest are about 100 KB.
         */
        private const val MAX_LISTING_BYTES = 8L * 1024 * 1024

        private const val SHA256SUMS = "SHA256SUMS"

        private const val STATUS = "dumpstatus.json"

        private const val IDENTITY = "identity"
    }
}

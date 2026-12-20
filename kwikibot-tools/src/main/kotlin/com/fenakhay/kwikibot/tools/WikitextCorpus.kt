package com.fenakhay.kwikibot.tools

import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.decode.strings
import com.fenakhay.kwikibot.protocol.throwOnError
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Records what MediaWiki makes of each case in [WikitextCases].
 *
 * The wikitext parser needs a contract, and MediaWiki has no specification to be checked against — wikitext
 * is defined by the implementation. So the implementation is asked directly, and its answers are committed
 * and replayed offline.
 *
 * Three things are recorded per case, because no one of them covers the ground:
 *
 * - The **structure**: the templates transcluded, the pages linked, the sections and the external URLs. This
 *   is the strongest signal, and it only means anything because every title in the cases is one no wiki has —
 *   a template that exists is expanded before any of this is reported, and the answer then describes the
 *   template rather than the input.
 * - The **rendered HTML**, normalised. For `{{unclosed` and `''bold''` the structure is empty and the
 *   rendering is the only evidence there is.
 * - The **wikitext**, verbatim, so the round-trip assertion has something to compare against.
 */
private const val WIKI = "en.wiktionary.org"

/**
 * The properties that together say what MediaWiki made of a fragment.
 *
 * `tocdata` rather than `sections`: MediaWiki 1.43 added `tocdata` to replace it (T328605), and 1.46
 * deprecated `sections` (T319141). Both list the same headings.
 *
 * `parsetree` is the preprocessor's own reading: which braces are templates, where each `|` and `=` falls,
 * which headings are sections. It is what the parser follows, so it is the closest thing to a specification.
 */
private const val PROPERTIES = "text|templates|links|tocdata|externallinks|parsetree"

/**
 * Records the corpus and writes it as JSON.
 *
 * The first argument that is not an option is the file to write. A case already in that file with the same
 * input is kept as it was recorded, so adding cases does not re-record the rest; `--all` records every case
 * again.
 *
 * `--wiki=` and a URL, such as `--wiki=http://localhost:8080` for the MediaWiki that
 * `.github/mediawiki/start.sh` starts, records the cases from that wiki instead of from [WIKI], and each case
 * recorded there names it. A case that needs a page to exist, as `{{!!}}` does, is recorded from a wiki made
 * for it, rather than from somebody else's.
 */
@NotCoverable("the entry point of a program, which reads the real wikis")
public fun main(args: Array<String>) {
    runBlocking { recordCorpus(args, ToolEnvironment.SYSTEM) }
}

/** What [main] does with [args], asking the wiki and printing through [environment]. */
internal suspend fun recordCorpus(args: Array<String>, environment: ToolEnvironment) {
    val target =
        environment.workingDirectory.resolve(
            args.firstOrNull { !it.startsWith("--") } ?: "wikitext-cases.json"
        )
    val known = if ("--all" in args || !target.exists()) emptyMap() else recorded(target)
    val document = record(known, wikiFrom(args), environment)

    target.writeText(document)
    val added = WikitextCases.ALL.count { (it.name to it.input) !in known }
    environment.output.appendLine("wrote $target: ${WikitextCases.ALL.size} cases, $added recorded now")
}

/** The cases [target] already holds, by name and input; one missing either matches no case. */
private fun recorded(target: Path): Map<Pair<String?, String?>, JsonObject> =
    Json.parseToJsonElement(target.readText()).jsonObject.array("cases").objects().associateBy {
        it.string("name") to it.string("input")
    }

/** A wiki to record from: the name each case recorded there carries, `null` for [WIKI], and its API. */
private class CorpusWiki(val name: String?, val endpoint: ApiEndpoint)

/** The wiki `--wiki=` names among [args], or [WIKI]. */
private fun wikiFrom(args: Array<String>): CorpusWiki {
    val url = args.firstOrNull { it.startsWith(WIKI_OPTION) }?.removePrefix(WIKI_OPTION)
    if (url == null) return CorpusWiki(null, ApiEndpoint(server = WIKI))
    val secure = url.startsWith("https://")
    require(secure || url.startsWith("http://")) {
        "$WIKI_OPTION takes a URL starting http:// or https://: $url"
    }
    val rest = url.substringAfter("://")
    val path = rest.substringAfter('/', "").trimEnd('/')
    return CorpusWiki(
        url,
        ApiEndpoint(rest.substringBefore('/'), if (path.isEmpty()) "" else "/$path", secure),
    )
}

private const val WIKI_OPTION = "--wiki="

/**
 * The corpus as a JSON document, recording from [source] only the cases [known] does not already hold.
 *
 * The reads are politely slow, since this is somebody else's production wiki and the corpus is recorded once
 * rather than on every build. They ignore replica lag: `action=parse` is answered from the parser rather than
 * from a database replica, so lag is no reason to refuse it.
 */
private suspend fun record(
    known: Map<Pair<String?, String?>, JsonObject>,
    source: CorpusWiki,
    environment: ToolEnvironment,
): String {
    val userAgent =
        UserAgent(
            "kwikibot-wikitext-corpus",
            "0.1.0",
            "https://en.wiktionary.org/wiki/User:Fenakhay",
        )

    return environment.client().use { client ->
        val transport =
            KtorTransport(
                client = client,
                endpoint = source.endpoint,
                userAgent = userAgent,
                throttle = Throttle(read = 500.milliseconds, timeSource = environment.timeSource),
                maxlag = null,
            )

        val cases = buildJsonArray {
            WikitextCases.ALL.forEachIndexed { index, case ->
                add(known[case.name to case.input] ?: record(transport, case, source.name))
                if ((index + 1) % PROGRESS_EVERY == 0) {
                    environment.log.appendLine("  ${index + 1}/${WikitextCases.ALL.size}")
                }
            }
        }

        val document = buildJsonObject {
            put("wiki", WIKI)
            put(
                "about",
                "What MediaWiki makes of each fragment, recorded from action=parse and replayed " +
                    "offline. Every title in the inputs is one no wiki has, so the structure " +
                    "describes what was written rather than what a template expanded to.",
            )
            put("cases", cases)
        }
        PRETTY.encodeToString(JsonObject.serializer(), document)
    }
}

/**
 * What [transport]'s wiki makes of [case]. The output is asked for without its wrapping div, whose classes
 * vary between skins and releases and would make the recording churn for no reason.
 */
private suspend fun record(
    transport: MediaWikiTransport,
    case: WikitextCases.Case,
    wiki: String?,
): JsonObject {
    val response =
        transport
            .call(
                ApiRequest.of(
                    "parse",
                    "text" to case.input,
                    "title" to "Sandbox",
                    "contentmodel" to "wikitext",
                    "prop" to PROPERTIES,
                    "disablelimitreport" to "1",
                    "disableeditsection" to "1",
                    "wrapoutputclass" to "",
                )
            )
            .throwOnError()

    val parsed = response.obj("parse") ?: JsonObject(emptyMap())

    return buildJsonObject {
        put("name", case.name)
        put("input", case.input)
        wiki?.let { put("wiki", it) }
        putJsonObject("mediawiki") {
            put("html", parsed.html())
            putJsonArray("templates") { parsed.titles("templates").forEach { add(it) } }
            putJsonArray("links") { parsed.titles("links").forEach { add(it) } }
            putJsonArray("sections") { parsed.headings().forEach { add(it) } }
            putJsonArray("externallinks") { parsed.array("externallinks").strings().forEach { add(it) } }
            put("parsetree", parsed.string("parsetree").orEmpty())
        }
    }
}

/**
 * The rendered HTML with the wrapper and whitespace differences taken out.
 *
 * MediaWiki varies the paragraph padding and the trailing newline between releases; keeping those would make
 * the corpus churn on a wiki upgrade rather than on a behaviour change.
 */
private fun JsonObject.html(): String = string("text").orEmpty().replace(Regex("\\s+"), " ").trim()

private fun JsonObject.titles(key: String): List<String> =
    array(key).objects().mapNotNull { it.string("title") }

/**
 * The headings as `level:text`, the form the corpus records.
 *
 * `tocdata` leaves out a key whose value is the default, -1 for the level and empty for the text, and a
 * heading missing either is skipped.
 */
private fun JsonObject.headings(): List<String> =
    obj("tocdata")?.array("sections").objects().mapNotNull { entry ->
        val line = entry.string("line") ?: return@mapNotNull null
        val level = entry.string("hLevel") ?: return@mapNotNull null
        "$level:$line"
    }

private const val PROGRESS_EVERY = 20

private val PRETTY = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
}

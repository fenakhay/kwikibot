package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.internal.wire.Capabilities
import com.fenakhay.kwikibot.client.internal.wire.Registry
import com.fenakhay.kwikibot.client.internal.wire.Wire
import com.fenakhay.kwikibot.client.service.ParseProperty
import com.fenakhay.kwikibot.client.service.RenderRequest
import com.fenakhay.kwikibot.client.service.RenderService
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.render.LimitReport
import com.fenakhay.kwikibot.model.render.ParsedPage
import com.fenakhay.kwikibot.model.render.RenderedSection
import com.fenakhay.kwikibot.model.render.ResolvedLink
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.ParamInfo
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.flag
import com.fenakhay.kwikibot.protocol.decode.int
import com.fenakhay.kwikibot.protocol.decode.long
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.decode.strings
import com.fenakhay.kwikibot.protocol.throwOnError
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal class ApiRenderService(
    private val transport: MediaWikiTransport,
    private val decoder: PageDecoder,
    private val namespaces: NamespaceMap,
    private val capabilities: Capabilities = Capabilities(ParamInfo(transport), transport.endpoint.server),
) : RenderService {

    override suspend fun sections(page: PageRef): List<RenderedSection> =
        parse(RenderRequest.page(page, setOf(ParseProperty.TOC_DATA))).sections

    override suspend fun render(page: PageRef): String =
        parse(RenderRequest.page(page, setOf(ParseProperty.TEXT))).html.orEmpty()

    override suspend fun renderText(wikitext: String, context: PageRef): String =
        parse(RenderRequest.text(wikitext, context, setOf(ParseProperty.TEXT))).html.orEmpty()

    override suspend fun resolve(page: PageRef, properties: Set<ParseProperty>): ParsedPage =
        parse(RenderRequest.page(page, properties))

    override suspend fun resolveText(
        wikitext: String,
        context: PageRef,
        properties: Set<ParseProperty>,
    ): ParsedPage = parse(RenderRequest.text(wikitext, context, properties))

    /**
     * Leaves out the edit-section links and the limit report's comment, which are markup for a reader and
     * only get in the way of code reading the result. The limit data is still returned.
     */
    override suspend fun parse(request: RenderRequest): ParsedPage {
        val properties = request.properties
        val response =
            transport
                .call(
                    ApiRequest.of(
                        "parse",
                        *source(request),
                        *namespaces.sandboxParams(request.sandbox),
                        "revid" to request.revision?.value?.toString(),
                        "parser" to request.parser?.apiValue,
                        "prop" to properties.flatMap { wire(it) }.distinct().joinToString("|"),
                        "disableeditsection" to "1",
                        "disablelimitreport" to "1",
                    )
                )
                .throwOnError()

        val parsed = response.obj("parse") ?: return ParsedPage()

        return ParsedPage(
            html = parsed.string("text"),
            sections = parsed.sections(),
            links = parsed.array("links").objects().mapNotNull { it.toLink() },
            templates = parsed.array("templates").objects().mapNotNull { it.toLink() },
            categories = parsed.array("categories").objects().mapNotNull { it.toCategory() },
            images = parsed.array("images").strings().filter { it.isNotEmpty() }.mapNotNull { it.toFile() },
            externalLinks = parsed.array("externallinks").strings().filter { it.isNotEmpty() },
            revision = parsed.long("revid")?.let { RevisionId(it) },
            limitReport = parsed.array("limitreportdata")?.let { limitReport(it) },
        )
    }

    /**
     * The limit report's rows: each a name and its values under the keys `0`, `1` and on, a number or a
     * string as the row has it.
     */
    private fun limitReport(rows: JsonArray): LimitReport =
        LimitReport(
            rows.objects().associate { row ->
                row.string("name").orEmpty() to
                    row.keys
                        .mapNotNull { it.toIntOrNull() }
                        .sorted()
                        .map { row.string(it.toString()).orEmpty() }
            }
        )

    /** What is parsed: a saved page, or text, which needs a title for relative links to resolve against. */
    private fun source(request: RenderRequest): Array<Pair<String, String?>> {
        val page = request.page
        return if (page != null) {
            arrayOf("page" to namespaces.format(page.title))
        } else {
            arrayOf(
                "text" to request.text,
                "title" to namespaces.format(request.context!!.title),
                "contentmodel" to WIKITEXT,
            )
        }
    }

    /** What [property] goes out as on this wiki: its own value, or the spelling this wiki takes. */
    private suspend fun wire(property: ParseProperty): List<String> =
        when (val choice = property.choice) {
            null -> listOf(property.apiValue)
            else -> capabilities.resolve(choice)
        }

    /**
     * The headings, from whichever of the two shapes the wiki answered with.
     *
     * `tocdata` is the table of contents MediaWiki added in 1.43.6, and `sections` the list it replaced. They
     * carry the same headings under different keys, and `tocdata` leaves out every key that is at its
     * default.
     */
    private fun JsonObject.sections(): List<RenderedSection> {
        val toc = obj("tocdata") ?: return array("sections").objects().map { it.toSection() }
        return toc.array("sections").objects().map { it.fromTocData() }
    }

    /**
     * A heading from `tocdata`, whose `hLevel` of -1 says it does not know the level and which then leaves
     * the key out, so both read as 0.
     */
    private fun JsonObject.fromTocData() =
        RenderedSection(
            index = string("index").orEmpty(),
            heading = string("line").orEmpty(),
            level = int("hLevel")?.takeIf { it >= 0 } ?: 0,
            tocLevel = int("tocLevel") ?: 0,
            number = string("number").orEmpty(),
            anchor = string("anchor").orEmpty(),
            byteOffset = int("codepointOffset"),
        )

    private fun JsonObject.toSection() =
        RenderedSection(
            index = string("index").orEmpty(),
            heading = string("line").orEmpty(),
            level = int("level") ?: 0,
            tocLevel = int("toclevel") ?: 0,
            number = string("number").orEmpty(),
            anchor = string("anchor").orEmpty(),
            byteOffset = int("byteoffset"),
        )

    /**
     * A link the page makes. `exists` is a real boolean, and false is sent rather than omitted: testing for
     * the key's presence reports every red link as existing, which is the answer backwards.
     */
    private fun JsonObject.toLink(): ResolvedLink? {
        val page = decoder.refOf(this) ?: return null
        return ResolvedLink(page = page, exists = flag("exists"))
    }

    /**
     * A category entry, which arrives as a database key rather than as a title.
     *
     * No namespace and underscores for spaces, unlike everywhere else the API names a page, so it is
     * normalised here rather than left for the caller to trip over.
     */
    private fun JsonObject.toCategory(): PageRef? =
        string("category")
            ?.takeIf { it.isNotEmpty() }
            ?.let { decoder.refOf(it.replace('_', ' '), Namespace.CATEGORY.id) }

    /** A file entry, which arrives as a database key as a category does, and is normalised the same way. */
    private fun String.toFile(): PageRef? = decoder.refOf(replace('_', ' '), Namespace.FILE.id)

    private companion object {
        const val WIKITEXT = "wikitext"

        /** The choice an entry goes out through, for the entries MediaWiki has respelled. */
        @Suppress("DEPRECATION")
        val ParseProperty.choice: Wire.Choice?
            get() =
                when (this) {
                    ParseProperty.TOC_DATA,
                    ParseProperty.SECTIONS -> Registry.TABLE_OF_CONTENTS
                    else -> null
                }
    }
}

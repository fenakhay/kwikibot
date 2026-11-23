package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.service.CategoryMemberType
import com.fenakhay.kwikibot.client.service.CategorySort
import com.fenakhay.kwikibot.client.service.ListService
import com.fenakhay.kwikibot.client.service.RedirectFilter
import com.fenakhay.kwikibot.client.service.SearchScope
import com.fenakhay.kwikibot.client.service.SearchSort
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.page.InterwikiLink
import com.fenakhay.kwikibot.model.page.LanguageLink
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.Continuation
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transform
import kotlinx.serialization.json.JsonObject

internal class ApiListService(
    transport: MediaWikiTransport,
    private val decoder: PageDecoder,
    private val namespaces: NamespaceMap,
) : ListService {

    private val continuation = Continuation(transport)

    override fun categoryMembers(
        category: PageRef,
        type: CategoryMemberType,
        namespaces: Set<Namespace>,
        sort: CategorySort,
        startSortKey: String?,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            "categorymembers",
            limit,
            "cmtitle" to title(category),
            "cmtype" to type.apiValue,
            "cmnamespace" to namespaces.toParam(),
            "cmsort" to sort.apiValue,
            "cmstartsortkeyprefix" to startSortKey,
            "cmlimit" to limitParam(limit),
        )

    /**
     * Sends `blredirect` when [includeRedirects] is set, since without it a page linked only through a
     * redirect is invisible to the query. Such a page comes back nested under that redirect, so the nested
     * entries are read as well as the top level.
     */
    override fun backlinks(
        target: PageRef,
        namespaces: Set<Namespace>,
        includeRedirects: Boolean,
        limit: Int?,
    ): Flow<PageRef> =
        continuation
            .list(
                ApiRequest.of(
                    "query",
                    "list" to "backlinks",
                    "bltitle" to title(target),
                    "blnamespace" to namespaces.toParam(),
                    "blredirect" to if (includeRedirects) "1" else null,
                    "bllimit" to limitParam(limit),
                ),
                "backlinks",
            )
            .transform { entry ->
                decoder.refOf(entry)?.let { emit(it) }
                entry.array("redirlinks").objects().forEach { linked ->
                    decoder.refOf(linked)?.let { emit(it) }
                }
            }
            .limitedTo(limit)

    override fun transclusions(
        template: PageRef,
        namespaces: Set<Namespace>,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            "embeddedin",
            limit,
            "eititle" to title(template),
            "einamespace" to namespaces.toParam(),
            "eilimit" to limitParam(limit),
        )

    override fun linksFrom(page: PageRef, namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        prop(
            "links",
            limit,
            "titles" to title(page),
            "plnamespace" to namespaces.toParam(),
            "pllimit" to limitParam(limit),
        )

    override fun templatesOn(page: PageRef, limit: Int?): Flow<PageRef> =
        prop(
            "templates",
            limit,
            "titles" to title(page),
            "tllimit" to limitParam(limit),
        )

    override fun categoriesOf(page: PageRef, limit: Int?): Flow<PageRef> =
        prop(
            "categories",
            limit,
            "titles" to title(page),
            "cllimit" to limitParam(limit),
        )

    override fun filesOn(page: PageRef, limit: Int?): Flow<PageRef> =
        prop(
            "images",
            limit,
            "titles" to title(page),
            "imlimit" to limitParam(limit),
        )

    override fun languageLinksOn(page: PageRef, limit: Int?): Flow<LanguageLink> =
        entries(
                "langlinks",
                "titles" to title(page),
                "lllimit" to limitParam(limit),
                "llprop" to "url|autonym|langname",
            ) { entry ->
                val code = entry.string("lang")?.takeIf { it.isNotBlank() } ?: return@entries null
                LanguageLink(
                    code = LangCode(code),
                    title = entry.string("title").orEmpty(),
                    url = entry.string("url"),
                    autonym = entry.string("autonym"),
                    name = entry.string("langname"),
                )
            }
            .limitedTo(limit)

    override fun interwikiLinksOn(page: PageRef, limit: Int?): Flow<InterwikiLink> =
        entries(
                "iwlinks",
                "titles" to title(page),
                "iwlimit" to limitParam(limit),
                "iwprop" to "url",
            ) { entry ->
                InterwikiLink(
                    prefix = entry.string("prefix").orEmpty(),
                    title = entry.string("title").orEmpty(),
                    url = entry.string("url"),
                )
            }
            .limitedTo(limit)

    override fun externalLinksOn(page: PageRef, limit: Int?): Flow<String> =
        entries(
                "extlinks",
                "titles" to title(page),
                "ellimit" to limitParam(limit),
            ) { entry ->
                entry.string("url").orEmpty()
            }
            .limitedTo(limit)

    override fun allPages(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        descending: Boolean,
        redirects: RedirectFilter,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            "allpages",
            limit,
            "apnamespace" to namespace.id.toString(),
            "apfrom" to from,
            "apto" to to,
            "apprefix" to prefix,
            "apdir" to if (descending) "descending" else null,
            "apfilterredir" to redirects.apiValue.takeIf { redirects != RedirectFilter.ALL },
            "aplimit" to limitParam(limit),
        )

    override fun allCategories(
        from: String?,
        to: String?,
        prefix: String?,
        min: Int?,
        max: Int?,
        limit: Int?,
    ): Flow<PageRef> =
        categoryNames(
            "allcategories",
            limit,
            "acfrom" to from,
            "acto" to to,
            "acprefix" to prefix,
            "acmin" to min?.toString(),
            "acmax" to max?.toString(),
            "aclimit" to limitParam(limit),
        )

    override fun trackingCategories(limit: Int?): Flow<PageRef> =
        categoryNames(
            "trackingcategories",
            limit,
            "tclimit" to limitParam(limit),
        )

    override fun allLinkTargets(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = allTargets("alllinks", "al", namespace, from, to, prefix, unique, limit)

    override fun allRedirectTargets(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = allTargets("allredirects", "ar", namespace, from, to, prefix, unique, limit)

    override fun allTransclusionTargets(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = allTargets("alltransclusions", "at", namespace, from, to, prefix, unique, limit)

    override fun allFileUsages(
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = allTargets("allfileusages", "af", null, from, to, prefix, unique, limit)

    override fun prefixSearch(
        query: String,
        namespaces: Set<Namespace>,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            "prefixsearch",
            limit,
            "pssearch" to query,
            "psnamespace" to namespaces.takeIf { it.isNotEmpty() }?.joinToString("|") { it.id.toString() },
            "pslimit" to limitParam(limit),
        )

    /**
     * A list whose entries name a category instead of describing a page.
     *
     * Both modules that do this answer with a bare name: no namespace, no "title". Decoding them like every
     * other list drops every entry, and a generator that emits nothing does not stop - it pages to the end of
     * the wiki looking for a limit it will never reach.
     *
     * The names come with spaces here and with underscores from `action=parse`, and MediaWiki treats the two
     * as the same character in a title, so both are normalised to the spelling used elsewhere.
     */
    private fun categoryNames(
        module: String,
        limit: Int?,
        vararg params: Pair<String, String?>,
    ): Flow<PageRef> =
        continuation
            .list(ApiRequest.of("query", "list" to module, *params), module)
            .mapNotNull { entry ->
                entry
                    .string("category")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { decoder.refOf(it.replace('_', ' '), Namespace.CATEGORY.id) }
            }
            .limitedTo(limit)

    /**
     * The four link-target enumerations, which differ only in module, prefix and whether a namespace applies.
     *
     * `allfileusages` has no namespace: its targets are always files.
     */
    @Suppress("LongParameterList")
    private fun allTargets(
        module: String,
        prefix: String,
        namespace: Namespace?,
        from: String?,
        to: String?,
        titlePrefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            module,
            limit,
            "${prefix}namespace" to namespace?.id?.toString(),
            "${prefix}from" to from,
            "${prefix}to" to to,
            "${prefix}prefix" to titlePrefix,
            "${prefix}unique" to if (unique) "1" else null,
            "${prefix}limit" to limitParam(limit),
        )

    override fun search(
        query: String,
        namespaces: Set<Namespace>,
        scope: SearchScope,
        sort: SearchSort,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            "search",
            limit,
            "srsearch" to query,
            "srnamespace" to namespaces.toParam(),
            "srwhat" to scope.apiValue,
            "srsort" to sort.apiValue,
            "srlimit" to limitParam(limit),
        )

    /**
     * `querypage` is the one list module that does not answer with a list: its key holds an object naming the
     * special page, with the pages under `results`.
     */
    override fun specialPage(name: String, limit: Int?): Flow<PageRef> =
        continuation
            .batches(
                ApiRequest.of(
                    "query",
                    "list" to "querypage",
                    "qppage" to name,
                    "qplimit" to limitParam(limit),
                )
            )
            .transform { response ->
                response.obj("query")?.obj("querypage")?.array("results").objects().forEach { entry ->
                    decoder.refOf(entry)?.let { emit(it) }
                }
            }
            .limitedTo(limit)

    override fun externalLinkUsage(
        url: String,
        protocol: String?,
        namespaces: Set<Namespace>,
        limit: Int?,
    ): Flow<PageRef> =
        list(
            "exturlusage",
            limit,
            "euquery" to url,
            "euprotocol" to protocol,
            "eunamespace" to namespaces.toParam(),
            "eulimit" to limitParam(limit),
        )

    /**
     * Never asks for `max`, which the module does not accept: it caps a request at [RANDOM_BATCH] for
     * everybody, and the continuation is what gets more.
     */
    override fun randomPages(namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        list(
            "random",
            limit,
            "rnnamespace" to namespaces.toParam(),
            "rnlimit" to (limit?.coerceAtMost(RANDOM_BATCH) ?: RANDOM_BATCH).toString(),
        )

    override fun watchlist(namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        list(
            "watchlistraw",
            limit,
            "wrnamespace" to namespaces.toParam(),
            "wrlimit" to limitParam(limit),
        )

    override fun pagesWithProperty(property: String, limit: Int?): Flow<PageRef> =
        list(
            "pageswithprop",
            limit,
            "pwppropname" to property,
            "pwplimit" to limitParam(limit),
        )

    override fun protectedTitles(namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        list(
            "protectedtitles",
            limit,
            "ptnamespace" to namespaces.toParam(),
            "ptlimit" to limitParam(limit),
        )

    /** A `list=` query, flattened into references. */
    private fun list(
        module: String,
        limit: Int?,
        vararg params: Pair<String, String?>,
    ): Flow<PageRef> =
        continuation
            .list(ApiRequest.of("query", "list" to module, *params), module)
            .mapNotNull { decoder.refOf(it) }
            .limitedTo(limit)

    /**
     * A `prop=` query whose results hang off the queried page.
     *
     * These arrive nested under the page rather than in a top-level list, so the entries are pulled out of
     * each page entry instead.
     */
    private fun prop(
        module: String,
        limit: Int?,
        vararg params: Pair<String, String?>,
    ): Flow<PageRef> = entries(module, *params) { decoder.refOf(it) }.limitedTo(limit)

    /**
     * A `prop=` query whose entries are not page references.
     *
     * The same shape as [prop], but the entries describe something other than a page - a language link, a
     * URL - so the caller says how to read one. An entry [read] cannot make anything of is skipped.
     */
    private fun <T : Any> entries(
        module: String,
        vararg params: Pair<String, String?>,
        read: (JsonObject) -> T?,
    ): Flow<T> = flow {
        continuation.pages(ApiRequest.of("query", "prop" to module, *params)).collect { page ->
            page.array(module).objects().forEach { entry -> read(entry)?.let { emit(it) } }
        }
    }

    private fun title(ref: PageRef): String = namespaces.format(ref.title)

    private fun Set<Namespace>.toParam(): String? = takeIf {
        it.isNotEmpty()
    }
        ?.joinToString("|") { it.id.toString() }

    private companion object {
        /** What `list=random` returns at most in one request, for any account. */
        const val RANDOM_BATCH = 10
    }
}

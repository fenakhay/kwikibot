package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.client.service.CategoryMemberType
import com.fenakhay.kwikibot.client.service.CategorySort
import com.fenakhay.kwikibot.client.service.ListService
import com.fenakhay.kwikibot.client.service.RedirectFilter
import com.fenakhay.kwikibot.client.service.SearchScope
import com.fenakhay.kwikibot.client.service.SearchSort
import com.fenakhay.kwikibot.model.page.InterwikiLink
import com.fenakhay.kwikibot.model.page.LanguageLink
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow

/**
 * Listings that exist only in memory, built from maps of what each page lists: the members of a category, the
 * pages that transclude a template or link to a page, the links on a page, a special page's results.
 *
 * Titles are written as a wiki writes them, prefix and all: `"Category:English nouns" to listOf("cat",
 * "Category:Cats")`. A category may be named without its prefix, and a template too. A listing is narrowed by
 * namespace and cut at its limit as the wiki's would be, and a category's members by kind: pages,
 * subcategories or files, by their namespace.
 *
 * A page no map names lists nothing, which is a true answer for a wiki seeded with these maps. Every other
 * listing, and a category sorted otherwise than by sort key or started part-way, is not implemented and says
 * so, so a test cannot pass on an empty answer to a question it never seeded.
 *
 * ```
 * val wiki = FakeWiki(FakePageService("cat" to "…"), lists = FakeListService(
 *     categoryMembers = mapOf("Category:English nouns" to listOf("cat")),
 * ))
 * ```
 *
 * @param categoryMembers each category's members.
 * @param transclusions the pages each template is transcluded on.
 * @param backlinks the pages that link to each page.
 * @param linksFrom the pages each page links to.
 * @param specialPages each special page's results, by its name, `Wantedcategories`.
 * @param wiki the wiki the pages are on, which must be the wiki's that lists them.
 * @param namespaces the namespaces titles are read against.
 * @throws IllegalArgumentException if a title is not one a page can have.
 */
public class FakeListService(
    categoryMembers: Map<String, List<String>> = emptyMap(),
    transclusions: Map<String, List<String>> = emptyMap(),
    backlinks: Map<String, List<String>> = emptyMap(),
    linksFrom: Map<String, List<String>> = emptyMap(),
    specialPages: Map<String, List<String>> = emptyMap(),
    private val wiki: WikiId = WikiId("testwiki"),
    private val namespaces: NamespaceMap = NamespaceMap.CANONICAL,
) : ListService {

    private val members = listed(categoryMembers, Namespace.CATEGORY)
    private val transcluded = listed(transclusions, Namespace.TEMPLATE)
    private val linking = listed(backlinks, Namespace.MAIN)
    private val linked = listed(linksFrom, Namespace.MAIN)
    private val special = specialPages.mapValues { [_, titles] -> titles.map { ref(it, Namespace.MAIN) } }

    override fun categoryMembers(
        category: PageRef,
        type: CategoryMemberType,
        namespaces: Set<Namespace>,
        sort: CategorySort,
        startSortKey: String?,
        limit: Int?,
    ): Flow<PageRef> {
        if (sort != CategorySort.SORTKEY) refuse("categoryMembers sorted by $sort")
        if (startSortKey != null) refuse("categoryMembers from a sort key")
        val kind: (PageRef) -> Boolean =
            when (type) {
                CategoryMemberType.PAGE -> { ref ->
                    ref.namespace != Namespace.CATEGORY && ref.namespace != Namespace.FILE
                }
                CategoryMemberType.SUBCATEGORY -> { ref ->
                    ref.namespace == Namespace.CATEGORY
                }
                CategoryMemberType.FILE -> { ref ->
                    ref.namespace == Namespace.FILE
                }
            }
        return answer(members[category.key].orEmpty().filter(kind), namespaces, limit)
    }

    override fun backlinks(
        target: PageRef,
        namespaces: Set<Namespace>,
        includeRedirects: Boolean,
        limit: Int?,
    ): Flow<PageRef> {
        if (!includeRedirects) refuse("backlinks without redirects")
        return answer(linking[target.key].orEmpty(), namespaces, limit)
    }

    override fun transclusions(template: PageRef, namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        answer(transcluded[template.key].orEmpty(), namespaces, limit)

    override fun linksFrom(page: PageRef, namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        answer(linked[page.key].orEmpty(), namespaces, limit)

    override fun specialPage(name: String, limit: Int?): Flow<PageRef> =
        answer(special[name] ?: refuse("specialPage($name), which it was not seeded with"), emptySet(), limit)

    override fun templatesOn(page: PageRef, limit: Int?): Flow<PageRef> = refuse("templatesOn")

    override fun categoriesOf(page: PageRef, limit: Int?): Flow<PageRef> = refuse("categoriesOf")

    override fun filesOn(page: PageRef, limit: Int?): Flow<PageRef> = refuse("filesOn")

    override fun languageLinksOn(page: PageRef, limit: Int?): Flow<LanguageLink> = refuse("languageLinksOn")

    override fun interwikiLinksOn(page: PageRef, limit: Int?): Flow<InterwikiLink> =
        refuse("interwikiLinksOn")

    override fun externalLinksOn(page: PageRef, limit: Int?): Flow<String> = refuse("externalLinksOn")

    override fun allPages(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        descending: Boolean,
        redirects: RedirectFilter,
        limit: Int?,
    ): Flow<PageRef> = refuse("allPages")

    override fun allCategories(
        from: String?,
        to: String?,
        prefix: String?,
        min: Int?,
        max: Int?,
        limit: Int?,
    ): Flow<PageRef> = refuse("allCategories")

    override fun trackingCategories(limit: Int?): Flow<PageRef> = refuse("trackingCategories")

    override fun allLinkTargets(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = refuse("allLinkTargets")

    override fun allRedirectTargets(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = refuse("allRedirectTargets")

    override fun allTransclusionTargets(
        namespace: Namespace,
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = refuse("allTransclusionTargets")

    override fun allFileUsages(
        from: String?,
        to: String?,
        prefix: String?,
        unique: Boolean,
        limit: Int?,
    ): Flow<PageRef> = refuse("allFileUsages")

    override fun prefixSearch(query: String, namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        refuse("prefixSearch")

    override fun search(
        query: String,
        namespaces: Set<Namespace>,
        scope: SearchScope,
        sort: SearchSort,
        limit: Int?,
    ): Flow<PageRef> = refuse("search")

    override fun externalLinkUsage(
        url: String,
        protocol: String?,
        namespaces: Set<Namespace>,
        limit: Int?,
    ): Flow<PageRef> = refuse("externalLinkUsage")

    override fun randomPages(namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> = refuse("randomPages")

    override fun watchlist(namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> = refuse("watchlist")

    override fun pagesWithProperty(property: String, limit: Int?): Flow<PageRef> = refuse("pagesWithProperty")

    override fun protectedTitles(namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        refuse("protectedTitles")

    private fun listed(map: Map<String, List<String>>, keyNamespace: Namespace): Map<Key, List<PageRef>> =
        map.entries.associate { [title, titles] ->
            ref(title, keyNamespace).key to titles.map { ref(it, Namespace.MAIN) }
        }

    private fun answer(pages: List<PageRef>, namespaces: Set<Namespace>, limit: Int?): Flow<PageRef> =
        pages
            .filter { namespaces.isEmpty() || it.namespace in namespaces }
            .let { if (limit == null) it else it.take(limit) }
            .asFlow()

    private fun ref(title: String, defaultNamespace: Namespace): PageRef {
        val parsed = Title.parse(title, namespaces, defaultNamespace = defaultNamespace)
        require(parsed is Title.Local) { "'$title' is not a title a page on this wiki can have" }
        return PageRef(wiki, parsed.copy(fragment = null))
    }

    /**
     * Where a page is listed: its namespace and its title, its first letter in capitals as the wiki has it.
     */
    private data class Key(val namespace: Namespace, val text: String)

    private val PageRef.key: Key
        get() = Key(namespace, title.text.replaceFirstChar { it.uppercaseChar() })

    private fun refuse(what: String): Nothing =
        throw NotImplementedError(
            "FakeListService does not implement $what. Seed the listing it does implement, or pass a " +
                "service of your own: an empty answer would make the test pass while the bot did nothing."
        )
}

package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.service.CategoryMemberType
import com.fenakhay.kwikibot.client.service.SearchScope
import com.fenakhay.kwikibot.model.page.CategoryInfo
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.io.files.Path

/**
 * Where a bot run gets its pages.
 *
 * A function of a wiki rather than a ready-made [Flow], so a source can be named on a command line before a
 * session exists to run it against.
 */
public fun interface PageSource {

    /** The pages this source names, as a cold flow. */
    public fun pages(wiki: Wiki): Flow<PageRef>

    /** The sources a bot most often reads its work from. */
    public companion object {

        /** A source that yields the given pages, resolved against the wiki when it runs. */
        public fun titles(titles: List<String>): PageSource =
            counted({ titles.size }) { wiki -> titles.asFlow().map { wiki.ref(it) } }

        /** Every source in turn, in the order given. Counted when every one of [sources] is. */
        public fun concat(sources: List<PageSource>): PageSource =
            counted({ wiki -> sources.map { it.count(wiki) ?: return@counted null }.sum() }) { wiki ->
                flow { sources.forEach { source -> emitAll(source.pages(wiki)) } }
            }

        /** A source that yields nothing, for the case where nothing was asked for. */
        public val EMPTY: PageSource = PageSource { emptyList<PageRef>().asFlow() }
    }
}

/**
 * A [PageSource] that can say how many pages it will give before giving them, so that a run's progress has a
 * total from the start.
 */
public interface CountedPageSource : PageSource {

    /**
     * How many pages [pages] will give on [wiki], or `null` when that cannot be told without listing them.
     */
    public suspend fun count(wiki: Wiki): Int?
}

/** How many pages this source will give on [wiki], when it can tell; see [CountedPageSource]. */
public suspend fun PageSource.count(wiki: Wiki): Int? = (this as? CountedPageSource)?.count(wiki)

/** A source giving [pages], which says it will give [count] of them. */
private fun counted(count: suspend (Wiki) -> Int?, pages: (Wiki) -> Flow<PageRef>): PageSource =
    object : CountedPageSource {
        override fun pages(wiki: Wiki): Flow<PageRef> = pages(wiki)

        override suspend fun count(wiki: Wiki): Int? = count(wiki)
    }

/**
 * Reads the page sources a command line names.
 *
 * The syntax is `kind:argument`: `cat:English lemmas`, `page:volcano`, `transcludes:Template:col`.
 *
 * ```
 * val source = PageSourceSpec.parse("cat:English lemmas")
 * ```
 */
public object PageSourceSpec {

    /**
     * The source [spec] names.
     *
     * @throws IllegalArgumentException if the kind is not one of [kinds], listing them — a mistyped source
     *   should say what was available, not fail silently on an empty run.
     */
    public fun parse(spec: String): PageSource {
        val kind = spec.substringBefore(':', missingDelimiterValue = "").lowercase()
        val argument = spec.substringAfter(':', missingDelimiterValue = "")

        require(kind.isNotEmpty()) {
            "a page source looks like 'kind:argument'; got '$spec'"
        }
        require(kind in kinds) {
            "unknown page source '$kind'; available: ${kinds.joinToString(", ")}"
        }
        require(argument.isNotEmpty() || kind in ARGUMENTLESS) {
            "the '$kind' page source needs an argument"
        }

        return SOURCES.getValue(kind)(argument)
    }

    /** Every source in a list of specs, in order. */
    public fun parseAll(specs: List<String>): PageSource = PageSource.concat(specs.map { parse(it) })

    /**
     * How each kind builds its source from the argument, in the order [kinds] lists them.
     *
     * One map holds both, so every listed kind has a builder.
     *
     * A `file` is a file of titles, one per line, which is how a bot run is resumed or a list from somewhere
     * else is fed in. Blank lines and `#` comments are ignored.
     */
    private val SOURCES: Map<String, (String) -> PageSource> =
        linkedMapOf(
            "page" to { argument -> PageSource.titles(listOf(argument)) },
            "cat" to
                { argument ->
                    counted({ wiki -> wiki.categorySize(argument)?.pages }) { wiki ->
                        wiki.lists.categoryMembers(wiki.category(argument))
                    }
                },
            "subcats" to
                { argument ->
                    counted({ wiki -> wiki.categorySize(argument)?.subcategories }) { wiki ->
                        wiki.lists.categoryMembers(wiki.category(argument), CategoryMemberType.SUBCATEGORY)
                    }
                },
            "catfiles" to
                { argument ->
                    counted({ wiki -> wiki.categorySize(argument)?.files }) { wiki ->
                        wiki.lists.categoryMembers(wiki.category(argument), CategoryMemberType.FILE)
                    }
                },
            "links" to { argument -> PageSource { wiki -> wiki.lists.linksFrom(wiki.ref(argument)) } },
            "backlinks" to { argument -> PageSource { wiki -> wiki.lists.backlinks(wiki.ref(argument)) } },
            "transcludes" to
                { argument ->
                    PageSource { wiki -> wiki.lists.transclusions(wiki.ref(argument)) }
                },
            "search" to
                { argument ->
                    PageSource { wiki -> wiki.lists.search(argument, scope = SearchScope.TEXT) }
                },
            "prefix" to { argument -> PageSource { wiki -> wiki.lists.allPages(prefix = argument) } },
            "allpages" to
                { argument ->
                    PageSource { wiki -> wiki.lists.allPages(from = argument.takeIf { it.isNotEmpty() }) }
                },
            "special" to { argument -> PageSource { wiki -> wiki.lists.specialPage(argument) } },
            "usercontribs" to
                { argument ->
                    PageSource { wiki -> wiki.users.contributions(argument).map { it.page } }
                },
            "recentchanges" to
                { argument ->
                    PageSource { wiki ->
                        wiki.logs.recentChanges(limit = argument.toIntOrNull() ?: DEFAULT_RECENT).mapNotNull {
                            it.page
                        }
                    }
                },
            "file" to
                { argument ->
                    counted({ titlesIn(argument).size }) { wiki ->
                        titlesIn(argument).asFlow().map { wiki.ref(it) }
                    }
                },
        )

    /** The source kinds [parse] understands. */
    public val kinds: List<String> = SOURCES.keys.toList()

    private val ARGUMENTLESS = setOf("allpages", "recentchanges")

    /**
     * The category [name] names. `cat:Foo` and `cat:Category:Foo` name the same category; resolving against
     * the category namespace by default means a bot author does not have to remember which one to write.
     */
    private fun Wiki.category(name: String): PageRef = ref(name, Namespace.CATEGORY)

    /** What the wiki says the category [name] holds, by kind of member. */
    private suspend fun Wiki.categorySize(name: String): CategoryInfo? {
        val category = category(name)
        return pages.categoryInfo(listOf(category))[category]
    }

    /** The titles in the file at [path], one a line, leaving out blank lines and `#` comments. */
    private fun titlesIn(path: String): List<String> =
        Path(path).readText().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    private const val DEFAULT_RECENT = 100
}

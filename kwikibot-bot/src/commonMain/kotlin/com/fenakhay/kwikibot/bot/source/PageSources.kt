package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.model.dump.CachedDump
import com.fenakhay.kwikibot.client.model.dump.DumpSet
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
import kotlinx.datetime.LocalDate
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

        /**
         * The pages of the XML dump at [path], in the dump's order, with the text it holds for each, so that
         * a bot can be run over a whole dump to see what it would do without reading the wiki; see
         * [ContentPageSource]. The dump is read as `XmlDump.flow` reads it, on every processor.
         *
         * A directory is read as the release it holds, laid out as Wikimedia's dump server keeps one, as
         * `DumpCache.open` reads it, file after file in the order its pages come in.
         *
         * @param path the dump: plain XML, `.gz` or `.bz2`, or a release's directory.
         * @param namespaces the namespaces whose pages are wanted, or every one when it is empty.
         * @throws IllegalArgumentException for a directory that holds no release.
         */
        public fun dump(path: Path, namespaces: Set<Int> = emptySet()): ContentPageSource =
            dumpPageSource(path, namespaces)

        /**
         * The pages of [dump], a release kept by a `DumpCache`, file after file in the order its pages come
         * in, with the text it holds for each; see [ContentPageSource]. A run that records its state names it
         * by the release, so the next release starts the state afresh.
         *
         * @param dump the release to read.
         * @param namespaces the namespaces whose pages are wanted, or every one when it is empty.
         */
        public fun dump(dump: CachedDump, namespaces: Set<Int> = emptySet()): ContentPageSource =
            cachedDumpSource(dump, namespaces)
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
 * The syntax is `kind:argument`: `cat:English lemmas`, `page:volcano`, `transcludes:Template:col`,
 * `dump:enwiktionary-latest-pages-articles.xml.bz2`. A dump's namespaces follow its path after an `@`:
 * `dump:pages.xml.bz2@0,14` reads the main and category namespaces alone.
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
     * else is fed in. Blank lines and `#` comments are ignored. A `dump` is an XML dump, whose pages come
     * with their text; see [PageSource.dump].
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
            "dump" to { argument -> dumpSource(argument) },
            "wikidump" to { argument -> wikiDumpSource(argument) },
        )

    /** The source kinds [parse] understands. */
    public val kinds: List<String> = SOURCES.keys.toList()

    private val ARGUMENTLESS = setOf("allpages", "recentchanges", "wikidump")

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

    /**
     * The dump [argument] names: a path, with the namespaces wanted after an `@` as numbers separated by
     * commas. An `@` followed by anything else is part of the path.
     */
    private fun dumpSource(argument: String): ContentPageSource {
        val namespaces =
            argument
                .substringAfterLast('@', missingDelimiterValue = "")
                .split(',')
                .map { it.trim().toIntOrNull() }
                .takeIf { '@' in argument && it.none { namespace -> namespace == null } }
                ?.filterNotNull()
        val path = if (namespaces == null) argument else argument.substringBeforeLast('@')
        require(path.isNotEmpty()) { "the 'dump' page source needs the path of a dump" }
        return PageSource.dump(Path(path), namespaces.orEmpty().toSet())
    }

    /**
     * The cached dump [argument] names: `[wiki][/set][/date][@namespaces]`, as `enwiktionary/articles@0`. The
     * wiki is the run's own when left out, the set `current`, and the date the newest on disk. A set of every
     * revision is refused, since a page source gives one revision a page.
     */
    private fun wikiDumpSource(argument: String): ContentPageSource {
        val namespaces =
            argument
                .substringAfterLast('@', missingDelimiterValue = "")
                .takeIf { '@' in argument }
                ?.let { list ->
                    list.split(',').map {
                        requireNotNull(it.trim().toIntOrNull()) { "'$it' is not a namespace number" }
                    }
                }
        val parts = argument.substringBefore('@').split('/')
        val wiki = parts.first().takeIf { it.isNotEmpty() }
        require(wiki == null || WIKI.matches(wiki)) {
            "'$wiki' is not a wiki's database name, such as enwiktionary"
        }
        var set: DumpSet = DumpSet.Export.CURRENT
        var date: LocalDate? = null
        for (part in parts.drop(1).filter { it.isNotEmpty() }) {
            val named = DumpSet.of(part)
            when {
                named != null -> set = named
                else -> date = requireNotNull(dateOf(part)) { "'$part' is neither a dump set nor a date" }
            }
        }
        require(set != DumpSet.Export.HISTORY) {
            "a page source reads one revision a page, so not the history"
        }
        return WikiDumpSource(wiki, set, date, namespaces.orEmpty().toSet())
    }

    /** A date written `2026-11-01` or `20261101`, or `null`. */
    private fun dateOf(text: String): LocalDate? =
        runCatching { LocalDate.parse(text) }.getOrNull()
            ?: COMPACT_DATE.matchEntire(text)?.destructured?.let { [year, month, day] ->
                runCatching { LocalDate(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
            }

    private val WIKI = Regex("""^[a-z0-9_]+$""")

    private val COMPACT_DATE = Regex("""^(\d{4})(\d{2})(\d{2})$""")

    /** The titles in the file at [path], one a line, leaving out blank lines and `#` comments. */
    private fun titlesIn(path: String): List<String> =
        Path(path).readText().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }

    private const val DEFAULT_RECENT = 100
}

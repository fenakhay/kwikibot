package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.io.Source
import kotlinx.io.files.Path

/**
 * One page of an XML dump, with the one revision the dump carries.
 *
 * @param title the full title, with its namespace prefix.
 * @param namespace the namespace number, since a dump records the number and not the name.
 * @param pageId the wiki's id for the page.
 * @param revisionId the revision this text came from.
 * @param text the wikitext, as of that revision.
 * @param timestamp when the revision was made.
 * @param contributor who made it, absent where the dump withheld it.
 * @param comment the edit summary.
 * @param isRedirect whether the page is a redirect.
 * @param redirectTarget the page a redirect points to, as the dump names it, or `null` for a page that is not
 *   one.
 * @param model the revision's content model, such as `wikitext`, or `null` where the dump does not say.
 * @param format the serialisation of its content, such as `text/x-wiki`, or `null` where the dump does not
 *   say.
 * @param isMinor whether the edit was marked minor.
 * @param parentId the revision this one was made on, or `null` for a page's first revision.
 * @param sha1 the base-36 SHA-1 of the content, as the dump gives it.
 * @param contributorId the contributor's user id, or `null` for an IP edit or one whose contributor is
 *   hidden.
 * @param isTextDeleted whether the text has been deleted or suppressed, in which case [text] is empty.
 * @param isCommentDeleted whether the edit summary has been deleted or suppressed, in which case [comment] is
 *   empty.
 * @param isContributorDeleted whether the contributor has been hidden, in which case [contributor] is `null`.
 */
public data class DumpPage(
    val title: String,
    val namespace: Int,
    val pageId: Long,
    val revisionId: Long,
    val text: String,
    val timestamp: Instant? = null,
    val contributor: String? = null,
    val comment: String? = null,
    val isRedirect: Boolean = false,
    val redirectTarget: String? = null,
    val model: String? = null,
    val format: String? = null,
    val isMinor: Boolean = false,
    val parentId: Long? = null,
    val sha1: String? = null,
    val contributorId: Long? = null,
    val isTextDeleted: Boolean = false,
    val isCommentDeleted: Boolean = false,
    val isContributorDeleted: Boolean = false,
) {

    /** The constructor of kwikibot 1.4, kept for code compiled against it. */
    @Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
    public constructor(
        title: String,
        namespace: Int,
        pageId: Long,
        revisionId: Long,
        text: String,
        timestamp: Instant? = null,
        contributor: String? = null,
        comment: String? = null,
        isRedirect: Boolean = false,
        redirectTarget: String? = null,
    ) : this(
        title,
        namespace,
        pageId,
        revisionId,
        text,
        timestamp,
        contributor,
        comment,
        isRedirect,
        redirectTarget,
        model = null,
    )

    /** The `copy` of kwikibot 1.4, kept for code compiled against it. */
    @Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
    public fun copy(
        title: String = this.title,
        namespace: Int = this.namespace,
        pageId: Long = this.pageId,
        revisionId: Long = this.revisionId,
        text: String = this.text,
        timestamp: Instant? = this.timestamp,
        contributor: String? = this.contributor,
        comment: String? = this.comment,
        isRedirect: Boolean = this.isRedirect,
        redirectTarget: String? = this.redirectTarget,
    ): DumpPage =
        copy(
            title = title,
            namespace = namespace,
            pageId = pageId,
            revisionId = revisionId,
            text = text,
            timestamp = timestamp,
            contributor = contributor,
            comment = comment,
            isRedirect = isRedirect,
            redirectTarget = redirectTarget,
            model = model,
        )

    /** Whether this page is in one of [namespaces]. Every namespace matches an empty set. */
    public fun inNamespaces(namespaces: Set<Int>): Boolean = namespaces.isEmpty() || namespace in namespaces
}

/**
 * Which revisions of a page to read. A current-pages dump has one revision a page, which every choice reads
 * the same; they differ on a history dump, which holds a page's revisions oldest first.
 */
public enum class DumpRevisions {
    /** The first revision the dump gives for a page, which in a history dump is its oldest. */
    FIRST,

    /** The last revision the dump gives for a page, which in a history dump is its current one. */
    LATEST,

    /**
     * Every revision, each as a [DumpPage] of its own carrying the page's title, namespace, id and redirect,
     * in the order of the dump.
     */
    ALL,
}

/** How a dump is compressed. */
public enum class Compression {
    /** Plain XML. */
    NONE,

    /** gzip. */
    GZIP,

    /** bzip2, which is what Wikimedia publishes, including multistream dumps. */
    BZIP2,
}

/**
 * Reads a MediaWiki XML dump without holding it in memory.
 *
 * A current-pages dump of a large wiki is tens of gigabytes uncompressed, so this cuts it into pages, and
 * parses one at a time as it is read.
 *
 * ```
 * XmlDump.pages(Path("enwiktionary-latest-pages-articles.xml.bz2"), namespaces = setOf(0))
 *     .forEach { … }
 * ```
 *
 * **Compression** is read from the file name for a path: plain XML, `.gz`, or `.bz2`.
 *
 * **Threads.** [pages] takes one and blocks it. [scan] and [flow] use as many as they are given, reading on
 * one, and decompressing and parsing on the rest: bzip2 block by block, wherever the blocks fall, with or
 * without a multistream index. gzip has no boundaries to split on, so its decompression takes one thread, and
 * only the parsing shares out. On JavaScript there is one thread, and these keep yielding it so the page or
 * server stays live.
 *
 * **A truncated or corrupt file throws** a [com.fenakhay.kwikibot.client.model.dump.DumpFormatException],
 * after yielding every whole page before the damage, however many threads read it. An interrupted download is
 * common, and failing silently is unsafe: a bot that treats a partial dump as the whole wiki concludes that
 * every missing page has been deleted. A read on many threads checks the same things as one on a single
 * thread, every block and stream checksum and marker among them, and gives the same pages or throws.
 *
 * **History dumps.** A page's latest revision is read unless [DumpRevisions] asks for its first or for every
 * one. However many revisions a page has, no more than one of them is held at a time.
 *
 * **Memory** is bounded by the workers, not the dump: [scan] and [flow] hold a bzip2 decoder for each thread
 * decoding, a few megabytes each, two decoded blocks of about a megabyte for each such thread, and a few
 * pages for each worker. The decoded blocks' arrays are used again from one block to the next. On the JVM, a
 * fast read still lets the collector grow the heap towards its maximum, a quarter of the machine's memory by
 * default, because it can; `-Xmx256m` keeps a read of a large dump on eight workers under 400 MB with no loss
 * of speed.
 *
 * **Untrusted input.** A DTD is refused and nothing but XML's own five entities and character references is
 * expanded, so a dump can neither read other files nor blow up in size. A dump that says it is in anything
 * but UTF-8 is refused, and so is a page past 256 MiB before the end of its first revision. That limit is per
 * page: [scan] and [flow] hold a few pages for each worker at once, so a crafted dump of many pages near the
 * limit can still need gigabytes. Read a dump you do not trust with few workers. MediaWiki writes no CDATA
 * sections; a dump from elsewhere with `</page>` inside one is not read correctly.
 */
public expect object XmlDump {

    /**
     * The pages of a dump file in [namespaces], or every page when it is empty.
     *
     * The file is opened when the sequence is first read, not when this is called, and closed when it is read
     * to the end. A sequence abandoned midway leaves it open until it is collected; [scan] and [flow] do not.
     * [revisions] says which revisions of each page to read.
     */
    public fun pages(
        path: Path,
        namespaces: Set<Int> = emptySet(),
        revisions: DumpRevisions = DumpRevisions.LATEST,
    ): Sequence<DumpPage>

    /**
     * The pages of a dump read from [source], compressed as [compression] says, in [namespaces] or every page
     * when it is empty, reading the revisions [revisions] names. [source] is closed when the sequence ends.
     */
    public fun pages(
        source: Source,
        namespaces: Set<Int> = emptySet(),
        compression: Compression = Compression.NONE,
        revisions: DumpRevisions = DumpRevisions.LATEST,
    ): Sequence<DumpPage>

    /**
     * Hands every page of a dump in [namespaces] to [block], on [workers] coroutines at once.
     *
     * The fastest way through a dump, when the order does not matter. Pages are handed out in no particular
     * order. The file is closed when the scan ends, however it ends, and the first exception from [block]
     * ends it.
     *
     * @param path the dump.
     * @param namespaces the namespaces wanted, or every one when it is empty.
     * @param workers how many coroutines to run; one per processor by default. Decompression takes no more
     *   threads than there are processors, however many this asks for.
     * @param revisions which revisions of each page to read.
     * @param block what to do with each page.
     */
    public suspend fun scan(
        path: Path,
        namespaces: Set<Int> = emptySet(),
        workers: Int = availableWorkers(),
        revisions: DumpRevisions = DumpRevisions.LATEST,
        block: suspend (DumpPage) -> Unit,
    )

    /**
     * The pages of a dump in [namespaces], in the dump's order, decoded on [workers] coroutines ahead of what
     * has been collected.
     *
     * @param path the dump.
     * @param namespaces the namespaces wanted, or every one when it is empty.
     * @param workers how many coroutines to run; one per processor by default. Decompression takes no more
     *   threads than there are processors, however many this asks for.
     * @param revisions which revisions of each page to read.
     */
    public fun flow(
        path: Path,
        namespaces: Set<Int> = emptySet(),
        workers: Int = availableWorkers(),
        revisions: DumpRevisions = DumpRevisions.LATEST,
    ): Flow<DumpPage>

    /**
     * What the dump at [path] says about its wiki, or `null` if it says nothing before its first page. Reads
     * the start of the file and no more: the first stream of a multistream dump, which holds nothing else.
     *
     * @throws com.fenakhay.kwikibot.client.model.dump.DumpFormatException if the dump ends first or is not
     *   one kwikibot reads, as [pages] would.
     */
    public fun siteInfo(path: Path): DumpSiteInfo?

    /**
     * What the dump read from [source], compressed as [compression] says, says about its wiki, or `null` if
     * it says nothing before its first page. [source] is closed.
     */
    public fun siteInfo(source: Source, compression: Compression = Compression.NONE): DumpSiteInfo?

    /**
     * The pages of a multistream dump whose title is in [titles] or whose id is in [pageIds], read through
     * the dump's index without reading the rest of the dump.
     *
     * Wikimedia publishes such a dump as `…-pages-articles-multistream.xml.bz2`, with its index beside it as
     * `…-multistream-index.txt.bz2`. The index is read once, from end to end, and only the streams holding a
     * page asked for are read from the dump. On a large wiki the index is the slow part, which [flow] reads
     * on every core.
     *
     * Pages come in the dump's order, not the order asked for, and each once. A title or id the dump does not
     * hold is left out, so compare the pages with what was asked for to find which are missing. Titles are
     * written as the wiki writes them before they are looked up, with the namespaces the dump's siteinfo
     * names: `talk:a_b` finds `Talk:A b` on a wiki that capitalises first letters.
     *
     * @param dump the multistream dump.
     * @param index its index: `.bz2`, or plain text.
     * @param titles the titles of the pages wanted.
     * @param pageIds the ids of the pages wanted.
     * @throws com.fenakhay.kwikibot.client.model.dump.DumpFormatException if the index is not one, or names a
     *   stream the dump cannot hold, or a stream is damaged.
     */
    public fun pages(
        dump: Path,
        index: Path,
        titles: Collection<String> = emptyList(),
        pageIds: Collection<Long> = emptyList(),
    ): Sequence<DumpPage>

    /**
     * The pages of a multistream dump whose title is in [titles] or whose id is in [pageIds], as [pages]
     * gives them, with the index decoded on [workers] coroutines and the streams wanted decoded as many at
     * once.
     *
     * @param dump the multistream dump.
     * @param index its index: `.bz2`, or plain text.
     * @param titles the titles of the pages wanted.
     * @param pageIds the ids of the pages wanted.
     * @param workers how many coroutines to run; one per processor by default.
     */
    public fun flow(
        dump: Path,
        index: Path,
        titles: Collection<String> = emptyList(),
        pageIds: Collection<Long> = emptyList(),
        workers: Int = availableWorkers(),
    ): Flow<DumpPage>
}

/** How many threads there are to work on: the processors here, or one on JavaScript. */
public expect fun availableWorkers(): Int

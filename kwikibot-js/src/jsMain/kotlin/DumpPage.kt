import com.fenakhay.kwikibot.bindings.dumps.compressionNamed
import com.fenakhay.kwikibot.bindings.dumps.dumpFlowByIndex
import com.fenakhay.kwikibot.bindings.dumps.dumpFlowWithDefaults
import com.fenakhay.kwikibot.bindings.dumps.dumpPagesWithDefaults
import com.fenakhay.kwikibot.bindings.dumps.revisionsNamed
import com.fenakhay.kwikibot.bindings.dumps.scanDumpWithDefaults
import com.fenakhay.kwikibot.client.model.DumpPage as ClientDumpPage
import com.fenakhay.kwikibot.client.model.availableWorkers
import kotlin.js.Date
import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.io.Buffer
import kotlinx.io.files.Path
import kotlinx.io.write
import org.khronos.webgl.Uint8Array

/** One page of an XML dump, with one of its revisions: the latest, unless a read asked for another. */
@JsExport
public class DumpPage internal constructor(private val page: ClientDumpPage) {

    /** The full title, with its namespace prefix. */
    public val title: String
        get() = page.title

    /** The namespace number. */
    public val namespace: Int
        get() = page.namespace

    /** The wiki's id for the page. */
    public val pageId: Double
        get() = page.pageId.toDouble()

    /** The revision this text came from. */
    public val revisionId: Double
        get() = page.revisionId.toDouble()

    /** The wikitext, as of that revision. */
    public val text: String
        get() = page.text

    /** When the revision was made, if the dump says. */
    public val timestamp: Date?
        get() = page.timestamp?.let { Date(it.toEpochMilliseconds().toDouble()) }

    /** Who made it, absent where the dump withheld it. */
    public val contributor: String?
        get() = page.contributor

    /** The edit summary. */
    public val comment: String?
        get() = page.comment

    /** Whether the page is a redirect. */
    public val isRedirect: Boolean
        get() = page.isRedirect

    /** The page a redirect points to, or `null` for a page that is not one. */
    public val redirectTarget: String?
        get() = page.redirectTarget

    /** The revision's content model, such as `wikitext`, if the dump says. */
    public val model: String?
        get() = page.model

    /** The serialisation of its content, such as `text/x-wiki`, if the dump says. */
    public val format: String?
        get() = page.format

    /** Whether the edit was marked minor. */
    public val isMinor: Boolean
        get() = page.isMinor

    /** The revision this one was made on, or `null` for a page's first revision. */
    public val parentId: Double?
        get() = page.parentId?.toDouble()

    /** The base-36 SHA-1 of the content, as the dump gives it. */
    public val sha1: String?
        get() = page.sha1

    /** The contributor's user id, or `null` for an IP edit or a hidden contributor. */
    public val contributorId: Double?
        get() = page.contributorId?.toDouble()

    /** Whether the text has been deleted or suppressed, in which case [text] is empty. */
    public val isTextDeleted: Boolean
        get() = page.isTextDeleted

    /** Whether the edit summary has been deleted or suppressed. */
    public val isCommentDeleted: Boolean
        get() = page.isCommentDeleted

    /** Whether the contributor has been hidden. */
    public val isContributorDeleted: Boolean
        get() = page.isContributorDeleted

    /** Whether this page is in one of [namespaces]. Every namespace matches an empty array. */
    public fun inNamespaces(namespaces: Array<Int>): Boolean = page.inNamespaces(namespaces.toSet())
}

/** How many threads `dumpPages` and `scanDump` decode on unless told. */
@JsExport public fun availableDumpWorkers(): Int = availableWorkers()

/**
 * The pages of the dump file at [path], in the dump's order, as an async iterable. Plain XML, `.gz` or
 * `.bz2`, going by the name. Node only.
 *
 * bzip2 is decoded on worker threads, one per processor or [workers] if that is fewer, so reading a dump
 * leaves the event loop free. Stopping the loop early, with `break`, stops the reading and the threads. A
 * damaged dump rejects the walk after every whole page before the damage.
 *
 * @param path the dump.
 * @param namespaces the namespaces wanted, or every one when `null`.
 * @param workers how many threads to work on, of which decoding takes at most one per processor.
 * @param revisions `"latest"`, `"first"` or `"all"`: which revisions of each page to read. A history dump
 *   holds many; every other dump holds one, which each choice reads alike.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun dumpPages(
    path: String,
    namespaces: Array<Int>? = null,
    workers: Int? = null,
    revisions: DumpRevisions? = null,
): AsyncIterable<DumpPage> =
    dumpFlowWithDefaults(
            Path(path),
            namespaces?.asList(),
            workers,
            revisionsNamed(revisions?.unsafeCast<String>()),
        )
        .toAsyncIterable(GlobalScope, ::DumpPage)

/**
 * The pages of a dump already in memory, which is the way to read one in a browser: on one thread, and only
 * for a dump small enough to hold.
 *
 * @param bytes the dump.
 * @param compression `"none"`, `"gzip"` or `"bzip2"`.
 * @param namespaces the namespaces wanted, or every one when `null`.
 * @param revisions `"latest"`, `"first"` or `"all"`: which revisions of each page to read.
 */
@JsExport
public fun dumpPagesOf(
    bytes: Uint8Array,
    compression: DumpCompression = "none".unsafeCast<DumpCompression>(),
    namespaces: Array<Int>? = null,
    revisions: DumpRevisions? = null,
): Array<DumpPage> {
    val source = Buffer().apply { write(asByteArray(bytes)) }
    return dumpPagesWithDefaults(
            source,
            compressionNamed(compression.unsafeCast<String>()),
            namespaces?.asList(),
            revisionsNamed(revisions?.unsafeCast<String>()),
        )
        .map(::DumpPage)
        .toList()
        .toTypedArray()
}

/**
 * Calls [block] with every page of the dump file at [path], which may return a promise. The fastest way
 * through a dump when the order does not matter, as pages come in no particular order. Rejects with the first
 * failure. Node only.
 *
 * @param path the dump.
 * @param block what to do with each page.
 * @param namespaces the namespaces wanted, or every one when `null`.
 * @param workers how many threads to work on, of which decoding takes at most one per processor.
 * @param revisions `"latest"`, `"first"` or `"all"`: which revisions of each page to read.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun scanDump(
    path: String,
    block: (page: DumpPage) -> Awaitable<Ignored>,
    namespaces: Array<Int>? = null,
    workers: Int? = null,
    revisions: DumpRevisions? = null,
): Promise<Unit> = GlobalScope.promiseVoid {
    scanDumpWithDefaults(
        Path(path),
        namespaces?.asList(),
        workers,
        revisionsNamed(revisions?.unsafeCast<String>()),
    ) { page ->
        val _ = settledCall { block(DumpPage(page)) }
    }
}

/**
 * The pages of the multistream dump at [dump] whose title is in [titles], found through its index at [index]
 * without reading the rest of the dump, as an async iterable. Pages come in the dump's order, each once, and
 * a title the dump does not hold is left out. Titles are written as the wiki writes them before they are
 * looked up. Node only.
 *
 * @param dump the multistream dump, `…-pages-articles-multistream.xml.bz2`.
 * @param index its index, `…-multistream-index.txt.bz2` or plain text.
 * @param titles the titles of the pages wanted.
 * @param workers how many threads to decode the index and the streams on.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun dumpPagesByTitle(
    dump: String,
    index: String,
    titles: Array<String>,
    workers: Int? = null,
): AsyncIterable<DumpPage> =
    dumpFlowByIndex(Path(dump), Path(index), titles = titles.toList(), workers = workers)
        .toAsyncIterable(GlobalScope, ::DumpPage)

/**
 * The pages of the multistream dump at [dump] whose id is in [pageIds], found through its index at [index],
 * as [dumpPagesByTitle] finds them by title. Node only.
 *
 * @param dump the multistream dump.
 * @param index its index, `.bz2` or plain text.
 * @param pageIds the ids of the pages wanted.
 * @param workers how many threads to decode the index and the streams on.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun dumpPagesById(
    dump: String,
    index: String,
    pageIds: Array<Double>,
    workers: Int? = null,
): AsyncIterable<DumpPage> =
    dumpFlowByIndex(Path(dump), Path(index), pageIds = pageIds.map { it.toLong() }, workers = workers)
        .toAsyncIterable(GlobalScope, ::DumpPage)

@Suppress("UNUSED_PARAMETER")
internal fun asByteArray(bytes: Uint8Array): ByteArray =
    js("new Int8Array(bytes.buffer, bytes.byteOffset, bytes.length)").unsafeCast<ByteArray>()

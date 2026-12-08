import com.fenakhay.kwikibot.bindings.dumps.compressionNamed
import com.fenakhay.kwikibot.bindings.dumps.dumpNamespacesOf
import com.fenakhay.kwikibot.bindings.dumps.revisionsNamed
import com.fenakhay.kwikibot.bindings.dumps.workersOf
import com.fenakhay.kwikibot.client.model.Compression
import com.fenakhay.kwikibot.client.model.XmlDump
import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.w3c.dom.Worker
import org.w3c.files.Blob

/**
 * What a Web Worker running `kwikibot/worker.mjs` is to kwikibot: a browser's `Worker` is one. Declared here
 * so that code type-checked without the DOM's types can still name it.
 */
@JsExport
public external interface KwikibotWorker {
    /** Sends [message] to the worker, moving the buffers in [transfer]. */
    public fun postMessage(message: Any?, transfer: Array<Any?>)

    /** Calls [listener] with each event of [type] the worker sends. */
    public fun addEventListener(type: String, listener: (event: dynamic) -> Unit)

    /** Stops the worker. */
    public fun terminate()
}

/** How a dump held in a `Blob` is read. Every field may be left out. */
@JsExport
public external interface DumpBlobOptions {
    /** `"none"`, `"gzip"` or `"bzip2"`; by default, what a `File`'s name ends in, or none. */
    public val compression: DumpCompression?

    /** The namespaces wanted, or every one when absent. */
    public val namespaces: Array<Int>?

    /** `"latest"`, `"first"` or `"all"`: which revisions of each page to read. */
    public val revisions: DumpRevisions?

    /** How many Web Workers to decode bzip2 on, when [createWorker] is given; one per core by default. */
    public val workers: Int?

    /**
     * Starts a Web Worker running `kwikibot/worker.mjs`, such as `() => new Worker(new
     * URL("kwikibot/worker.mjs", import.meta.url))` with webpack 5, or the `?worker` import with Vite. bzip2
     * is decoded on several, and gzip on one. Without it, both are decoded on the main thread, a little at a
     * time.
     */
    public val createWorker: (() -> KwikibotWorker)?
}

/**
 * The pages of a dump held in a `Blob`, such as a `File` from a file input, in the dump's order, as an async
 * iterable. The dump is read a slice at a time, so a browser can read one of any size.
 *
 * @param blob the dump.
 * @param options how to read it.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun dumpPagesOfBlob(blob: Blob, options: DumpBlobOptions? = null): AsyncIterable<DumpPage> =
    XmlDump.flow(
            blob,
            blobCompression(blob, options?.compression),
            dumpNamespacesOf(options?.namespaces?.asList()),
            revisionsNamed(options?.revisions?.unsafeCast<String>()),
            workersOf(options?.workers),
            options?.createWorker?.let { create -> { create().unsafeCast<Worker>() } },
        )
        .toAsyncIterable(GlobalScope, ::DumpPage)

/**
 * What a dump held in a `Blob` says about its wiki, or `null` if it says nothing before its first page. Reads
 * as little of the `Blob` as that takes.
 *
 * @param blob the dump.
 * @param compression `"none"`, `"gzip"` or `"bzip2"`; by default, what a `File`'s name ends in.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun dumpSiteInfoOfBlob(blob: Blob, compression: DumpCompression? = null): Promise<DumpSiteInfo?> =
    GlobalScope.promise {
        XmlDump.siteInfo(blob, blobCompression(blob, compression))?.let(::DumpSiteInfo)
    }

/**
 * The pages of a multistream dump held in a `Blob` whose title is in [titles], found through its index, held
 * in another, as [dumpPagesByTitle] finds them in files.
 *
 * @param dump the multistream dump.
 * @param index its index, `.bz2` or plain text, going by a `File`'s name.
 * @param titles the titles of the pages wanted.
 * @param options how many Web Workers to decode the index on, and how to start them.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public fun dumpPagesOfBlobByTitle(
    dump: Blob,
    index: Blob,
    titles: Array<String>,
    options: DumpBlobOptions? = null,
): AsyncIterable<DumpPage> =
    XmlDump.flow(
            dump,
            index,
            indexCompression = blobCompression(index, options?.compression, Compression.BZIP2),
            titles = titles.toList(),
            workers = workersOf(options?.workers),
            createWorker = options?.createWorker?.let { create -> { create().unsafeCast<Worker>() } },
        )
        .toAsyncIterable(GlobalScope, ::DumpPage)

private fun blobCompression(
    blob: Blob,
    given: DumpCompression?,
    otherwise: Compression = Compression.NONE,
): Compression {
    if (given != null) return compressionNamed(given.unsafeCast<String>())
    val name = blob.asDynamic().name as? String ?: return otherwise
    return when {
        name.endsWith(".bz2", ignoreCase = true) -> Compression.BZIP2
        name.endsWith(".gz", ignoreCase = true) -> Compression.GZIP
        name.endsWith(".xml", ignoreCase = true) || name.endsWith(".txt", ignoreCase = true) ->
            Compression.NONE
        else -> otherwise
    }
}

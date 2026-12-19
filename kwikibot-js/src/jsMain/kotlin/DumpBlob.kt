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

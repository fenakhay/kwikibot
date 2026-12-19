import com.fenakhay.kwikibot.bindings.client.duplicatesOfWithDefaults
import com.fenakhay.kwikibot.bindings.client.fileInfoWithDefaults
import com.fenakhay.kwikibot.bindings.client.fileRef
import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.bindings.client.uploadFromUrlWithDefaults
import com.fenakhay.kwikibot.bindings.client.uploadWithDefaults
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.client.service.FileService as ClientFileService
import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise
import kotlinx.io.files.Path

/**
 * Files, reached as `wiki.files`. A file's title needs no `File:` prefix.
 *
 * `download` and `upload` read and write the filesystem, so they work in Node only, and in a browser reject
 * saying so.
 */
@JsExport
public class FileService
internal constructor(private val wiki: ClientWiki, private val scope: CoroutineScope) {

    /** How many bytes of a file go in one request unless told otherwise. */
    public val defaultChunk: Int
        get() = ClientFileService.DEFAULT_CHUNK

    /** How many duplicates `duplicatesOf` reports unless told otherwise. */
    public val duplicateLimit: Int
        get() = ClientFileService.DUPLICATE_LIMIT

    /**
     * The upload history of each of [files] the wiki has, newest version first, [versions] of each: one, the
     * current file, unless given.
     */
    public fun info(files: Array<String>, versions: Int? = null): Promise<Array<FileVersions>> =
        scope.promise {
            wiki
                .fileInfoWithDefaults(files.asList(), versions)
                .map { [ref, found] -> FileVersions(wiki.titleOf(ref), found) }
                .toTypedArray()
        }

    /** The current version of [file], or `null` when there is no such file. */
    public fun latest(file: String): Promise<FileInfo?> = scope.promise {
        wiki.files.latest(file(file))?.let(::FileInfo)
    }

    /** The titles of the pages that use [file], the first [limit] when given. */
    public fun usage(file: String, limit: Int? = null): AsyncIterable<String> = listing {
        wiki.files.usage(file(file), limit)
    }
        .toAsyncIterable(scope, wiki::titleOf)

    /** Where [file] is used on other wikis, the first [limit] when given. Needs GlobalUsage. */
    public fun globalUsage(file: String, limit: Int? = null): AsyncIterable<GlobalUsage> = listing {
        wiki.files.globalUsage(file(file), limit)
    }
        .toAsyncIterable(scope, ::GlobalUsage)

    /**
     * The titles of the files with the content hash [sha1], at most [limit], `duplicateLimit` unless given.
     */
    public fun duplicatesOf(sha1: String, limit: Int? = null): Promise<Array<String>> = scope.promise {
        wiki.duplicatesOfWithDefaults(sha1, limit).map(wiki::titleOf).toTypedArray()
    }

    /** The titles of the files that have been deleted, in title order. Needs the `deletedhistory` right. */
    public fun deletedFiles(options: DeletedFilesOptions? = null): AsyncIterable<String> = listing {
        wiki.files.deletedFiles(options?.from, options?.to, options?.prefix, options?.limit)
    }
        .toAsyncIterable(scope, wiki::titleOf)

    /** Where this wiki's files come from. */
    public fun repositories(): Promise<Array<FileRepository>> = scope.promise {
        wiki.files.repositories().map(::FileRepository).toTypedArray()
    }

    /**
     * Downloads [file] to [destination], a file to write or a directory to write into under the file's own
     * name, answering with where it went. Streamed, not held in memory. Node only.
     */
    public fun download(file: String, destination: String): Promise<String> = scope.promise {
        requireFileSystem("download")
        wiki.files.download(file(file), Path(destination)).toString()
    }

    /**
     * Uploads the file at [path] under the title [to], in chunks when it is large, and says how the wiki
     * answered: warnings and refusals are results. Node only.
     */
    public fun upload(path: String, to: String, options: UploadOptions? = null): Promise<UploadResult> =
        scope.promise {
            requireFileSystem("upload")
            val outcome =
                wiki.uploadWithDefaults(
                    Path(path),
                    to,
                    options?.comment,
                    options?.text,
                    options?.ignoreWarnings,
                    options?.chunkSize,
                )
            UploadResult(outcome, wiki)
        }

    /**
     * Uploads under the title [to] the file the wiki fetches itself from [url], waiting up to ten minutes for
     * it to, and says how the wiki answered, as `upload` does. Rejects when the wiki takes no uploads from a
     * URL, `"copyuploaddisabled"`, or not from that host, `"copyuploadbaddomain"`, or not that URL,
     * `"copyuploadbadurl"`, and when the account lacks the `upload_by_url` right. Works in a browser too,
     * since no file passes through it.
     */
    public fun uploadFromUrl(
        url: String,
        to: String,
        options: UrlUploadOptions? = null,
    ): Promise<UploadResult> = scope.promise {
        val outcome =
            wiki.uploadFromUrlWithDefaults(url, to, options?.comment, options?.text, options?.ignoreWarnings)
        UploadResult(outcome, wiki)
    }

    /**
     * Publishes a stashed upload under the title [to], acknowledging the warnings it produced, from the
     * `fileKey` of a `"warned"` result. Costs no second transfer.
     */
    public fun publishStashed(
        fileKey: String,
        to: String,
        comment: String = "",
        text: String? = null,
    ): Promise<UploadResult> = scope.promise {
        UploadResult(wiki.files.publishStashed(fileKey, file(to), comment, text), wiki)
    }

    private fun file(title: String): PageRef = wiki.fileRef(title)
}

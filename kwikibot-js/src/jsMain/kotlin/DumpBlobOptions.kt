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

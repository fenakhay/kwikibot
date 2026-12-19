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

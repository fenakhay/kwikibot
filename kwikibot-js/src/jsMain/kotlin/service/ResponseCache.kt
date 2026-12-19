/**
 * Remembers responses so a repeated read does not repeat the request. `DiskCache` is one; any object with
 * these two functions is another. Each may return a promise.
 */
@JsExport
public external interface ResponseCache {
    /** The stored response for the request with [params], or `null` when there is none. */
    public fun get(params: Record<String, String>): Awaitable<Record<String, JsonValue>?>

    /** Stores [response] for the request with [params]. */
    public fun put(params: Record<String, String>, response: Record<String, JsonValue>): Awaitable<Ignored>
}

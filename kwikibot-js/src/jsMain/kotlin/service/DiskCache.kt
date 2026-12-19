import com.fenakhay.kwikibot.net.cache.DiskCache as ClientDiskCache
import com.fenakhay.kwikibot.net.transport.ApiRequest
import kotlin.js.Promise
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.promise
import kotlinx.io.files.Path

/**
 * A response cache on disk, one file per request, under the directory [root], for developing a bot rather
 * than running one. An entry older than [ttl] milliseconds, 12 hours unless given, is ignored and deleted.
 * Writes and anything carrying a credential are never stored.
 *
 * Works in Node only: in a browser, which has no filesystem, making one throws.
 */
@JsExport
public class DiskCache(
    /** The directory the entries go under. */
    public val root: String,
    ttl: Double? = null,
) {
    init {
        requireFileSystem("a disk cache")
    }

    internal val cache: ClientDiskCache =
        ClientDiskCache(Path(root), ttl?.milliseconds ?: ClientDiskCache.DEFAULT_TTL)

    /** The stored response for the request with [params], or `null` when there is none or it has expired. */
    public fun get(params: Record<String, String>): Promise<Record<String, JsonValue>?> = cacheScope.promise {
        cache.get(ApiRequest(params.toMap()))?.let(::plainOf)
    }

    /** Stores [response] for the request with [params], unless it is one that is never stored. */
    public fun put(params: Record<String, String>, response: Record<String, JsonValue>): Promise<Unit> =
        cacheScope.promiseVoid {
            cache.put(ApiRequest(params.toMap()), jsonObjectOf(response))
        }

    /** Removes every entry. */
    public fun clear() {
        cache.clear()
    }
}

private val cacheScope = CoroutineScope(SupervisorJob())

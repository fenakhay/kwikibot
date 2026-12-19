import com.fenakhay.kwikibot.client.model.EventStreams as ClientEventStreams
import com.fenakhay.kwikibot.client.model.WikiEvent as ClientWikiEvent
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow

/**
 * The live feed of changes across Wikimedia's wikis, over server-sent events.
 *
 * A walk of one of these does not end on its own: leave it with `break` or `return` to stop it. The server
 * closes every connection after about fifteen minutes, so the walk reconnects from the last event it read,
 * and an event around a reconnect can arrive twice. A connection that keeps failing rejects the walk once the
 * retries are spent, and a refusal does at once.
 *
 * Node reads the stream as it arrives. In a browser this goes through `fetch`, and what the stream's server
 * allows a page's origin decides whether it can be read.
 */
@JsExport
public class EventStreams
internal constructor(private val streams: ClientEventStreams, private val http: HttpClient) {

    private val scope = CoroutineScope(SupervisorJob())

    /**
     * Recent changes, as they happen. [since] is where to resume from: a previous event's `offset`, or an ISO
     * 8601 timestamp. Without it, from now.
     */
    public fun recentChanges(since: String? = null): AsyncIterable<WikiEvent> =
        walk(streams.recentChanges(since))

    /** Page creations, as they happen, from [since] as `recentChanges` reads it. */
    public fun pageCreations(since: String? = null): AsyncIterable<WikiEvent> =
        walk(streams.pageCreations(since))

    /** The events of the stream called [stream], from [since] as `recentChanges` reads it. */
    public fun events(stream: String, since: String? = null): AsyncIterable<WikiEvent> =
        walk(streams.events(stream, since))

    /** Ends every walk, which finishes as a loop does rather than rejecting, and releases the connections. */
    public fun close() {
        scope.cancel()
        http.close()
    }

    private fun walk(events: Flow<ClientWikiEvent>): AsyncIterable<WikiEvent> =
        events.toAsyncIterableEndingWith(scope, ::WikiEvent)
}

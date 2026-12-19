import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.testkit.MockTransport as ClientMockTransport

/**
 * A transport that answers from [handler] instead of a wiki, for what `wiki.call`, `wiki.callPaged`,
 * `wiki.tokens` and `wiki.paramInfo` send on a fake wiki. [handler] sees each request's parameters and
 * answers as a wiki would, in plain JSON or a promise of it. Throwing from it fails the call.
 */
@JsExport
public class MockTransport(
    handler: (params: Record<String, String>) -> Awaitable<Record<String, JsonValue>>,
    /** Where it claims to point; `test.example.org` unless given. */
    endpoint: Endpoint? = null,
) {
    internal val transport: ClientMockTransport =
        ClientMockTransport(endpoint?.endpoint ?: ApiEndpoint("test.example.org")) { request ->
            jsonObjectOf(settledCall { handler(request.params.toRecord { it }) })
        }

    /** Every request it was asked to send, in order. */
    public val requests: Array<MockRequest>
        get() = transport.requests.map(::MockRequest).toTypedArray()
}

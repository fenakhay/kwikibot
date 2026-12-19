import com.fenakhay.kwikibot.net.transport.ApiRequest

/** A request a `MockTransport` was asked to send. */
@JsExport
public class MockRequest internal constructor(private val request: ApiRequest) {

    /** Its parameters. */
    public val params: Record<String, String>
        get() = request.params.toRecord { it }

    /** The `action` it names. */
    public val action: String
        get() = request.action

    /** Whether it is a write. */
    public val isWrite: Boolean
        get() = request.isWrite

    /** Whether its answer may be served from a cache. */
    public val cacheable: Boolean
        get() = request.cacheable
}

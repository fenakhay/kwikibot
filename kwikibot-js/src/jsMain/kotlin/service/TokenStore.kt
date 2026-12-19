import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.auth.TokenStore as ClientTokenStore
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/**
 * The tokens writes need, reached as `wiki.tokens`: fetched on first use and kept. [type] is one of the
 * wiki's token types, `"csrf"`, what an ordinary write needs, unless given.
 */
@JsExport
public class TokenStore
internal constructor(private val tokens: ClientTokenStore, private val scope: CoroutineScope) {

    /** The token every ordinary write needs. */
    public val csrf: String
        get() = ClientTokenStore.CSRF

    /** The token needed to start a login. */
    public val login: String
        get() = ClientTokenStore.LOGIN

    /** The token needed to patrol a revision. */
    public val patrol: String
        get() = ClientTokenStore.PATROL

    /** The token needed to roll a page back. */
    public val rollback: String
        get() = ClientTokenStore.ROLLBACK

    /** The token for changing group membership. */
    public val userRights: String
        get() = ClientTokenStore.USER_RIGHTS

    /** The token needed to add or remove watchlist entries. */
    public val watch: String
        get() = ClientTokenStore.WATCH

    /** The token of [type]. Rejects in an anonymous session, which has no real one. */
    public fun token(type: String? = null): Promise<String> = scope.promise {
        tokens.token(type ?: ClientTokenStore.CSRF)
    }

    /** Drops the kept token of [type], so that the next use fetches a new one. */
    public fun invalidate(type: String? = null): Promise<Unit> = scope.promiseVoid {
        tokens.invalidate(type ?: ClientTokenStore.CSRF)
    }

    /** Drops every kept token. */
    public fun clear(): Promise<Unit> = scope.promiseVoid { tokens.clear() }

    /**
     * Calls [block] with a token and answers with what it returns, which may be a promise. When that is a
     * response saying the wiki rejected the token, as `wiki.call` gives one, [block] is called once more with
     * a fresh token; a second such answer rejects.
     */
    public fun <T> withFreshToken(block: (token: String) -> Awaitable<T>, type: String? = null): Promise<T> {
        val kind = type ?: ClientTokenStore.CSRF
        return scope.promise {
            tokens.withFreshToken(kind) { token ->
                val answer = settled { block(token) }
                if (saysBadToken(answer)) throw WikiError.Auth.BadToken(kind)
                answer
            }
        }
    }

    private fun saysBadToken(answer: Any?): Boolean {
        val response: dynamic = answer
        if (js("typeof response") != "object" || response == null) return false
        val error: dynamic = response.error
        return js("typeof error") == "object" && error != null && error.code == BAD_TOKEN
    }

    private companion object {
        const val BAD_TOKEN = "badtoken"
    }
}

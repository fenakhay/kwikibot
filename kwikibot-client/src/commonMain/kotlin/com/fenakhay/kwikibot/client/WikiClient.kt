package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.client.internal.ApiWiki
import com.fenakhay.kwikibot.client.internal.SessionTransport
import com.fenakhay.kwikibot.client.internal.wire.MediaWikiBehaviour
import com.fenakhay.kwikibot.client.internal.wire.Registry
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.auth.LoginManager
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.cache.ResponseCache
import com.fenakhay.kwikibot.net.cache.scopedTo
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.net.transport.TransportListener
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import com.fenakhay.kwikibot.protocol.SiteInfo
import com.fenakhay.kwikibot.protocol.throwOnError
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.client.WikiClient")

/**
 * Opens connections to wikis.
 *
 * One client owns the HTTP stack; each [wiki] call establishes a session, so opening a wiki is a suspending
 * operation rather than a constructor — it logs in and fetches the site's namespaces before handing back
 * something usable.
 *
 * The client owns its [HttpClient] unless one was supplied, and [close] shuts it down.
 */
public class WikiClient(
    private val config: WikiConfig,
    private val credentials: Credentials = Credentials.Anonymous,
    engine: HttpClientEngine? = null,
    httpClient: HttpClient? = null,
) : AutoCloseable {

    private val ownsClient = httpClient == null

    private val http: HttpClient =
        httpClient ?: WikiHttpClient.create(config.http, credentials = credentials, engine = engine)

    /** Opens the wiki of a family, such as `en` + [Family.WIKTIONARY]. */
    public suspend fun wiki(code: LangCode, family: Family): Wiki = wiki(family.endpoint(code))

    /**
     * Opens the wiki served at [endpoint].
     *
     * Everything after logging in goes through the session, so a session the wiki drops is restored instead
     * of carried on anonymously. Logging in and fetching tokens go around it.
     *
     * The response cache is kept apart by the account the wiki says it logged in, and by that account's
     * rights, not only by [credentials]: a client given an [HttpClient] that already carries a session is
     * told apart from another, and an account whose rights change starts afresh rather than being served what
     * it could read before.
     */
    public suspend fun wiki(endpoint: ApiEndpoint): Wiki {
        val listeners = TransportListener.of(config.onWarning, config.listener)
        fun transport(cache: ResponseCache) =
            KtorTransport(
                client = http,
                endpoint = endpoint,
                userAgent = config.userAgent,
                throttle = config.throttle,
                retry = config.retry,
                maxlag = config.maxlag,
                cache = cache,
                listener = listeners,
            )

        val direct = transport(ResponseCache.NONE)
        val tokens = TokenStore(direct)
        val login = LoginManager(direct, credentials, tokens)
        val identity = login.login()
        val transport = transport(config.cache.scopedTo(credentials).scopedTo(scopeOf(identity)))
        val info = fetchSiteInfo(transport)

        val session =
            SessionTransport(
                transport,
                login,
                identity,
                relogins = config.relogins,
                onRelogin = { restored ->
                    log.info {
                        "logged back in to ${endpoint.server} as ${restored.name}: the session was lost"
                    }
                    listeners.onRelogin(restored)
                },
            )

        val oldest = MediaWikiBehaviour.OLDEST_SUPPORTED
        if (!info.hasVersion(oldest)) {
            log.warn {
                "${displayable(info.server)} runs MediaWiki ${displayable(info.version)}, older than the " +
                    "$oldest this library is " +
                    "tested against. Most of the API will work; report what does not."
            }
        }

        return ApiWiki(
            info,
            identity,
            session,
            tokens,
            http,
            endpoint,
            config.userAgent,
            listeners,
            config.throttle,
            config.retry,
            config.maxlag,
        )
    }

    /**
     * What tells [identity]'s cached answers apart: its id and name, and a digest of its rights. An anonymous
     * session is one scope whatever address the wiki sees it from.
     */
    private fun scopeOf(identity: Identity): String {
        if (identity.isAnonymous) return "anonymous"
        val rights = identity.rights.sorted().joinToString(",")
        val digest = rights.hashCode().toUInt()
        return "${identity.id}:${identity.name}:" + digest.toString(HEX)
    }

    private suspend fun fetchSiteInfo(transport: MediaWikiTransport): SiteInfo =
        SiteInfo.decode(
            transport
                .call(ApiRequest.of("query", "meta" to "siteinfo", "siprop" to Registry.SITE_INFO.joined))
                .throwOnError()
        )

    override fun close() {
        if (ownsClient) http.close()
    }
}

private const val HEX = 16

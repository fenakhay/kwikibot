package com.fenakhay.kwikibot.net.cache

import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.transport.ApiRequest
import kotlinx.serialization.json.JsonObject
import org.kotlincrypto.hash.sha2.SHA256

/**
 * Remembers responses so a repeated read does not repeat the request.
 *
 * This is for developing a bot, not for running one: the second run of a script that reads three thousand
 * pages should not cost the wiki three thousand requests to fix a typo in the summary. Nothing that changes a
 * wiki is ever cached, and neither is anything carrying a credential.
 */
public interface ResponseCache {

    /** The stored response for [request], or `null` if there is none or it has expired. */
    public suspend fun get(request: ApiRequest): JsonObject?

    /** Stores [response] for [request]. */
    public suspend fun put(request: ApiRequest, response: JsonObject)

    /** The cache to use when caching is not wanted. */
    public companion object {
        /** A cache that stores nothing, which is the default. */
        public val NONE: ResponseCache =
            object : ResponseCache {
                override suspend fun get(request: ApiRequest): JsonObject? = null

                override suspend fun put(request: ApiRequest, response: JsonObject): Unit = Unit
            }

        /**
         * Whether a request may be cached at all.
         *
         * Writes never are: replaying a stored `action=edit` response would report a save that did not
         * happen. Neither is anything carrying a token or a password, which would put a credential on disk,
         * nor a token request, whose whole purpose is to be fresh, wherever `tokens` is among the `meta`
         * modules asked for, nor a read its caller marked as needing the wiki's current answer.
         */
        public fun isCacheable(request: ApiRequest): Boolean =
            when {
                !request.cacheable -> false
                request.isWrite -> false
                request.requiresPost -> false
                request.params["meta"].orEmpty().split('|').any { it.trim() == "tokens" } -> false
                request.action in UNCACHEABLE_ACTIONS -> false
                else -> true
            }

        private val UNCACHEABLE_ACTIONS =
            setOf("login", "logout", "clientlogin", "createaccount", "centralauthtoken")
    }
}

/**
 * This cache, keeping what it holds for [scope] apart from everything else in it.
 *
 * The same request means something else on another wiki or to another account, and a cache on disk outlives
 * and is shared between the clients that open it. So a scope is added to the request the cache sees, and only
 * the cache sees it. A view of a view is in both scopes.
 *
 * @param scope what the answers belong to. Written into cache entries, so never a secret.
 */
public fun ResponseCache.scopedTo(scope: String): ResponseCache {
    if (this === ResponseCache.NONE) return this
    val inner = this
    return object : ResponseCache {
        override suspend fun get(request: ApiRequest): JsonObject? = inner.get(request.inScope(scope))

        override suspend fun put(request: ApiRequest, response: JsonObject) =
            inner.put(request.inScope(scope), response)
    }
}

/**
 * This cache, keeping what it holds for the account [credentials] log in as apart.
 *
 * An OAuth 2.0 login is told apart by a digest of its token, since the username beside it is only a label,
 * which two accounts can share. An OAuth 1.0a login is told apart by a digest of its consumer key and access
 * token together; neither secret goes into it.
 */
public fun ResponseCache.scopedTo(credentials: Credentials): ResponseCache =
    scopedTo(
        when (credentials) {
            is Credentials.Anonymous -> "anonymous"
            is Credentials.BotPassword -> credentials.loginName
            is Credentials.OAuth2 ->
                SHA256().digest(credentials.accessToken.encodeToByteArray()).toHexString()
            is Credentials.OAuth1 ->
                SHA256()
                    .digest(
                        "oauth1:${credentials.consumerKey.length}:${credentials.consumerKey}${credentials.accessToken}"
                            .encodeToByteArray()
                    )
                    .toHexString()
        }
    )

/**
 * This request with [scope] added to those it is already in. Each scope is written with its length first, so
 * no scope's text, a `|` in it included, can make it read as two scopes or another one.
 */
private fun ApiRequest.inScope(scope: String): ApiRequest {
    val written = "${scope.length}:$scope"
    val scopes =
        when (val already = params[SCOPE_PARAMETER]) {
            null -> written
            else -> "$already|$written"
        }
    return copy(params = params + (SCOPE_PARAMETER to scopes))
}

private const val SCOPE_PARAMETER = "kwikibot-scope"

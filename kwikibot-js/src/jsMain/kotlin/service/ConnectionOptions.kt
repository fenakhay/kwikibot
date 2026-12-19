import com.fenakhay.kwikibot.bindings.common.Setting
import com.fenakhay.kwikibot.bindings.connect.configOf as wikiConfigOf
import com.fenakhay.kwikibot.bindings.connect.httpOf
import com.fenakhay.kwikibot.bindings.connect.retryOf as retryPolicyOf
import com.fenakhay.kwikibot.bindings.connect.throttleOf
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.auth.Identity as ClientIdentity
import com.fenakhay.kwikibot.net.cache.ResponseCache as ClientResponseCache
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.TransportListener
import com.fenakhay.kwikibot.protocol.ApiWarningListener
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.json.JsonObject

/**
 * An `onWarning` for tests against a real wiki, which fails any request a wiki answers with a deprecation
 * warning, so a test catches what needs replacing before the release that removes it. Every other warning
 * goes to [others], or is logged once when none is given.
 */
@JsExport
public fun failOnDeprecation(others: ((warning: ApiWarning) -> Unit)? = null): (warning: ApiWarning) -> Unit =
    { warning ->
        when {
            warning.isDeprecation ->
                throw AssertionError(
                    "a request drew a deprecation warning from ${warning.module}: ${warning.text}"
                )
            others != null -> others(warning)
            else ->
                ApiWarningListener.LOG.onWarning(
                    ApiRequest(mapOf("action" to warning.module)),
                    warning.warning,
                )
        }
    }

/** [options] as the library's own configuration, whose defaults hold for what they leave out. */
internal fun configOf(contact: String, options: ConnectOptions?): WikiConfig =
    wikiConfigOf(
        contact,
        options?.userAgent?.agent,
        options?.throttle?.let { throttleOf(it.read?.milliseconds, it.write?.milliseconds) },
        options?.retry?.let(::retryOf),
        maxlagOf(options),
        options?.cache?.let(::cacheOf),
        options?.onWarning?.let(::warningListenerOf),
        options?.relogins,
        options?.http?.let {
            httpOf(it.maxConcurrentRequests, it.maxIdleConnections, it.timeout?.milliseconds)
        },
        options?.listener?.let(::transportListenerOf),
    )

/** What [options] says about maxlag, where leaving it out and `null` say different things. */
private fun maxlagOf(options: ConnectOptions?): Setting<Int> {
    if (options == null) return Setting.Default
    val maxlag = options.asDynamic().maxlag
    return if (maxlag === undefined) Setting.Default else Setting.ofNullable(maxlag.unsafeCast<Int?>())
}

/** [options] as a retry policy, whose defaults hold for what they leave out. */
internal fun retryOf(options: RetryOptions?): RetryPolicy =
    retryPolicyOf(options?.maxRetries, options?.initialDelay?.milliseconds, options?.maxDelay?.milliseconds)

private fun cacheOf(cache: ResponseCache): ClientResponseCache =
    (cache as Any as? DiskCache)?.cache ?: JsResponseCache(cache)

/** A cache written in JavaScript. It sees only what may be stored, as a cache of this library's does. */
private class JsResponseCache(private val cache: ResponseCache) : ClientResponseCache {

    override suspend fun get(request: ApiRequest): JsonObject? {
        if (!ClientResponseCache.isCacheable(request)) return null
        val found = settledCall { cache.get(request.params.toRecord { it }) }
        return found?.let(::jsonObjectOf)
    }

    override suspend fun put(request: ApiRequest, response: JsonObject) {
        if (!ClientResponseCache.isCacheable(request)) return
        val _ = settledCall { cache.put(request.params.toRecord { it }, plainOf(response)) }
    }
}

private fun warningListenerOf(listener: (ApiWarning) -> Unit): ApiWarningListener =
    ApiWarningListener { _, warning ->
        fromJs { listener(ApiWarning(warning)) }
    }

internal fun listenerOf(options: ListenerOptions): TransportListener =
    object : TransportListener {
        override fun onResponse(request: ApiRequest, response: JsonObject) {
            fromJs {
                options.onResponse?.invoke(paramsWithoutSecrets(request), withoutSecrets(plainOf(response)))
            }
        }

        override fun onRetry(request: ApiRequest, attempt: Int, wait: Duration, reason: String) {
            fromJs {
                options.onRetry?.invoke(
                    paramsWithoutSecrets(request),
                    attempt,
                    wait.inWholeMilliseconds.toDouble(),
                    reason,
                )
            }
        }

        override fun onPenalty(wait: Duration) {
            fromJs { options.onPenalty?.invoke(wait.inWholeMilliseconds.toDouble()) }
        }

        override fun onRelogin(identity: ClientIdentity) {
            fromJs { options.onRelogin?.invoke(Identity(identity)) }
        }
    }

package com.fenakhay.kwikibot.net.metrics

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.TransportListener
import com.fenakhay.kwikibot.net.transport.retryCause
import kotlin.time.Duration
import kotlin.time.DurationUnit

/**
 * Counts what a client does into [metrics]. Given as a client's `listener`, joined with any other through
 * [TransportListener.of], it records:
 * - `kwikibot_requests_total{action,kind}`, each request the wiki answered or failed, by its API action and
 *   whether it was a `read` or a `write`;
 * - `kwikibot_request_seconds`, a histogram of how long each took, its turn in the throttle and its retries
 *   included;
 * - `kwikibot_retries_total{reason}`, each retry, by `lag`, `rate-limit`, `server-error`, `transient`,
 *   `timeout` or `unreachable`;
 * - `kwikibot_wait_seconds_total{why}`, the seconds waited before retries, as `lag`, `rate-limit` or
 *   `backoff` for any other reason, and as `penalty` the pauses a wiki asked the whole client for, which
 *   overlap the wait of the retry that brought them;
 * - `kwikibot_relogins_total`, each dropped session restored;
 * - `kwikibot_cache_hits_total`, each answer a response cache gave instead of the wiki;
 * - `kwikibot_failures_total{error}`, each request that failed for good, by its kind of error, as the
 *   JavaScript package's `describeError` spells it, such as `timeout` or `rate-limited`.
 */
public class MetricsListener(private val metrics: Metrics) : TransportListener {

    override fun onRequestFinished(request: ApiRequest, duration: Duration) {
        metrics.count(REQUESTS, "action" to request.action, "kind" to request.kind.label())
        metrics.observe(REQUEST_SECONDS, value = duration.toDouble(DurationUnit.SECONDS))
    }

    override fun onRetry(request: ApiRequest, attempt: Int, wait: Duration, reason: String) {
        val cause = retryCause(reason)
        metrics.count(RETRIES, "reason" to cause)
        val why = if (cause == "lag" || cause == "rate-limit") cause else "backoff"
        metrics.count(WAIT_SECONDS, "why" to why, by = wait.toDouble(DurationUnit.SECONDS))
    }

    override fun onPenalty(wait: Duration) {
        metrics.count(WAIT_SECONDS, "why" to "penalty", by = wait.toDouble(DurationUnit.SECONDS))
    }

    override fun onRelogin(identity: Identity) {
        metrics.count(RELOGINS)
    }

    override fun onCacheHit(request: ApiRequest) {
        metrics.count(CACHE_HITS)
    }

    override fun onFailure(request: ApiRequest, error: WikiError) {
        metrics.count(FAILURES, "error" to error.kind())
    }

    private fun RequestKind.label(): String =
        when (this) {
            RequestKind.READ -> "read"
            RequestKind.WRITE -> "write"
        }

    private companion object {
        const val REQUESTS = "kwikibot_requests_total"
        const val REQUEST_SECONDS = "kwikibot_request_seconds"
        const val RETRIES = "kwikibot_retries_total"
        const val WAIT_SECONDS = "kwikibot_wait_seconds_total"
        const val RELOGINS = "kwikibot_relogins_total"
        const val CACHE_HITS = "kwikibot_cache_hits_total"
        const val FAILURES = "kwikibot_failures_total"
    }
}

/** What kind of error this is, in a few words that make a label. */
internal fun WikiError.kind(): String =
    when (this) {
        is WikiError.Transport -> transportKind()
        is WikiError.Api -> "api"
        is WikiError.Auth -> authKind()
        is WikiError.Page -> pageKind()
        is WikiError.ReadOnly -> "read-only"
        is WikiError.Configuration -> configurationKind()
    }

private fun WikiError.Transport.transportKind(): String =
    when (this) {
        is WikiError.Transport.Timeout -> "timeout"
        is WikiError.Transport.Unreachable -> "unreachable"
        is WikiError.Transport.ServerError -> "server-error"
        is WikiError.Transport.Refused -> "refused"
        is WikiError.Transport.RateLimited -> "rate-limited"
        is WikiError.Transport.Maxlag -> "maxlag"
    }

private fun WikiError.Auth.authKind(): String =
    when (this) {
        is WikiError.Auth.NotLoggedIn -> "not-logged-in"
        is WikiError.Auth.LoginFailed -> "login-failed"
        is WikiError.Auth.NoCredentials -> "no-credentials"
        is WikiError.Auth.MissingRight -> "missing-right"
        is WikiError.Auth.PermissionDenied -> "permission-denied"
        is WikiError.Auth.AccountBlocked -> "account-blocked"
        is WikiError.Auth.BadToken -> "bad-token"
    }

private fun WikiError.Page.pageKind(): String =
    when (this) {
        is WikiError.Page.Missing -> "missing-page"
        is WikiError.Page.NotRedirect -> "not-redirect"
        is WikiError.Page.UnresolvableRedirect -> "unresolvable-redirect"
        is WikiError.Page.BadTitle -> "bad-title"
        is WikiError.Page.OffWiki -> "off-wiki"
        is WikiError.Page.UnsupportedContentModel -> "unsupported-content-model"
    }

private fun WikiError.Configuration.configurationKind(): String =
    when (this) {
        is WikiError.Configuration.UnknownSite -> "unknown-site"
        is WikiError.Configuration.MissingExtension -> "missing-extension"
        is WikiError.Configuration.VersionTooOld -> "version-too-old"
        is WikiError.Configuration.Unsupported -> "unsupported"
    }

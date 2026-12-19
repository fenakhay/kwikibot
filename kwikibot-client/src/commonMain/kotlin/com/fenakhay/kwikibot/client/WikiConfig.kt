package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.net.RetryPolicy
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.cache.ResponseCache
import com.fenakhay.kwikibot.net.transport.HttpSettings
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.net.transport.TransportListener
import com.fenakhay.kwikibot.protocol.ApiWarningListener

/**
 * Everything that is true of a client rather than of one wiki.
 *
 * Immutable, and passed in rather than read from a global, so a test constructs one directly and two clients
 * in the same process cannot interfere.
 */
public data class WikiConfig(
    /** Identifies the bot to wiki operators. Required by the Wikimedia user-agent policy. */
    val userAgent: UserAgent,
    /**
     * How fast requests may go out.
     *
     * Every wiki opened on one [WikiClient] shares this one throttle, so a pause that one wiki asks for holds
     * back requests to the others too.
     */
    val throttle: Throttle = Throttle(),
    /** How failed requests are retried. */
    val retry: RetryPolicy = RetryPolicy(),
    /**
     * The replication lag above which a wiki should defer our requests.
     *
     * Wikimedia asks bots for 5 seconds. `null` omits the parameter, which only makes sense for a self-hosted
     * wiki.
     */
    val maxlag: Int? = KtorTransport.DEFAULT_MAXLAG,
    /**
     * Where read responses are remembered, if anywhere.
     *
     * Off by default. A cache is for developing a bot rather than running one: it saves the wiki from serving
     * the same three thousand pages again because a summary had a typo in it.
     */
    val cache: ResponseCache = ResponseCache.NONE,
    /**
     * What hears the warnings wikis attach to their answers.
     *
     * By default each distinct warning is logged once, deprecations at `WARN`. A test can pass one that fails
     * on a deprecation, such as `FailOnDeprecation` in `kwikibot-testkit`.
     */
    val onWarning: ApiWarningListener = ApiWarningListener.LOG,
    /**
     * How many times in ten minutes a dropped session is restored by logging in again.
     *
     * A wiki ends a session that has gone unused for long enough or that its session store loses, and a
     * bot-password session when the bot password is reset, so a long run needs this. A logged-in session
     * asserts its account on every request, so a lost session is reported instead of read anonymously, and
     * the request is repeated once after logging in. Past this many logins the error stops the run, since
     * credentials that keep failing will not start working. Zero turns it off.
     */
    val relogins: Int = DEFAULT_RELOGINS,
    /**
     * How the client's connections are managed: how many requests may be in flight at once, to every wiki the
     * client opens together, and the timeout. Three requests by default, the most Wikimedia asks for; a run
     * whose read and write concurrency add up to more waits for room rather than sending more. It applies to
     * the HTTP client a [WikiClient] builds, not to one passed in.
     */
    val http: HttpSettings = HttpSettings(),
    /**
     * What hears every response, and each time the client retries a request, holds back because a wiki asked,
     * or logs a dropped session back in. Retries are also logged at `INFO`.
     */
    val listener: TransportListener = TransportListener.NONE,
) {
    init {
        require(relogins >= 0) { "relogins cannot be negative" }
    }

    /** The defaults a configuration starts from. */
    public companion object {
        /** How many logins in ten minutes [relogins] allows unless told otherwise. */
        public const val DEFAULT_RELOGINS: Int = 3
    }
}

package com.fenakhay.kwikibot.client.internal

import com.fenakhay.kwikibot.client.internal.wire.Registry
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex

/**
 * Asks the wiki behind [transport] for the account's rate limits, once. The transport keeps its throttle to
 * what the wiki answers, so requests that skip the transport, such as uploads, keep to it as well.
 */
internal class RateLimitLookup(private val transport: MediaWikiTransport) {

    /** Held while the limits are being asked for. */
    private val asking = Mutex()

    /** Whether they have been asked for. */
    @Volatile private var asked = false

    /**
     * Asks for the limits unless they were asked for before. A caller that comes while another is asking does
     * not wait for the answer.
     */
    suspend fun askOnce() {
        if (asked || !asking.tryLock()) return
        try {
            if (!asked) {
                runCatching { transport.call(REQUEST) }
                    .onFailure { if (it is CancellationException) throw it }
                asked = true
            }
        } finally {
            asking.unlock()
        }
    }

    private companion object {
        val REQUEST: ApiRequest =
            ApiRequest.of("query", "meta" to "userinfo", "uiprop" to Registry.RATE_LIMITS.joined)
                .copy(cacheable = false)
    }
}

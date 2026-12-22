package com.fenakhay.kwikibot.net.transport

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext

/**
 * A check a write has to pass, asked right before each attempt to send it: after the throttle has let it
 * through and before every retry, which can be minutes after the caller decided to make it. It sees the
 * request and the wiki it goes to, and gives a reason to refuse it or `null`. A write it refuses is never
 * sent, and the call throws [WriteWithheld] with that reason.
 *
 * It travels in the coroutine context, so it covers every write a transport sends under it, however deep the
 * call; a file upload, which goes around the transport, is not asked. Each check is an element of its own, so
 * checks add up: one put in a context beside another, by `withContext` or `+`, never takes its place, and a
 * write goes only when every check in force lets it.
 *
 * ```
 * withContext(BeforeWrite { _, _ -> if (stopPage.mayContinue()) null else "the stop page says to stop" }) {
 *     withContext(BeforeWrite { _, to -> if (to == commons) "Commons is only read here" else null }) {
 *         wiki.pages.edit(ref) { … }
 *     }
 * }
 * ```
 *
 * @param check why a write of the request to the endpoint may not go now, or `null` to let it.
 */
public class BeforeWrite(private val check: suspend (request: ApiRequest, endpoint: ApiEndpoint) -> String?) :
    CoroutineContext.Element {

    /** A key of this check's own, so that another check in the same context sits beside it. */
    override val key: CoroutineContext.Key<*> = object : CoroutineContext.Key<BeforeWrite> {}

    /** Why [request], a write to [endpoint], may not be sent now, or `null` if this check lets it go. */
    public suspend fun refusal(request: ApiRequest, endpoint: ApiEndpoint): String? = check(request, endpoint)

    /** What a transport asks of every check in force. */
    public companion object {

        /**
         * Why [request], a write to [endpoint], may not be sent now: the first check in the current context
         * to refuse it says, or `null` if every one lets it go. What a transport asks before each attempt.
         */
        public suspend fun refusalInContext(request: ApiRequest, endpoint: ApiEndpoint): String? =
            currentCoroutineContext()
                .fold(emptyList<BeforeWrite>()) { found, element ->
                    if (element is BeforeWrite) found + element else found
                }
                .firstNotNullOfOrNull { it.refusal(request, endpoint) }
    }
}

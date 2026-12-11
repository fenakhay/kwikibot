package com.fenakhay.kwikibot.net.transport

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Asked whether a write may still go out, right before each attempt to send it: after the throttle has let it
 * through and before every retry, which can be minutes after the caller decided to make it. A write it
 * refuses is never sent, and the call throws [WriteWithheld].
 *
 * It travels in the coroutine context, so it covers every write a transport sends under it, however deep the
 * call; a file upload, which goes around the transport, is not asked:
 * ```
 * withContext(BeforeWrite { stopPage.mayContinue() }) {
 *     wiki.pages.edit(ref) { … }
 * }
 * ```
 *
 * @param allows whether the write may go out now.
 */
public class BeforeWrite(public val allows: suspend () -> Boolean) : AbstractCoroutineContextElement(Key) {

    /** How a transport finds it in the context. */
    public companion object Key : CoroutineContext.Key<BeforeWrite>
}

/** A write that [BeforeWrite] held back: the wiki never heard of [request]. */
public class WriteWithheld(public val request: ApiRequest) :
    IllegalStateException("action=${request.action} was held back before it was sent")

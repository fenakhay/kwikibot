package com.fenakhay.kwikibot.net.transport

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The wikis a coroutine may read and not write. A write to one is refused right before it would be sent, as
 * [BeforeWrite] refuses one, and the call throws [WriteWithheld]: the wiki never hears of it.
 *
 * A fleet puts one in each run's context, and adds every wiki the run opens where its account may not save,
 * outside the bot group there, so a saving run can read another wiki without writing there as that account.
 * It travels in the coroutine context, so it covers every write a transport sends under it, however deep the
 * call; a file upload, which goes around the transport, is not refused.
 */
public class ReadOnlyWikis : AbstractCoroutineContextElement(Key) {

    private val endpoints = MutableStateFlow(emptySet<ApiEndpoint>())

    /** Refuses the writes to [endpoint] from now on. */
    public fun add(endpoint: ApiEndpoint) {
        endpoints.update { it + endpoint }
    }

    /** Whether the writes to [endpoint] are refused. */
    public operator fun contains(endpoint: ApiEndpoint): Boolean = endpoint in endpoints.value

    /** How a transport finds it in the context. */
    public companion object Key : CoroutineContext.Key<ReadOnlyWikis>
}

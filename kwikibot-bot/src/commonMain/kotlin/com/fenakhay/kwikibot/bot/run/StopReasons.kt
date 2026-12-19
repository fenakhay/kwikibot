package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.WikiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Why this error ends a run, or `null` when it fails only the page it came from. An error every later request
 * would meet ends it: the account refused, the wiki read-only or set up in a way the run cannot work with, or
 * the server refusing the requests outright. Anything about one page, one API answer or a passing network
 * failure does not.
 *
 * `botRun` decides by it; a bot that writes in a loop of its own stops on the same errors by asking it.
 */
public fun WikiError.stopReason(): StopReason? =
    when (this) {
        is WikiError.Auth -> StopReason.AUTH
        is WikiError.ReadOnly -> StopReason.READ_ONLY
        is WikiError.Configuration -> StopReason.CONFIGURATION
        is WikiError.Transport.Refused -> StopReason.REFUSED
        is WikiError.Transport,
        is WikiError.Api,
        is WikiError.Page -> null
    }

/**
 * Why [policy] says to stop, or `null` if it says to go on. A check that throws is a reason to stop.
 *
 * Cancelling the run ends it here. A policy's own `withTimeout` throws a cancellation too, with the run still
 * alive, and that is a check that could not answer.
 */
internal suspend fun stopCheck(policy: StopPolicy): StopReason? = runCatching {
    policy.mayContinue()
}
    .fold(
        onSuccess = { if (it) null else StopReason.POLICY },
        onFailure = {
            if (it is CancellationException) currentCoroutineContext().ensureActive()
            StopReason.POLICY_UNREACHABLE
        },
    )

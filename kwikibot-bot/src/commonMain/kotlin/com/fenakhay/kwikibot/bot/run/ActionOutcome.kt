package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.page.PageRef

/**
 * What an [actionRun] did with one page. Kept apart from [PageOutcome], whose outcomes are edits, so neither
 * grows a case the other's readers do not expect.
 */
public sealed interface ActionOutcome {
    /** The page. */
    public val ref: PageRef

    /** Left alone: nothing to do, [ActionRunBuilder.skip], or declined on review, as [reason] says. */
    public data class Skipped(override val ref: PageRef, val reason: String) : ActionOutcome

    /** What a dry run would have done, [description]. */
    public data class Pending(override val ref: PageRef, val description: String) : ActionOutcome

    /** Done, [description]. */
    public data class Done(override val ref: PageRef, val description: String) : ActionOutcome

    /** Planning or doing it failed with [error]. */
    public data class Failed(override val ref: PageRef, val error: Throwable) : ActionOutcome

    /** Not tried, since the run had stopped, for [reason]. */
    public data class NotAttempted(override val ref: PageRef, val reason: StopReason) : ActionOutcome
}

package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef

/** What became of one page in a run. */
public sealed interface PageOutcome {

    /** The page this outcome is about. */
    public val ref: PageRef

    /** The page did not exist. */
    public data class Missing(
        /** The page that was not there. */
        override val ref: PageRef
    ) : PageOutcome

    /** The bot chose not to edit this page, and said why. */
    public data class Skipped(
        /** The page left alone. */
        override val ref: PageRef,
        /** Why, which is what a run report is mostly made of. */
        val reason: String,
    ) : PageOutcome

    /** The bot produced text identical to what was already there. */
    public data class Unchanged(
        /** The page whose text the transform did not alter. */
        override val ref: PageRef
    ) : PageOutcome

    /** A dry run: the edit was computed but not sent. */
    public data class Pending(
        /** The page that would have been edited. */
        override val ref: PageRef,
        /** What would have been saved. */
        val edit: Edit,
        /** The text as it stands, so a caller can show the difference. Empty for a page not yet created. */
        val before: String,
        /**
         * The revision the edit was computed from, `null` for a page not yet created.
         *
         * Lets a reviewed dry run be saved later only if the page has not changed since.
         */
        val baseRevision: RevisionId? = null,
    ) : PageOutcome

    /** The edit was saved. */
    public data class Saved(
        /** The page edited. */
        override val ref: PageRef,
        /** The revision the edit produced. */
        val revision: RevisionId,
        /** The revision it replaced, `null` for a page the edit created. */
        val previousRevision: RevisionId? = null,
        /** What was saved, so a log can show it. */
        val edit: Edit? = null,
        /**
         * The text the edit replaced, so a log can show the difference. Empty for a page the edit created.
         */
        val before: String? = null,
    ) : PageOutcome

    /** The wiki refused the edit. */
    public data class Refused(
        /** The page the wiki would not accept. */
        override val ref: PageRef,
        /** What the wiki said, which distinguishes a conflict from a filter. */
        val outcome: EditOutcome.Refused,
    ) : PageOutcome

    /** Something went wrong that was not about this page's content. */
    public data class Failed(
        /** The page being handled when it went wrong. */
        override val ref: PageRef,
        /** What went wrong, which is not about the page's content. */
        val error: Throwable,
    ) : PageOutcome

    /**
     * The run stopped before this page was worked on.
     *
     * Only for pages already taken from the source when the run stopped. A stopped run asks the source for no
     * more, so a stopped sweep of a large category reports a handful of these, not one per page.
     */
    public data class NotAttempted(
        /** The page left as it was. */
        override val ref: PageRef,
        /** Why the run stopped. */
        val reason: StopReason,
    ) : PageOutcome
}

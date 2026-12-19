package com.fenakhay.kwikibot.client.model

/** Why LiftWing could not score a revision. */
public enum class UnscorableReason {
    /** No such revision, or its page was deleted: LiftWing answers the two alike. */
    MISSING,

    /** Its text, its summary or its editor is hidden, by revision deletion or by suppression. */
    HIDDEN,

    /** It created its page, so there is no revision before it to compare it with. Revert risk only. */
    FIRST_REVISION,

    /** Some other reason LiftWing gave, which [LiftWingResult.Unscorable.detail] says in its words. */
    OTHER,
}

package com.fenakhay.kwikibot.client.model

/** How far a new page has got through review in PageTriage. */
public enum class TriageStatus {
    /** Waiting for a reviewer. */
    UNREVIEWED,

    /** Marked reviewed by a reviewer. */
    REVIEWED,

    /** Marked patrolled, which PageTriage counts as reviewed. */
    PATROLLED,

    /** Created by an account whose pages need no review. */
    AUTOPATROLLED,
}

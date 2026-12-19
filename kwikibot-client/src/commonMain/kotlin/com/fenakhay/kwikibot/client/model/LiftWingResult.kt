package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.RevisionId

/** What LiftWing answered for one revision: a score, or why there is none. */
public sealed interface LiftWingResult<out T> {

    /** The score, or `null` when the revision could not be scored. */
    public fun scoreOrNull(): T?

    /** The revision was scored. */
    public data class Scored<out T>(
        /** What the model said of it. */
        val score: T
    ) : LiftWingResult<T> {
        override fun scoreOrNull(): T = score
    }

    /**
     * The model could not score the revision. A routine answer on a busy wiki, where revisions are deleted
     * and hidden every hour, so it is a value rather than an error.
     */
    public data class Unscorable(
        /** The revision asked about. */
        val revision: RevisionId,
        /** The model asked, `enwiki-damaging`. */
        val model: String,
        /** Why, as far as LiftWing's answer says. */
        val reason: UnscorableReason,
        /** LiftWing's own explanation, as it gave it. */
        val detail: String,
    ) : LiftWingResult<Nothing> {
        override fun scoreOrNull(): Nothing? = null
    }
}

package com.fenakhay.kwikibot.model.edit

import com.fenakhay.kwikibot.model.MwTimestamp
import kotlin.time.Instant

/**
 * When a protection, block or other restriction runs out.
 *
 * MediaWiki spells "no end" several ways (`infinity`, `infinite`, `indefinite`, `never`), which a plain
 * timestamp type has to represent as a sentinel date. Making it a case instead means "does this ever expire"
 * is a `when`, not a comparison against a magic year.
 */
public sealed interface Expiry {

    /** The restriction has no end. */
    public data object Never : Expiry {
        override fun toString(): String = "infinity"
    }

    /** The restriction ends at a moment in time. */
    public data class At(
        /** When the restriction lapses. */
        val instant: Instant
    ) : Expiry {
        override fun toString(): String = MwTimestamp.format(instant)
    }

    /** Reading an expiry as the API spells it. */
    public companion object {
        /**
         * Reads an expiry as the API reports it.
         *
         * @throws IllegalArgumentException if [raw] is neither a MediaWiki timestamp nor one of its spellings
         *   of "never".
         */
        public fun parse(raw: String): Expiry =
            if (MwTimestamp.isNever(raw)) Never else At(MwTimestamp.parse(raw))
    }
}

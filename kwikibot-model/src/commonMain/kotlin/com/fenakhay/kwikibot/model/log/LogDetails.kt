package com.fenakhay.kwikibot.model.log

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.Protection
import com.fenakhay.kwikibot.model.title.Title
import kotlin.time.Instant

/**
 * The part of a log entry that depends on what kind of entry it is.
 *
 * Sealed, so handling a log means saying what happens for each kind; [Unknown] keeps the raw fields of a log
 * type this library does not model, rather than dropping them.
 */
public sealed interface LogDetails {

    /** An entry whose type carries no extra fields. */
    public data object None : LogDetails

    /** A page rename. */
    public data class Move(
        /** Where the page went. The title it came from is the entry's own page. */
        val target: Title.Local,
        /** Whether the mover suppressed the redirect that a move normally leaves behind. */
        val suppressedRedirect: Boolean = false,
    ) : LogDetails

    /** A block or an unblock. */
    public data class Block(
        /** As entered: `1 week`, `infinite`. Absent on an unblock. */
        val duration: String? = null,
        /**
         * When the block ends, or `null` if it never does.
         *
         * Also `null` on an unblock, which has no expiry to report — read the entry's action before reading
         * this.
         */
        val expiry: Instant? = null,
        /** `nocreate`, `noemail`, `autoblock`, and the rest. */
        val flags: List<String> = emptyList(),
        /** Whether the block covers only some pages or actions rather than the whole wiki. */
        val isPartial: Boolean = false,
    ) : LogDetails {
        /**
         * Whether the block never expires.
         *
         * True for an unblock as well, which carries no expiry either. Check the entry's action first if that
         * distinction matters.
         */
        val isInfinite: Boolean
            get() = expiry == null
    }

    /** A file upload or re-upload. */
    public data class Upload(
        /** The hash of the uploaded file, which identifies it across renames and re-uploads. */
        val sha1: String? = null
    ) : LogDetails

    /**
     * A change to page protection.
     *
     * The log records both a rendered description meant for a human and the restrictions themselves; only the
     * second is worth acting on, which is why both are kept.
     */
    public data class Protect(
        /** The restrictions themselves, which is the half worth acting on. */
        val protections: List<Protection> = emptyList(),
        /** The wiki's rendered summary of the change, meant for a reader rather than a program. */
        val description: String? = null,
    ) : LogDetails

    /** A change to a user's groups. */
    public data class Rights(
        /** Groups the user gained. */
        val added: List<String> = emptyList(),
        /** Groups the user lost. */
        val removed: List<String> = emptyList(),
    ) : LogDetails

    /** A revision being marked patrolled. */
    public data class Patrol(
        /** The revision that was marked patrolled. */
        val revision: RevisionId,
        /** The revision patrolled before it, when the log records one. */
        val previous: RevisionId? = null,
        /** Whether the wiki patrolled it automatically rather than a person doing it. */
        val automatic: Boolean = false,
    ) : LogDetails

    /** A log type this library does not model, with its fields kept as the API sent them. */
    public data class Unknown(
        /** The entry's own fields, as the API named and spelled them. */
        val fields: Map<String, String>
    ) : LogDetails
}

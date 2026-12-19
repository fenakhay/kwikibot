package com.fenakhay.kwikibot.wikibase

/**
 * What a check found for one constraint on one snak, as WikibaseQualityConstraints names it.
 *
 * Only some of these say something is wrong: [VIOLATION], [WARNING] and [SUGGESTION] are the same breach of a
 * constraint, told apart by how strongly the property's editors meant the constraint, and [BAD_PARAMETERS]
 * says the constraint itself is broken rather than the data.
 */
public enum class ConstraintStatus {
    /** The snak meets the constraint. */
    COMPLIANCE,

    /** The snak breaks a mandatory constraint. */
    VIOLATION,

    /** The snak breaks a constraint that is not mandatory. */
    WARNING,

    /** The snak breaks a constraint that is only a suggestion. */
    SUGGESTION,

    /** The snak would break the constraint, but its entity is listed as a known exception to it. */
    EXCEPTION,

    /** The constraint is not checked where the snak is: on a qualifier, say, when it is for main values. */
    NOT_IN_SCOPE,

    /** The constraint was not checked, because the statement is deprecated. */
    DEPRECATED,

    /** The constraint's own parameters are broken, so it could not be checked. */
    BAD_PARAMETERS,

    /** The extension does not implement the constraint's type. */
    TODO,

    /** A status this library does not know, which a newer version of the extension may give. */
    UNKNOWN;

    /** The sets of statuses a check is usually asked for. */
    public companion object {
        /**
         * What the repository reports unless asked otherwise: [VIOLATION], [WARNING], [SUGGESTION] and
         * [BAD_PARAMETERS], which are also the statuses it caches, and so the quickest to ask for.
         */
        public val DEFAULT: Set<ConstraintStatus> = setOf(VIOLATION, WARNING, SUGGESTION, BAD_PARAMETERS)
    }
}

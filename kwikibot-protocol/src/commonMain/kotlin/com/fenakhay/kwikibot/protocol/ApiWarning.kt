package com.fenakhay.kwikibot.protocol

/**
 * A warning a wiki attached to a response it nonetheless answered.
 *
 * Warnings are how MediaWiki says "this worked, but": a parameter is deprecated, a result was truncated
 * because the limit was too high for this account, a value was ignored. A bot that never looks at them keeps
 * working until the day the deprecated parameter is removed.
 */
public data class ApiWarning(
    /** The module that warned. */
    val module: String,
    /** What it said, in the wiki's own language. */
    val text: String,
    /**
     * The machine-readable code, such as `deprecation` or `truncatedresult`.
     *
     * Branch on this, not the text: the text is a translated message that changes between releases and
     * languages. `null` for a warning that carries none.
     */
    val code: String? = null,
) {
    /** A warning without a code, for code compiled against 1.1. */
    public constructor(module: String, text: String) : this(module, text, null)

    /**
     * Whether this says something the request used is going away.
     *
     * Read from the code alone. The text is in the wiki's own language, so matching it would work on one wiki
     * and silently miss on the next.
     */
    public val isDeprecation: Boolean
        get() = code == DEPRECATION

    override fun toString(): String = "$module: $text"

    /** The codes MediaWiki gives the warnings this library treats specially. */
    public companion object {
        /** A parameter or value the request used is deprecated. */
        public const val DEPRECATION: String = "deprecation"

        /**
         * The advice to subscribe to the API announcement list, sent after every deprecation.
         *
         * It says nothing about the request, so a listener never hears it.
         */
        public const val DEPRECATION_HELP: String = "deprecation-help"
    }
}

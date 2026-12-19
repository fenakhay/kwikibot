package com.fenakhay.kwikibot.bot

/** Why a page may or may not be edited by this bot. */
public sealed interface EditPermission {

    /** Nothing on the page objects. */
    public data object Allowed : EditPermission

    /** The page carries an exclusion this bot is covered by. */
    public data class Denied(
        /** Which exclusion applied, which is what a run report records. */
        val reason: String
    ) : EditPermission

    /** Whether editing is allowed. */
    public val isAllowed: Boolean
        get() = this is Allowed
}

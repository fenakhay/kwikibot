package com.fenakhay.kwikibot.bot.run

/** Why a run stopped before it had worked through every page. */
public enum class StopReason {
    /**
     * The stop policy said to stop, as when someone edits the stop page, or the person reviewing the edits
     * said to; see [BotRunBuilder.review].
     */
    POLICY,

    /** The stop policy could not be checked, which a run treats as a stop. */
    POLICY_UNREACHABLE,

    /**
     * The wiki refused the account: logged out with the session beyond restoring, blocked, or lacking a
     * right.
     */
    AUTH,

    /** The wiki went read-only. */
    READ_ONLY,

    /** The wiki or the library is set up in a way the run cannot work with. */
    CONFIGURATION,

    /** The server refused the requests outright, as it does a blocked user agent or address. */
    REFUSED,
}

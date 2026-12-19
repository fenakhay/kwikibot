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
    REFUSED;

    /** The reason as a report and a metric name it: `policy-unreachable`. */
    public val label: String
        get() = name.lowercase().replace('_', '-')

    /** The reason in plain words, for a person: "the wiki went read-only". */
    public val description: String
        get() =
            when (this) {
                POLICY -> "it was told to stop, by its stop page, its cap or the person reviewing it"
                POLICY_UNREACHABLE -> "it could not read whether it should stop"
                AUTH -> "the wiki refused the account: logged out, blocked or missing a right"
                READ_ONLY -> "the wiki went read-only"
                CONFIGURATION -> "the wiki or the library is set up in a way the run cannot work with"
                REFUSED -> "the server refused its requests outright"
            }
}

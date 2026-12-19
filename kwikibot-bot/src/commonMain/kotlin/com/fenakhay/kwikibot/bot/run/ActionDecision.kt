package com.fenakhay.kwikibot.bot.run

/** What [ActionRunBuilder.review] makes of one action. */
public enum class ActionDecision {
    /** Do it. */
    PERFORM,

    /** Leave this page alone and go on. */
    SKIP,

    /** Stop the run, doing neither this action nor any after it. */
    STOP,
}

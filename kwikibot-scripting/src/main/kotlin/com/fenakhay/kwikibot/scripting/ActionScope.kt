package com.fenakhay.kwikibot.scripting

/** What [act] gives each page's plan, to leave the page alone with a reason. */
public class ActionScope internal constructor() {

    /** Leaves the page alone, saying why. */
    public fun skip(reason: String): Nothing = throw ActionSkipped(reason)
}

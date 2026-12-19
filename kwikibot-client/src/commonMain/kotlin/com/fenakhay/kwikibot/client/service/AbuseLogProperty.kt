package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** What to read about an abuse log entry, named as `list=abuselog` names it. */
@MediaWikiParameter("query+abuselog", "aflprop")
public enum class AbuseLogProperty(internal val apiValue: String) {
    /** The entry's own number, and the id of the filter that matched. Always read. */
    IDS("ids"),

    /** The public description of the filter that matched. */
    FILTER("filter"),

    /** Who took the action, an account or an IP address. */
    USER("user"),

    /** The page the action was on. */
    PAGE("title"),

    /** What was attempted: `edit`, `move`, `upload`, `createaccount`. */
    ACTION("action"),

    /**
     * Every variable the filter saw, such as `added_lines` and `user_name`. Needs the
     * `abusefilter-log-detail` right, and withheld from an entry of a filter whose details the account may
     * not see.
     */
    DETAILS("details"),

    /** What the filter did: `warn`, `disallow`, `tag`, or nothing when it only logged. */
    RESULT("result"),

    /** When the action was attempted. */
    TIMESTAMP("timestamp"),

    /** Whether the entry has been hidden, which only an account that may see hidden entries is shown. */
    HIDDEN("hidden"),

    /** The revision the action saved, for an action that went through and saved one. */
    REVISION("revid");

    /** The groupings worth asking for as a set. */
    public companion object {
        /** Everything but [DETAILS], which needs a right of its own and is the bulk of each entry. */
        public val DEFAULT: Set<AbuseLogProperty> = entries.toSet() - DETAILS
    }
}

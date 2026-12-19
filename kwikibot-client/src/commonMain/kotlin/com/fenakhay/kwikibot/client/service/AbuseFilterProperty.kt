package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter
import com.fenakhay.kwikibot.client.model.AbuseFilter

/** What to read about an abuse filter, named as `list=abusefilters` names it. */
@MediaWikiParameter("query+abusefilters", "abfprop")
public enum class AbuseFilterProperty(internal val apiValue: String) {
    /** The filter's number, which its log entries and its page are named by. Always read. */
    ID("id"),

    /** The public description. */
    DESCRIPTION("description"),

    /** The rules the filter matches against. Withheld from a private filter's unprivileged viewers. */
    PATTERN("pattern"),

    /** What the filter does when it matches: `warn`, `disallow`, `tag`. */
    ACTIONS("actions"),

    /** How often it has matched. Withheld from an account that may not see the filter's log details. */
    HITS("hits"),

    /** Notes left by the filter's editors. Withheld where the pattern is. */
    COMMENTS("comments"),

    /** Who last changed the filter. */
    LAST_EDITOR("lasteditor"),

    /** When the filter was last changed. */
    LAST_EDIT_TIME("lastedittime"),

    /**
     * Whether the filter is enabled, deleted, private, protected or suppressed, as [AbuseFilter.flags].
     *
     * Asked for as `flags` from MediaWiki 1.47, and as the separate properties it replaced before that.
     */
    FLAGS("flags"),

    /** Whether the filter is enabled or deleted. Read as [FLAGS] is. */
    @Deprecated(
        "MediaWiki 1.47 (T435834) deprecated query+abusefilters abfprop=status; use FLAGS. " +
            "Deprecated since kwikibot 1.2.0.",
        ReplaceWith("AbuseFilterProperty.FLAGS", "com.fenakhay.kwikibot.client.service.AbuseFilterProperty"),
    )
    STATUS("status"),

    /** Whether the filter is hidden from the public. Read as [FLAGS] is. */
    @Deprecated(
        "MediaWiki 1.47 (T435834) deprecated query+abusefilters abfprop=private; use FLAGS. " +
            "Deprecated since kwikibot 1.2.0.",
        ReplaceWith("AbuseFilterProperty.FLAGS", "com.fenakhay.kwikibot.client.service.AbuseFilterProperty"),
    )
    PRIVATE("private"),

    /** Whether the filter uses protected variables. Read as [FLAGS] is. */
    @Deprecated(
        "MediaWiki 1.47 (T435834) deprecated query+abusefilters abfprop=protected; use FLAGS. " +
            "Deprecated since kwikibot 1.2.0.",
        ReplaceWith("AbuseFilterProperty.FLAGS", "com.fenakhay.kwikibot.client.service.AbuseFilterProperty"),
    )
    PROTECTED("protected"),

    /** Whether the filter is hidden even from administrators. Read as [FLAGS] is. */
    @Deprecated(
        "MediaWiki 1.47 (T435834) deprecated query+abusefilters abfprop=suppressed; use FLAGS. " +
            "Deprecated since kwikibot 1.2.0.",
        ReplaceWith("AbuseFilterProperty.FLAGS", "com.fenakhay.kwikibot.client.service.AbuseFilterProperty"),
    )
    SUPPRESSED("suppressed");

    /** The groupings worth asking for as a set. */
    public companion object {
        /** What the wiki reads when not told, which is enough to list the filters and what they do. */
        public val DEFAULT: Set<AbuseFilterProperty> = setOf(ID, DESCRIPTION, ACTIONS, FLAGS)
    }
}

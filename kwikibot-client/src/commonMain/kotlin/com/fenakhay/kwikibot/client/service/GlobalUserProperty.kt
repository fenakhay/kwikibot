package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** What to read about a global account, named as `meta=globaluserinfo` names it. */
@MediaWikiParameter("query+globaluserinfo", "guiprop")
public enum class GlobalUserProperty(internal val apiValue: String) {
    /** The global groups, such as `steward` or `global-rollbacker`. */
    GROUPS("groups"),

    /** What the global groups allow. */
    RIGHTS("rights"),

    /** The edits made on every wiki together. */
    EDIT_COUNT("editcount"),

    /** Every local account attached to the global one, with its edit count, groups and block. */
    MERGED("merged"),

    /** The local accounts of the same name that are not attached to it. */
    UNATTACHED("unattached");

    /** The groupings worth asking for as a set. */
    public companion object {
        /** The global groups and the edit count, which a large account answers as quickly as a small one. */
        public val DEFAULT: Set<GlobalUserProperty> = setOf(GROUPS, EDIT_COUNT)
    }
}

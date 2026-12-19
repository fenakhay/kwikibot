package com.fenakhay.kwikibot.model.user

import kotlin.time.Instant

/**
 * What a wiki knows about one account.
 *
 * A snapshot, like everything else in this module: rights change, blocks expire, and a value read an hour ago
 * is a record of what was true then.
 */
public data class UserInfo(
    /** The account name, spelled as the wiki spells it rather than as it was asked for. */
    val name: String,
    /** The account id, or `null` for an anonymous editor, who has none. */
    val id: Long? = null,
    /** Groups the account belongs to. Rights come from these, so read [rights] to decide. */
    val groups: List<String> = emptyList(),
    /** What the account may do. The direct answer to whether an action will be allowed. */
    val rights: List<String> = emptyList(),
    /** How many edits the account has made, across all namespaces. */
    val editCount: Long = 0,
    /** When the account was created, absent for accounts older than the wiki's records. */
    val registration: Instant? = null,
    /** The block in force, or `null` if the account is not blocked. */
    val block: BlockInfo? = null,
    /** Whether the name is an IP address rather than an account. */
    val isAnonymous: Boolean = false,
    /**
     * Whether this is a temporary account.
     *
     * A wiki with temporary accounts enabled auto-creates one for an editor who is not logged in, in place of
     * recording an IP address. It has an id, an edit count and a talk page, so it is neither anonymous nor a
     * person's account: it belongs to a browser session and its holder will most likely never see a message
     * left on it.
     */
    val isTemporary: Boolean = false,
    /** Whether there is no such account. */
    val isMissing: Boolean = false,
    /** The grammatical gender the account chose, which some interface messages need. */
    val gender: String? = null,
    /** Whether this user can be sent email through the wiki. */
    val emailable: Boolean = false,
) {
    /** Whether the account is currently blocked. */
    val isBlocked: Boolean
        get() = block != null

    /** Whether the user holds a right. */
    public fun hasRight(right: String): Boolean = right in rights

    /** Whether the user is in a group. Prefer [hasRight]: groups are how rights are granted. */
    public fun inGroup(group: String): Boolean = group in groups

    /**
     * Whether the editor is a person's own account.
     *
     * False for an IP address and for a temporary account alike, which is the distinction a bot needs before
     * treating an edit history as one person's.
     */
    val isRegistered: Boolean
        get() = !isAnonymous && !isTemporary && !isMissing
}

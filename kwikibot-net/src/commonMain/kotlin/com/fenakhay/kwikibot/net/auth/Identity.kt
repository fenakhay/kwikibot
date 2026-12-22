package com.fenakhay.kwikibot.net.auth

/** Who the wiki says we are. */
public data class Identity(
    /** The account name the wiki reports, which is the canonical spelling of it. */
    val name: String,
    /** The account's id. Zero for an anonymous session. */
    val id: Long,
    /** The groups the account is in, which is where its rights come from. */
    val groups: Set<String> = emptySet(),
    /** What the account may do. The direct answer to whether an action will be allowed. */
    val rights: Set<String> = emptySet(),
) {
    /**
     * Whether the wiki has flagged this account as a bot: it is in the wiki's own `bot` group, or holds the
     * `bot` right some other way, such as a global bot flag, which grants the right without the local group.
     */
    val isBot: Boolean
        get() = BOT in groups || BOT in rights

    /** Whether the account is anonymous, in which case [name] is an IP address. */
    val isAnonymous: Boolean
        get() = id == 0L

    /**
     * How many titles, page ids, revision ids or user names one query may name for this account: 500 with
     * `apihighlimits`, which bots and administrators hold, and 50 otherwise. The wiki refuses more.
     */
    val batchLimit: Int
        get() = if (HIGH_LIMITS in rights) HIGH_BATCH else DEFAULT_BATCH

    /** Whether the account holds [right]. */
    public operator fun contains(right: String): Boolean = right in rights
}

private const val BOT = "bot"

private const val HIGH_LIMITS = "apihighlimits"

private const val DEFAULT_BATCH = 50

private const val HIGH_BATCH = 500

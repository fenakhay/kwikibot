package com.fenakhay.kwikibot.client.service

/** Why [UserService.email] could not reach an account. */
public enum class UndeliverableReason {
    /**
     * There is no account by that name, or the name cannot be one: `emailnotarget` or `baduser_target`, and
     * `notarget` on older releases.
     */
    NO_SUCH_USER,

    /** The account has no confirmed address: `noemailtext`, and `noemail` on older releases. */
    NO_ADDRESS,

    /**
     * The account takes no email from other users, or none from this one or from new accounts:
     * `nowikiemailtext`, and `nowikiemail` on older releases.
     */
    NOT_ACCEPTED,
}

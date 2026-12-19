package com.fenakhay.kwikibot.client.service

/** How the wiki answered [UserService.email]. */
public sealed interface EmailOutcome {

    /** The wiki took the message and handed it to its mail server. */
    public data object Sent : EmailOutcome

    /** The message could not go to that account, and nothing was sent. */
    public data class Undeliverable(
        /** Why, as far as this library can tell from the wiki's code. */
        val reason: UndeliverableReason,
        /** The wiki's code for the refusal, which differs between MediaWiki releases. */
        val code: String,
        /** Its text for a person. */
        val detail: String,
    ) : EmailOutcome
}

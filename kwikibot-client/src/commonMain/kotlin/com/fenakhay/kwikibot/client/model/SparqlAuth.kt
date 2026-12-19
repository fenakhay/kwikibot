package com.fenakhay.kwikibot.client.model

import io.ktor.http.Cookie

/**
 * How a query service is told who is asking.
 *
 * Wikidata's service is public, but Commons' is not: it answers anonymous queries with an error page rather
 * than a challenge, so a missing token looks exactly like a query that found nothing.
 */
public sealed interface SparqlAuth {

    /** No credentials, which is what a public endpoint wants. */
    public data object None : SparqlAuth

    /** A cookie, which is how the Wikimedia query services carry an OAuth token. */
    public data class Cookie(
        /** The cookie name the service reads. */
        val name: String,
        /** The token itself. */
        val value: String,
    ) : SparqlAuth {
        /** The cookie with its token hidden, so a log line that prints it does not print the token. */
        override fun toString(): String = "Cookie(name=$name, value=[redacted])"
    }

    /** The services whose cookie name is worth knowing here rather than at every call site. */
    public companion object {

        /**
         * The Commons Query Service, authenticated with an OAuth token.
         *
         * The cookie name is not something a caller should have to know, and getting it wrong fails the same
         * silent way an absent token does.
         */
        public fun wcqs(token: String): SparqlAuth = Cookie("wcqsOauth", token)
    }
}

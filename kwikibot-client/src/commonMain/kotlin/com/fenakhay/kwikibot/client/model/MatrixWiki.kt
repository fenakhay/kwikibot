package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import io.ktor.http.Url
import io.ktor.http.hostWithPortIfSpecified

/** One wiki in the Wikimedia site matrix. */
public data class MatrixWiki(
    /** The wiki's database name. */
    val id: WikiId,
    /** Its canonical URL. */
    val url: String,
    /** The language code, or `null` for a wiki that has no language of its own. */
    val language: LangCode? = null,
    /** The project: `wiktionary`, `wikipedia`, `commons`. */
    val project: String? = null,
    /** Whether the wiki is closed to editing but still readable. */
    val isClosed: Boolean = false,
    /** Whether it is private, in which case a bot without an account cannot read it. */
    val isPrivate: Boolean = false,
) {
    /**
     * The endpoint of this wiki, assuming the Wikimedia layout: the host of [url], and its port if it names
     * one, whatever path follows.
     */
    public val endpoint: ApiEndpoint
        get() = ApiEndpoint(server = Url(url).hostWithPortIfSpecified, scriptPath = "/w")
}

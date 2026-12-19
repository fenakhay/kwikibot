package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** Whether an enumeration should include redirects, exclude them, or not care. */
@MediaWikiParameter("query+allpages", "apfilterredir")
public enum class RedirectFilter(internal val apiValue: String) {
    /** Both, which is what the wiki does unasked. */
    ALL("all"),

    /** Only redirects, for a bot fixing where they point. */
    ONLY_REDIRECTS("redirects"),

    /** Only real pages, for a bot that would otherwise edit a redirect by mistake. */
    NO_REDIRECTS("nonredirects"),
}

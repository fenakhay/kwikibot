package com.fenakhay.kwikibot.model

import kotlin.jvm.JvmInline

/**
 * A MediaWiki language/site code, such as `en` or `zh-min-nan`.
 *
 * Wrapped so it cannot be confused with a family name, a project name or a raw title.
 */
@JvmInline
public value class LangCode(
    /** The code as the wiki's interwiki map spells it, not always an ISO tag. */
    public val code: String
) {
    init {
        require(code.isNotBlank()) { "language code must not be blank" }
    }

    override fun toString(): String = code
}

package com.fenakhay.kwikibot.model.page

import com.fenakhay.kwikibot.model.LangCode

/**
 * A link from a page to the same subject on another language's wiki.
 *
 * The title is that wiki's, not this one's. On a Wikipedia they usually differ, since `Volcano` is `Volcan`
 * in French; on a Wiktionary they usually match, since every edition documents the same spelling. A bot
 * working across languages has to read the title rather than assume either.
 */
public data class LanguageLink(
    /** The language code, as the wiki's interwiki map spells it. */
    val code: LangCode,
    /** The title on the other wiki. */
    val title: String,
    /** The full URL, when it was asked for. */
    val url: String? = null,
    /** The language's name in its own language, when it was asked for. */
    val autonym: String? = null,
    /** The language's name in the wiki's content language, when it was asked for. */
    val name: String? = null,
)

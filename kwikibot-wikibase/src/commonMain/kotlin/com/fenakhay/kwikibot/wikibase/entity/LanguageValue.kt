package com.fenakhay.kwikibot.wikibase.entity

/** Text in one language, as labels, descriptions and lemmas are stored. */
public data class LanguageValue(
    /** The language code, or [MULTIPLE_LANGUAGES] for a value that applies to all. */
    val language: String,
    /** The text itself. */
    val value: String,
)

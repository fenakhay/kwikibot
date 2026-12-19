package com.fenakhay.kwikibot.model.title

/** How a wiki treats the first character of a title in a given namespace. */
public enum class TitleCase {
    /** The first letter is capitalised automatically — the default nearly everywhere. */
    FIRST_LETTER,

    /** Titles are taken as typed, as on Wiktionary's main space. */
    CASE_SENSITIVE,
}

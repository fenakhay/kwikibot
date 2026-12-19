package com.fenakhay.kwikibot.wiktionary

/** How sure a problem is to break the template. */
public enum class Severity {
    /** Wiktionary's module stops with an error on it. */
    ERROR,

    /** Wiktionary reads it without complaint, but most likely not as the editor meant. */
    WARNING,
}

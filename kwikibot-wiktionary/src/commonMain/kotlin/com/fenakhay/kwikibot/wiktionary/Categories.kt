package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.polyglossa.Language

/** `{{cat|LANG|NAME…}}`: categories named as they are, sorted by [language]'s rules. */
public fun categorize(language: Language, vararg names: String): Categorization =
    Categorization(CategoryFormat.PLAIN, listOf(language), names.toList())

/** `{{cln|LANG|NAME…}}`: categories named after [language], as `nouns` for `Category:French nouns`. */
public fun cln(language: Language, vararg names: String): Categorization =
    Categorization(CategoryFormat.LANGUAGE_NAME, listOf(language), names.toList())

/** `{{C|LANG|TOPIC…}}`: topic categories of [language], as `Food` for `Category:fr:Food`. */
public fun topic(language: Language, vararg topics: String): Categorization =
    Categorization(CategoryFormat.TOPIC, listOf(language), topics.toList())

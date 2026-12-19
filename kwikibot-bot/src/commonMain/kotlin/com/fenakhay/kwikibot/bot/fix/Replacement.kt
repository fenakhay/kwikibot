package com.fenakhay.kwikibot.bot.fix

/** One search and replace within a fix. */
public data class Replacement(
    /** What to look for. */
    val pattern: Regex,
    /** What to put in its place, with group references as Kotlin spells them. */
    val replacement: String,
)

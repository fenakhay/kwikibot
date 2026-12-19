package com.fenakhay.kwikibot.wiktionary

/**
 * Something wrong with how inline modifiers are written, at [range] in the text of the value it is in.
 *
 * @property message what is wrong, worded as Wiktionary words its own errors.
 * @property range where it is, in the value's text.
 * @property severity whether Wiktionary stops on it or reads past it.
 */
public data class InlineProblem(val message: String, val range: IntRange, val severity: Severity)

package com.fenakhay.kwikibot.testkit

/** This title with its first letter in capitals, as a wiki stores it. */
internal fun String.capitalised(): String = replaceFirstChar { it.uppercaseChar() }

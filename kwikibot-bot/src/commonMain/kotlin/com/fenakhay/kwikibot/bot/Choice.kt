package com.fenakhay.kwikibot.bot

/**
 * One choice offered to a person.
 *
 * @param T the type of [value].
 * @param key the single character that selects it, matched case-insensitively.
 * @param label what it does, shown in the prompt.
 * @param value what selecting it yields.
 */
public data class Choice<out T>(
    /** The single character that selects it, matched case-insensitively. */
    val key: Char,
    /** What it does, shown in the prompt. */
    val label: String,
    /** What selecting it yields. */
    val value: T,
)

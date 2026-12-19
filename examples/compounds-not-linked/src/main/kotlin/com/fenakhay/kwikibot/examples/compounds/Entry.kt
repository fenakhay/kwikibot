package com.fenakhay.kwikibot.examples.compounds

/**
 * One listed term.
 *
 * @param term what dedupe and sorting work on.
 * @param raw what gets written back, indent prefix and inline modifiers included, so a term carrying a gloss
 *   survives a re-sort unchanged.
 * @param indent the sublist depth: the number of asterisks in a `* ` prefix. An indented item is a child of
 *   the one above it and must travel with it when the list is re-sorted.
 */
public data class Entry(val term: String, val raw: String, val indent: Int = 0)

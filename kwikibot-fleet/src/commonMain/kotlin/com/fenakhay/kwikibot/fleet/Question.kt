package com.fenakhay.kwikibot.fleet

/**
 * Something a run stopped to ask a person.
 *
 * @param title the question itself.
 * @param summary what saying yes does, and what saying no does.
 * @param diff what is about to change, as a unified diff, when there is one to show.
 */
public data class Question(val title: String, val summary: String = "", val diff: String? = null)

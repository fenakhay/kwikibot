package com.fenakhay.kwikibot.client.model

/** One of a project's most viewed pages over a day or a month. */
public data class TopPage(
    /** The page, as its full title with spaces. */
    val title: String,
    /** How many times it was viewed. */
    val views: Long,
    /** Its place in the ranking, from 1. */
    val rank: Int,
)

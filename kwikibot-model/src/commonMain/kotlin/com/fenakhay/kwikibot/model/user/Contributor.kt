package com.fenakhay.kwikibot.model.user

/** Someone who has edited a page. */
public data class Contributor(
    /** The account name. */
    val name: String,
    /** The account's id, zero where the wiki did not report one. */
    val id: Long,
)

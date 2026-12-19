package com.fenakhay.kwikibot.model.file

/** Where a file on a shared repository is used, on a wiki that is not the one holding it. */
public data class GlobalUsage(
    /** The database name of the wiki using it. */
    val wiki: String,
    /** The title of the page using the file, on that wiki. */
    val title: String,
    /** A link to that page, when the wiki supplied one. */
    val url: String? = null,
)

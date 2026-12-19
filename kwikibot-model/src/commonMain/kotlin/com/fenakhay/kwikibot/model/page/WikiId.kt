package com.fenakhay.kwikibot.model.page

import kotlin.jvm.JvmInline

/**
 * Which wiki something belongs to, by database name (`enwiktionary`, `commonswiki`).
 *
 * Carried on every page reference so a value taken from one wiki cannot be handed to another — the mistake
 * that turns a Commons lookup into an edit on the local wiki.
 */
@JvmInline
public value class WikiId(
    /** The wiki's database name, which is its identity across the whole Wikimedia fleet. */
    public val dbName: String
) {
    init {
        require(dbName.isNotBlank()) { "wiki id must not be blank" }
    }

    /** The database name itself, which is what logs and error messages should carry. */
    override fun toString(): String = dbName
}

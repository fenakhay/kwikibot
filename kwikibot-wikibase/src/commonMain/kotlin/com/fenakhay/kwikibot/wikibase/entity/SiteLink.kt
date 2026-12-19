package com.fenakhay.kwikibot.wikibase.entity

import com.fenakhay.kwikibot.wikibase.value.EntityId

/** A page on a wiki that an item is about. */
public data class SiteLink(
    /** The wiki's database name, `enwiktionary`. */
    val site: String,
    /** The page's title on that wiki. */
    val title: String,
    /** Marks on the link, such as the badge for a featured article. */
    val badges: List<EntityId> = emptyList(),
)

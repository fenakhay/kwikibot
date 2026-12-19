package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** What a category query should return. */
@MediaWikiParameter("query+categorymembers", "cmtype")
public enum class CategoryMemberType(internal val apiValue: String) {
    /** Ordinary pages, which is what a category usually means. */
    PAGE("page"),

    /** Subcategories, for walking a category tree. */
    SUBCATEGORY("subcat"),

    /** Files filed in the category. */
    FILE("file"),
}

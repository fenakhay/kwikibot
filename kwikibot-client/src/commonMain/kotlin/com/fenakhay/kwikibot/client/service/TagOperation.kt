package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** What [MetaService.manageTag] should do to a tag definition. */
@MediaWikiParameter("managetags", "operation")
public enum class TagOperation(internal val apiValue: String) {
    /** Define a new tag, which users may then apply. */
    CREATE("create"),

    /** Delete a tag and remove it from everything carrying it. */
    DELETE("delete"),

    /** Allow the tag to be applied again. */
    ACTIVATE("activate"),

    /** Stop the tag being applied, without touching what already carries it. */
    DEACTIVATE("deactivate"),
}

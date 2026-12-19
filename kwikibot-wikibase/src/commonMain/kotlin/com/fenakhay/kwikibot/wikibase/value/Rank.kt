package com.fenakhay.kwikibot.wikibase.value

/** How much weight a statement carries relative to others for the same property. */
public enum class Rank {
    /** The statement to use when only one is wanted. */
    PREFERRED,

    /** The default. */
    NORMAL,

    /** Known to be wrong or outdated, kept for the record. */
    DEPRECATED,
}

package com.fenakhay.kwikibot.client.service

/** What a purge did to one page, as [PageService.purgeResults] reports it. */
public enum class PurgeStatus {
    /** The page's cache was purged. */
    PURGED,

    /** The page exists but was not purged, as when the wiki limits how many purges an account may ask for. */
    NOT_PURGED,

    /** There is no such page. */
    MISSING,

    /** The title is not one a page can have. */
    INVALID,
}

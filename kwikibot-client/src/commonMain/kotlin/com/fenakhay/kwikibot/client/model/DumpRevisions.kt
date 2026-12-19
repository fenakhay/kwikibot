package com.fenakhay.kwikibot.client.model

/**
 * Which revisions of a page to read. A current-pages dump has one revision a page, which every choice reads
 * the same; they differ on a history dump, which holds a page's revisions oldest first.
 */
public enum class DumpRevisions {
    /** The first revision the dump gives for a page, which in a history dump is its oldest. */
    FIRST,

    /** The last revision the dump gives for a page, which in a history dump is its current one. */
    LATEST,

    /**
     * Every revision, each as a [DumpPage] of its own carrying the page's title, namespace, id and redirect,
     * in the order of the dump.
     */
    ALL,
}

package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.page.PageRef
import kotlin.time.Instant

/** One page in the new pages feed. */
public data class TriagePage(
    /** The page. */
    val page: PageRef,
    /** When it was created. */
    val created: Instant?,
    /** Who created it, absent when the account has been hidden. */
    val creator: String?,
    /** Whether the creator is a temporary account. */
    val creatorIsTemporary: Boolean,
    /** How far it has got through review, or `null` for a state this library does not know. */
    val status: TriageStatus?,
    /** Who last reviewed it, absent when it has not been, or the reviewer has been hidden. */
    val reviewer: String?,
    /** When its review state last changed. */
    val reviewUpdated: Instant?,
    /** Whether it is a redirect. */
    val isRedirect: Boolean,
    /** Whether nothing links to it, as PageTriage last counted. */
    val isOrphan: Boolean,
)

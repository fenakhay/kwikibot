package com.fenakhay.kwikibot.client.model

/** How long the new pages backlog is. */
public data class TriageStats(
    /** Articles waiting for review. */
    val unreviewedArticles: TriageBacklog,
    /** Redirects waiting for review. */
    val unreviewedRedirects: TriageBacklog,
    /** Drafts waiting for review, or `null` where the wiki does not review drafts in the feed. */
    val unreviewedDrafts: TriageBacklog?,
    /** Articles reviewed in the past week. */
    val reviewedArticles: Long,
    /** Redirects reviewed in the past week. */
    val reviewedRedirects: Long,
    /** Articles, reviewed or not, created by the accounts the stats were asked about. */
    val matching: Long,
)

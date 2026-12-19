import com.fenakhay.kwikibot.client.model.TriageStats as ClientTriageStats

/** How long the new pages backlog is. */
@JsExport
public class TriageStats internal constructor(private val stats: ClientTriageStats) {

    /** Articles waiting for review. */
    public val unreviewedArticles: TriageBacklog
        get() = TriageBacklog(stats.unreviewedArticles)

    /** Redirects waiting for review. */
    public val unreviewedRedirects: TriageBacklog
        get() = TriageBacklog(stats.unreviewedRedirects)

    /** Drafts waiting for review, or `null` where the wiki does not review drafts in the feed. */
    public val unreviewedDrafts: TriageBacklog?
        get() = stats.unreviewedDrafts?.let(::TriageBacklog)

    /** Articles reviewed in the past week. */
    public val reviewedArticles: Double
        get() = stats.reviewedArticles.toDouble()

    /** Redirects reviewed in the past week. */
    public val reviewedRedirects: Double
        get() = stats.reviewedRedirects.toDouble()

    /** Articles, reviewed or not, created by the accounts the stats were asked about. */
    public val matching: Double
        get() = stats.matching.toDouble()
}

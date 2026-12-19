import com.fenakhay.kwikibot.client.model.TopPage as ClientTopPage

/** One of a project's most viewed pages. */
@JsExport
public class TopPage internal constructor(private val page: ClientTopPage) {

    /** The page's full title. */
    public val title: String
        get() = page.title

    /** How many times it was viewed. */
    public val views: Double
        get() = page.views.toDouble()

    /** Its place in the ranking, from 1. */
    public val rank: Int
        get() = page.rank
}

import com.fenakhay.kwikibot.client.model.PageviewCount as ClientPageviewCount

/** The views of one page of a wiki. */
@JsExport
public class PagePageviews
internal constructor(
    /** The page, prefix included. */
    public val title: String,
    private val found: List<ClientPageviewCount>,
) {
    /** Its counts, oldest first; none when the API has no data for it. */
    public val counts: Array<PageviewCount>
        get() = found.map(::PageviewCount).toTypedArray()
}

import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.model.PageviewCount as ClientPageviewCount
import kotlin.js.Date

/** The views of one page, or of a whole project, over one hour, day or month. */
@JsExport
public class PageviewCount internal constructor(private val count: ClientPageviewCount) {

    /** When the hour, day or month counted starts. */
    public val timestamp: Date
        get() = dateOf(count.timestamp)

    /** How many times it was viewed. */
    public val views: Double
        get() = count.views.toDouble()

    /** The project, as the API names it, such as `"en.wikipedia"`. */
    public val project: String
        get() = count.project

    /** How the readers reached it. */
    public val access: PageviewAccess
        get() = count.access.argumentName().unsafeCast<PageviewAccess>()

    /** Who the readers were. */
    public val agent: PageviewAgent
        get() = count.agent.argumentName().unsafeCast<PageviewAgent>()

    /** How long the count covers. */
    public val granularity: PageviewGranularity
        get() = count.granularity.argumentName().unsafeCast<PageviewGranularity>()

    /** The page's full title, or `null` for a count of a whole project. */
    public val title: String?
        get() = count.title
}

import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.user.Contribution as ClientContribution

/** One edit by a user. */
@JsExport
public class Contribution
internal constructor(private val contribution: ClientContribution, private val namespaces: NamespaceMap) {

    /** The title of the page edited. */
    public val page: String
        get() = namespaces.format(contribution.page.title)

    /** The wiki's own id for that page, or `null` when the wiki did not say. */
    public val pageId: Double?
        get() = contribution.page.pageId?.value?.toDouble()

    /** The revision the edit produced. */
    public val revision: Revision
        get() = Revision(contribution.revision)

    /** Whether this edit created the page. */
    public val isNew: Boolean
        get() = contribution.isNew

    /** Whether it is still the page's newest revision. */
    public val isTop: Boolean
        get() = contribution.isTop

    /** How many bytes the page gained, negative for a removal. */
    public val sizeChange: Int
        get() = contribution.sizeChange
}

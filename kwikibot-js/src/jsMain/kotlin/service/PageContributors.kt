import com.fenakhay.kwikibot.model.user.Contributor as ClientContributor

/** Who has edited one page. */
@JsExport
public class PageContributors
internal constructor(
    /** The page. */
    public val title: String,
    private val found: List<ClientContributor>,
    /** How many edits came from addresses rather than accounts. */
    public val anonymous: Int,
) {
    /** The named accounts that have edited it. */
    public val users: Array<Contributor>
        get() = found.map(::Contributor).toTypedArray()
}

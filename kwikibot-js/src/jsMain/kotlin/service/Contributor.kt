import com.fenakhay.kwikibot.model.user.Contributor as ClientContributor

/** Someone who has edited a page. */
@JsExport
public class Contributor internal constructor(private val contributor: ClientContributor) {

    /** The account name. */
    public val name: String
        get() = contributor.name

    /** The account's id, `0` when the wiki did not report one. */
    public val id: Double
        get() = contributor.id.toDouble()
}

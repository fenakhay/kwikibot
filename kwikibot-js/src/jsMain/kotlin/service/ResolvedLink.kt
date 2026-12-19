import com.fenakhay.kwikibot.bindings.client.titleOf
import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.model.render.ResolvedLink as ClientResolvedLink

/** A link a page resolves to once its templates have expanded. */
@JsExport
public class ResolvedLink
internal constructor(private val link: ClientResolvedLink, private val wiki: ClientWiki) {

    /** Where it points. */
    public val page: String
        get() = wiki.titleOf(link.page)

    /** Whether that page exists. `false` is a red link. */
    public val exists: Boolean
        get() = link.exists
}

import com.fenakhay.kwikibot.model.page.InterwikiLink as ClientInterwikiLink

/** A link to another wiki through the interwiki map. */
@JsExport
public class InterwikiLink internal constructor(private val link: ClientInterwikiLink) {

    /** The interwiki prefix, `"w"` for Wikipedia. */
    public val prefix: String
        get() = link.prefix

    /** The title on the other wiki. */
    public val title: String
        get() = link.title

    /** The full URL, or `null` when the wiki did not say. */
    public val url: String?
        get() = link.url
}

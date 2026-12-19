import com.fenakhay.kwikibot.model.file.GlobalUsage as ClientGlobalUsage

/** Where a file on a shared repository is used, on another wiki. */
@JsExport
public class GlobalUsage internal constructor(private val usage: ClientGlobalUsage) {

    /** The database name of the wiki using it. */
    public val wiki: String
        get() = usage.wiki

    /** The title of the page using it, on that wiki. */
    public val title: String
        get() = usage.title

    /** A link to that page, or `null` when the wiki gave none. */
    public val url: String?
        get() = usage.url
}

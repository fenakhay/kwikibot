import com.fenakhay.kwikibot.client.model.MatrixWiki as ClientMatrixWiki

/** One wiki in the Wikimedia site matrix. */
@JsExport
public class MatrixWiki internal constructor(internal val wiki: ClientMatrixWiki) {

    /** The wiki's database name. */
    public val id: String
        get() = wiki.id.dbName

    /** Its canonical URL. */
    public val url: String
        get() = wiki.url

    /** The language code, or `null` for a wiki with no language of its own. */
    public val language: String?
        get() = wiki.language?.code

    /** The project, such as `"wiktionary"`, `"wikipedia"` or `"commons"`. */
    public val project: String?
        get() = wiki.project

    /** Whether it is closed to editing but still readable. */
    public val isClosed: Boolean
        get() = wiki.isClosed

    /** Whether it is private, so that a bot without an account cannot read it. */
    public val isPrivate: Boolean
        get() = wiki.isPrivate

    /** Where its API is, assuming Wikimedia's layout. */
    public val endpoint: Endpoint
        get() = Endpoint(wiki.endpoint)
}

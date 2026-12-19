import com.fenakhay.kwikibot.net.transport.ApiEndpoint

/** Where a wiki's API is. */
@JsExport
public class Endpoint internal constructor(internal val endpoint: ApiEndpoint) {

    /** The URL of `api.php`. */
    public val apiUrl: String
        get() = endpoint.apiUrl

    /** The host the wiki is on, such as `"en.wiktionary.org"`. */
    public val server: String
        get() = endpoint.server

    /** Where `api.php` is under the server, such as `"/w"`, or `""` when it is at the root. */
    public val scriptPath: String
        get() = endpoint.scriptPath

    /** Whether it speaks HTTPS. */
    public val secure: Boolean
        get() = endpoint.secure

    /** The URL of `index.php`, for permalinks and links a person follows. */
    public val indexUrl: String
        get() = endpoint.indexUrl

    /** The URL of the page [title], as it appears in a browser. */
    public fun articleUrl(title: String): String = endpoint.articleUrl(title)
}

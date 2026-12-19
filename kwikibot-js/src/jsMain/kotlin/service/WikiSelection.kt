/** Which wiki to work on unless a command says otherwise. */
@JsExport
public class WikiSelection(
    /** The language code of the wiki to work on; `"en"` unless given. */
    public val lang: String = "en",
    /** Its project family; `"wiktionary"` unless given. */
    public val family: String = "wiktionary",
    /** The host of a wiki outside Wikimedia's families, which [lang] and [family] then do not find. */
    public val server: String? = null,
    /** Where [server] keeps `api.php`; `"/w"` unless given. */
    public val scriptPath: String = "/w",
)

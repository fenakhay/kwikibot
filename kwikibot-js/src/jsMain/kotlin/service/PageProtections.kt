import com.fenakhay.kwikibot.model.edit.Protection as ClientProtection

/** The protections in force on one page. */
@JsExport
public class PageProtections
internal constructor(
    /** The page. */
    public val title: String,
    private val found: List<ClientProtection>,
) {
    /** Its protections. */
    public val protections: Array<Protection>
        get() = found.map(::Protection).toTypedArray()
}

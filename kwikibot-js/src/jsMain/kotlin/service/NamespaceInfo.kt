import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.model.title.NamespaceInfo as ClientNamespaceInfo

/** One namespace as a wiki describes it. */
@JsExport
public class NamespaceInfo internal constructor(internal val info: ClientNamespaceInfo) {

    /** Its number, which is its identity across wikis. */
    public val id: Int
        get() = info.id.id

    /** The English canonical name, such as `"Category"`, or `null` or `""` for the main namespace. */
    public val canonicalName: String?
        get() = info.canonicalName

    /** The wiki's own name for it, such as `"Kategoria"`. */
    public val localName: String?
        get() = info.localName

    /** Other accepted prefixes, such as `"WP"` for `"Wikipedia"`. */
    public val aliases: Array<String>
        get() = info.aliases.toTypedArray()

    /** How the first letter of a title here is treated: `"first-letter"` or `"case-sensitive"`. */
    public val case: TitleCase
        get() = info.case.argumentName().unsafeCast<TitleCase>()

    /** Whether a slash in a title makes a subpage here. */
    public val subpages: Boolean
        get() = info.subpages

    /** Every prefix that resolves to this namespace. */
    public val prefixes: Array<String>
        get() = info.prefixes.toTypedArray()
}

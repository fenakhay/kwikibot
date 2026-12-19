import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title.Local as ParsedLocalTitle

/** The namespaces of one wiki. */
@JsExport
public class Namespaces internal constructor(internal val namespaces: NamespaceMap) {

    /** All of them, ordered by number. */
    public val all: Array<NamespaceInfo>
        get() = namespaces.all.map(::NamespaceInfo).toTypedArray()

    /** The namespace numbered [id], or `null` when the wiki has none. */
    public fun get(id: Int): NamespaceInfo? = namespaces[Namespace(id)]?.let(::NamespaceInfo)

    /** The namespace [prefix] refers to, compared as MediaWiki does, or `null` when it names none. */
    public fun byPrefix(prefix: String): NamespaceInfo? = namespaces.byPrefix(prefix)?.let(::NamespaceInfo)

    /**
     * The local [title] with its namespace's name on this wiki, as MediaWiki displays it.
     *
     * @throws IllegalArgumentException when [title] is not local.
     */
    public fun format(title: Title): String {
        val local =
            requireNotNull(title.title as? ParsedLocalTitle) {
                "only a title of this wiki has a namespace to format: ${title.title}"
            }
        return namespaces.format(local)
    }
}

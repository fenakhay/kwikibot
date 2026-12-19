import com.fenakhay.kwikibot.model.title.Namespace as ClientNamespace

/** A namespace by its number, which is what identifies it on every wiki. */
@JsExport
public class Namespace(
    /** The number. */
    public val id: Int
) {
    private val namespace = ClientNamespace(id)

    /** Whether this is a talk namespace, which are the odd-numbered ones. */
    public val isTalk: Boolean
        get() = namespace.isTalk

    /** Whether it has no pages of its own in the database: `Media` and `Special`. */
    public val isVirtual: Boolean
        get() = namespace.isVirtual

    /** The number of its talk namespace, this one's when it is one, or `null` when it is virtual. */
    public val talkSpace: Int?
        get() = namespace.talkSpace?.id

    /** The number of its subject namespace, this one's when it is one, or `null` when it is virtual. */
    public val subjectSpace: Int?
        get() = namespace.subjectSpace?.id

    /** The number with a marker, `ns:14`. */
    override fun toString(): String = namespace.toString()
}

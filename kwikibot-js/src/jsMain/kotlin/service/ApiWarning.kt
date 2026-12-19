import com.fenakhay.kwikibot.protocol.ApiWarning as ClientApiWarning

/** A warning a wiki attached to an answer. */
@JsExport
public class ApiWarning internal constructor(internal val warning: ClientApiWarning) {

    /** The module that raised it. */
    public val module: String
        get() = warning.module

    /** What it says. */
    public val text: String
        get() = warning.text

    /** The wiki's code for it, or `null` when it gave none. */
    public val code: String?
        get() = warning.code

    /** Whether it says something the request used is deprecated. */
    public val isDeprecation: Boolean
        get() = warning.isDeprecation

    /** The warning as a line of text. */
    override fun toString(): String = warning.toString()
}

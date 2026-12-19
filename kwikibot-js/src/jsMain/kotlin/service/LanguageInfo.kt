import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.model.LanguageInfo as ClientLanguageInfo

/** What a wiki knows about a language. */
@JsExport
public class LanguageInfo internal constructor(private val info: ClientLanguageInfo) {

    /** The wiki's own code for it. */
    public val code: String
        get() = info.code.code

    /** The name in the wiki's content language, such as `"French"`. */
    public val name: String
        get() = info.name

    /** The name in the language itself, such as `"français"`. */
    public val autonym: String
        get() = info.autonym

    /** Which way it is written: `"left-to-right"` or `"right-to-left"`. */
    public val direction: TextDirection
        get() = info.direction.argumentName().unsafeCast<TextDirection>()

    /** The languages the wiki falls back to when this one has no translation, in order. */
    public val fallbacks: Array<String>
        get() = info.fallbacks.map { it.code }.toTypedArray()

    /** The IETF tag, which is not always the wiki's own code, or `null`. */
    public val bcp47: String?
        get() = info.bcp47
}

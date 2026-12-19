import com.fenakhay.kwikibot.wikitext.MagicWords as ClientMagicWords

/** Names a wiki recognises in `{{...}}`, each compared exactly or ignoring case. */
@JsExport
public class MagicWords internal constructor(internal val words: ClientMagicWords) {

    /** The names compared exactly. */
    public val caseSensitive: Array<String>
        get() = words.caseSensitive.toTypedArray()

    /** The names compared ignoring case. */
    public val caseInsensitive: Array<String>
        get() = words.caseInsensitive.toTypedArray()

    /** Whether [name] is one of them. */
    public fun has(name: String): Boolean = name in words
}

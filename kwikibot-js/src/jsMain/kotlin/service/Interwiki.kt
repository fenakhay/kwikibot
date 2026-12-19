import com.fenakhay.kwikibot.model.title.InterwikiMap

/** The interwiki prefixes a wiki recognises, such as `w`, `wikt` or `de`. */
@JsExport
public class Interwiki internal constructor(internal val interwiki: InterwikiMap) {

    /** Whether [prefix] is an interwiki prefix on this wiki rather than page text. */
    public fun has(prefix: String): Boolean = prefix in interwiki

    /** Whether [prefix] names this same wiki, and so resolves to a local page. */
    public fun isSelf(prefix: String): Boolean = interwiki.isSelf(prefix)
}

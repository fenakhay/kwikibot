import com.fenakhay.kwikibot.wikitext.CosmeticChanges as ClientCosmeticChanges
import com.fenakhay.kwikibot.wikitext.ParseOptions as ClientParseOptions

/** Tidying passes over a page. None is on by default: many wikis prohibit cosmetic-only edits. */
@JsExport
public class CosmeticChanges internal constructor(private val changes: ClientCosmeticChanges) {

    /** The page with every pass applied, in order. */
    public fun apply(code: Wikitext): Wikitext = Wikitext(changes.apply(code.markup))

    /**
     * The text with every pass applied, parsed the way a wiki with [options] reads it, when they are given.
     */
    public fun applyText(wikitext: String, options: ParseOptions? = null): String =
        changes.apply(wikitext, options?.options ?: ClientParseOptions.DEFAULT)

    /** Whether any pass would change the text, parsed the way a wiki with [options] reads it. */
    public fun wouldChange(wikitext: String, options: ParseOptions? = null): Boolean =
        changes.wouldChange(wikitext, options?.options ?: ClientParseOptions.DEFAULT)
}

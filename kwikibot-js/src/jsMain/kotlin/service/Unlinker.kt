import com.fenakhay.kwikibot.bot.fix.Unlinker as ClientUnlinker
import com.fenakhay.kwikibot.model.title.Title as ParsedTitle

/**
 * Removes links to one page, keeping the words that were linked, as before a page is deleted. `[[volcano]]`
 * becomes `volcano` and `[[volcano|volcanoes]]` becomes `volcanoes`, at any depth.
 */
@JsExport
public class Unlinker(
    /**
     * Whether the wiki capitalises the first letter of a title, as nearly every wiki but Wiktionary does;
     * true unless given. It decides whether `[[Volcano]]` and `[[volcano]]` are the same link.
     */
    capitalLinks: Boolean = true
) {
    private val unlinker = ClientUnlinker(capitalLinks)

    /** [wikitext] with every link to [target] replaced by the words it was showing. */
    public fun unlink(wikitext: String, target: Title): String = unlinker.unlink(wikitext, localOf(target))

    /** The page, already parsed, with every link to [target] replaced by the words it was showing. */
    public fun unlinkParsed(code: Wikitext, target: Title): Wikitext =
        Wikitext(unlinker.unlink(code.markup, localOf(target)))

    /** Whether [wikitext] links to [target]. */
    public fun linksTo(wikitext: String, target: Title): Boolean = unlinker.linksTo(wikitext, localOf(target))

    /** Whether the page, already parsed, links to [target]. */
    public fun linksToParsed(code: Wikitext, target: Title): Boolean =
        unlinker.linksTo(code.markup, localOf(target))

    private fun localOf(target: Title): ParsedTitle.Local =
        requireNotNull(target.title as? ParsedTitle.Local) { "'$target' is not a page of this wiki" }
}

import com.fenakhay.kwikibot.wikitext.CosmeticPass as ClientCosmeticPass

/**
 * One tidying pass over a page. Each is separate and named so a bot can choose, since what counts as tidy
 * differs between projects.
 */
@JsExport
public class CosmeticPass internal constructor(internal val pass: ClientCosmeticPass) {

    /** The page after this pass. */
    public fun apply(code: Wikitext): Wikitext = Wikitext(pass.apply(code.markup))
}

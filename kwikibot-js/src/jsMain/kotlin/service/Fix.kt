import com.fenakhay.kwikibot.bot.fix.Fix as ClientFix
import com.fenakhay.kwikibot.wikitext.ParseOptions as ClientParseOptions

/** A named bundle of replacements. */
@JsExport
public class Fix internal constructor(internal val fix: ClientFix) {

    /** How the fix is named on a command line. */
    public val name: String
        get() = fix.name

    /** What it does, shown when the fixes are listed. */
    public val description: String
        get() = fix.description

    /** The substitutions it makes, applied in order. */
    public val replacements: Array<Replacement>
        get() =
            fix.replacements
                .map { replacement ->
                    val plain: dynamic = js("({})")
                    plain.pattern = regExpOf(replacement.pattern)
                    plain.replacement = replacement.replacement
                    plain.unsafeCast<Replacement>()
                }
                .toTypedArray()

    /** Which text the replacements may touch. */
    public val scope: TextScopeOptions
        get() = textScopeOptions(fix.scope)

    /** [wikitext] with this fix applied, parsed as a wiki with [options] parses it, when given. */
    public fun apply(wikitext: String, options: ParseOptions? = null): String =
        fix.apply(wikitext, options?.options ?: ClientParseOptions.DEFAULT)

    /** The page, already parsed, with this fix applied. */
    public fun applyParsed(code: Wikitext): Wikitext = Wikitext(fix.apply(code.markup))

    /** Whether this fix would change [wikitext], parsed as a wiki with [options] parses it, when given. */
    public fun wouldChange(wikitext: String, options: ParseOptions? = null): Boolean =
        fix.wouldChange(wikitext, options?.options ?: ClientParseOptions.DEFAULT)
}

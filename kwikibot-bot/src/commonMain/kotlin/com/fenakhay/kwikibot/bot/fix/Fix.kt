package com.fenakhay.kwikibot.bot.fix

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.TextScope
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.ops.replaceText

/**
 * A named bundle of replacements.
 *
 * @param name how the fix is named on the command line.
 * @param description what it does, shown when the fixes are listed.
 * @param replacements the substitutions it makes, applied in order.
 * @param scope which text the replacements may touch. The default is prose, so a fix cannot rewrite a
 *   template parameter or the target of a link by accident — the mistake that turns a typo fix into a page
 *   move.
 */
public data class Fix(
    /** How the fix is named on the command line. */
    val name: String,
    /** What it does, shown when the fixes are listed. */
    val description: String,
    /** The substitutions it makes, applied in order. */
    val replacements: List<Replacement>,
    val scope: TextScope = TextScope.PROSE,
) {

    /** The page with this fix applied. */
    public fun apply(code: Markup): Markup =
        replacements.fold(code) { current, (pattern, replacement) ->
            current.replaceText(pattern, replacement, scope)
        }

    /** The wikitext with this fix applied. */
    public fun apply(wikitext: String): String = apply(wikitext, ParseOptions.DEFAULT)

    /** The wikitext with this fix applied, parsed the way a wiki with [options] parses it. */
    public fun apply(wikitext: String, options: ParseOptions): String =
        apply(Wikitext.parse(wikitext, options)).serialize()

    /** Whether this fix would change the page. */
    public fun wouldChange(wikitext: String): Boolean = apply(wikitext) != wikitext

    /** Whether this fix would change the page, parsed the way a wiki with [options] parses it. */
    public fun wouldChange(wikitext: String, options: ParseOptions): Boolean =
        apply(wikitext, options) != wikitext
}

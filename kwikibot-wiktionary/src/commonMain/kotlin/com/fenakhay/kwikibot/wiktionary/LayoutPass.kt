package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.polyglossa.Catalog

/**
 * One rule of English Wiktionary's entry layout, applied to an entry's sections.
 *
 * A pass hands back the section it was given when it has nothing to change, so a page already laid out right
 * comes back byte for byte.
 */
public fun interface LayoutPass {
    /** [entry], the whole page as an outline, laid out by this rule, with the languages of [catalog]. */
    public fun apply(entry: Section, catalog: Catalog): Section
}

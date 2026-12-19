package com.fenakhay.kwikibot.wikitext

/**
 * One tidying pass over a page.
 *
 * Each is separate and named so a caller can choose: what counts as tidy differs between projects, and a pass
 * that is right on Wikipedia can be wrong on Wiktionary.
 */
public fun interface CosmeticPass {

    /** The page after this pass. Returning the input unchanged means the pass found nothing. */
    public fun apply(code: Markup): Markup
}

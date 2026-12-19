package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.internal.Builder
import com.fenakhay.kwikibot.wikitext.internal.Tokenizer

/** Parses and serializes wikitext. */
public object Wikitext {

    /**
     * Parses [wikitext] into an editable tree, the way Wikimedia's wikis read it.
     *
     * Total: no input is rejected. Markup that does not parse — an unclosed template, a stray bracket — stays
     * literal text, which is what MediaWiki renders. However deeply the input nests, neither parsing it nor
     * anything done with the tree afterwards needs more of the thread's stack than a page nested a few levels
     * deep: below that, each keeps its place on a stack of its own, on the heap.
     */
    public fun parse(wikitext: String): Markup = parse(wikitext, ParseOptions.DEFAULT)

    /** Parses [wikitext] the way a wiki configured with [options] reads it. */
    public fun parse(wikitext: String, options: ParseOptions): Markup =
        Markup.owning(Builder(Tokenizer(options).tokenize(wikitext)).build())

    /**
     * Parses [wikitext], and checks that writing the tree back gives the same text.
     *
     * Every parse is meant to round-trip, and the parser is tested for it against a corpus of real pages and
     * a fuzzer. This checks one page, for a bot about to save an edit built on the tree.
     *
     * @throws WikitextRoundTripException naming the first offset that would change.
     */
    public fun parseExact(wikitext: String, options: ParseOptions = ParseOptions.DEFAULT): Markup {
        val markup = parse(wikitext, options)
        checkWritten(markup.serialize(), wikitext)
        return markup
    }

    /**
     * Checks that [written], a parsed page written back, is [wikitext], the page that was parsed.
     *
     * @throws WikitextRoundTripException naming the first offset where the two differ.
     */
    internal fun checkWritten(written: String, wikitext: String) {
        if (written == wikitext) return
        val offset =
            written
                .zip(wikitext)
                .indexOfFirst { [a, b] -> a != b }
                .let {
                    if (it < 0) minOf(written.length, wikitext.length) else it
                }
        throw WikitextRoundTripException(
            offset,
            "the parsed page would not write back as it was, from $offset",
        )
    }

    /** Whether [wikitext] parses into a tree that writes back unchanged. */
    public fun roundTrips(wikitext: String, options: ParseOptions = ParseOptions.DEFAULT): Boolean =
        parse(wikitext, options).serialize() == wikitext
}

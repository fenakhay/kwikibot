package com.fenakhay.kwikibot.wikitext

/** A parse that would not write back the text it was given, from [Wikitext.parseExact]. */
public class WikitextRoundTripException(
    /** The first offset where the text written back differs from the text parsed. */
    public val offset: Int,
    message: String,
) : IllegalStateException(message)

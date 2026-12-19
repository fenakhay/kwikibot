package com.fenakhay.kwikibot.model

import kotlin.time.Instant

/** A timestamp found in a signature, with the text it was written as. */
public data class SignatureTime(
    /** The moment the signature names, resolved out of its local zone. */
    val instant: Instant,
    /** The text that produced it, exactly as it appears on the page. */
    val text: String,
    /** Where it sits in the wikitext, so a caller can cut the thread at the right place. */
    val range: IntRange,
    /** The language whose format matched. */
    val language: String,
)

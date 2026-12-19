package com.fenakhay.kwikibot.wikitext.node

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.internal.Writer

/** One attribute of a tag, with the whitespace that surrounded it. */
public data class Attribute(
    /** The attribute name as written. */
    val name: Markup,
    /** Its value, absent for a bare attribute such as `nowrap`. */
    val value: Markup? = null,
    /** The quote character used, or `null` where the value was unquoted. */
    val quote: String? = null,
    /** The whitespace before the name, kept so the tag rebuilds byte for byte. */
    val padFirst: String = " ",
    /** The whitespace before the equals sign. */
    val padBeforeEq: String = "",
    /** The whitespace after the equals sign. */
    val padAfterEq: String = "",
) {
    /** This attribute as it was written, whitespace and quoting included. */
    public fun serialize(): String = Writer.write(this)
}

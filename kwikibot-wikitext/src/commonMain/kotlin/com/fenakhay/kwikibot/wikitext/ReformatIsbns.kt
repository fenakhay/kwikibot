package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.ops.replaceText

/**
 * Rewrites the ISBNs on a page.
 *
 * Two things, both optional, and neither of them hyphenation:
 *
 * - an ISBN whose check digit does not add up is left exactly as written, because it is a typo and a bot
 *   cannot know which digit was mistyped, and tidying a number that identifies nothing serves no purpose;
 * - a valid ten-digit ISBN can be converted to thirteen digits, which is what most projects asked for when
 *   the format changed. It keeps the hyphens or spaces it was written with, `978` taking the first of them,
 *   and an ISBN that already has thirteen digits is left as written.
 *
 * Only prose is touched: an ISBN inside a template parameter belongs to that template, and rewriting it can
 * change what the citation renders.
 */
public class ReformatIsbns(
    /** Whether to convert valid ten-digit ISBNs to the thirteen-digit form. */
    private val toIsbn13: Boolean = false
) : CosmeticPass {

    override fun apply(code: Markup): Markup {
        if (!toIsbn13) return code

        return code.replaceText(ISBN, TextScope.PROSE) { match ->
            val written = match.groupValues[1]
            val parsed = Isbn.parse(written)
            if (parsed == null || parsed.isIsbn13) match.value
            else match.value.removeSuffix(written) + thirteenDigits(written, parsed)
        }
    }

    private companion object {
        /**
         * [written], the ten-digit [isbn] as it appears on the page, as thirteen digits written the same way.
         */
        fun thirteenDigits(written: String, isbn: Isbn): String {
            val converted = isbn.toIsbn13().normalised
            val prefix = converted.dropLast(isbn.normalised.length)
            val separator = written.firstOrNull { it == '-' || it == ' ' }?.toString().orEmpty()
            return prefix + separator + written.dropLast(1) + converted.last()
        }

        /** `ISBN 0-19-853737-9`, as the magic link and the citation templates write it. */
        private val ISBN = Regex("""ISBN\s+([\dXx][\dXx\- ]{8,20}[\dXx])""")
    }
}

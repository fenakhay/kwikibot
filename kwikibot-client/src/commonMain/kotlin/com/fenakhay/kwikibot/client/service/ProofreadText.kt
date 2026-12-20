package com.fenakhay.kwikibot.client.service

/**
 * A page in the `Page:` namespace, split into the parts a bot edits separately.
 *
 * A Wikisource page is one scanned page of a book, and its wikitext has a fixed shape: a `<noinclude>` header
 * carrying the quality marker and running heads, the body, and a `<noinclude>` footer. Only the body is
 * transcluded into the book.
 *
 * The split matters because the parts have different owners. A bot fixing OCR touches the body; the quality
 * marker records who proofread the page and when, and rewriting it would claim their work. [serialize] puts
 * back exactly what it was given for the parts that were not changed.
 */
public data class ProofreadText(
    /** Everything inside the opening `<noinclude>`, after the quality marker. */
    val header: String,
    /** The transcribed text, which is what a reader of the book sees. */
    val body: String,
    /** Everything inside the closing `<noinclude>`. */
    val footer: String,
    /** How far the page has been proofread, absent where the wiki did not say. */
    val quality: ProofreadQuality? = null,
    /** Who last set the quality. Not to be rewritten by a bot: it is a claim about a person. */
    val proofreader: String? = null,
) {

    /** This page with a different body and everything else untouched. */
    public fun withBody(text: String): ProofreadText = copy(body = text)

    /**
     * The wikitext, with the quality marker rebuilt exactly as it was.
     *
     * A page that had no marker gets none: adding one would assert an unreviewed quality. A page with only a
     * body, which is how [parse] reads one not in the usual shape, is that body and nothing else.
     */
    public fun serialize(): String = buildString {
        if (header.isEmpty() && footer.isEmpty() && quality == null) {
            append(body)
            return@buildString
        }
        append("<noinclude>")
        if (quality != null) {
            append("<pagequality level=\"${quality.level}\" user=\"${proofreader.orEmpty()}\" />")
        }
        append(header)
        append("</noinclude>")
        append(body)
        append("<noinclude>")
        append(footer)
        append("</noinclude>")
    }

    /** Reading and rebuilding the three parts of a `Page:` page. */
    public companion object {

        /**
         * Reads the wikitext of a `Page:` page.
         *
         * A page not in this shape — hand-written, from a wiki without the extension, or with anything
         * [serialize] would not put back exactly, such as a marker with a level nobody knows — comes back as
         * all body. That reading loses nothing: rewriting the body then rewrites the whole page rather than
         * silently dropping part of it, and [serialize] gives back the page as it was.
         */
        public fun parse(wikitext: String): ProofreadText {
            val opening = OPENING.find(wikitext) ?: return ProofreadText("", wikitext, "")
            val closing =
                CLOSING.find(wikitext, startIndex = opening.range.last)
                    ?: run {
                        return ProofreadText("", wikitext, "")
                    }

            val quality = QUALITY.find(opening.groupValues[1])

            val parsed =
                ProofreadText(
                    header =
                        opening.groupValues[1].removeRange(
                            if (quality == null) IntRange.EMPTY else quality.range
                        ),
                    body = wikitext.substring(opening.range.last + 1, closing.range.first),
                    footer = closing.groupValues[1],
                    quality = quality?.let { ProofreadQuality.of(it.groupValues[1].toInt()) },
                    proofreader = quality?.let { it.groupValues[2].ifEmpty { null } },
                )
            return if (parsed.serialize() == wikitext) parsed else ProofreadText("", wikitext, "")
        }

        private val OPENING = Regex("""^<noinclude>([\s\S]*?)</noinclude>""")
        private val CLOSING = Regex("""<noinclude>([\s\S]*?)</noinclude>\s*$""")
        private val QUALITY = Regex("""<pagequality level="(\d)" user="([^"]*)"\s*/>""")
    }
}

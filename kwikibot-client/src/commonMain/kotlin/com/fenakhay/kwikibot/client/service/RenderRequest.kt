package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef

/**
 * What to parse, how, and which parts of the result to report.
 *
 * Either a saved [page], or unsaved [text] parsed as if it were at [context].
 *
 * @param page a saved page to parse.
 * @param text unsaved wikitext to parse.
 * @param context the title to parse [text] as, which decides what relative links and `PAGENAME` mean.
 * @param properties which parts of the result to report.
 * @param sandbox unsaved templates or modules to parse with.
 * @param revision the revision to parse [text] as, which `{{REVISIONID}}` and the like read. Without it, a
 *   text is parsed as a preview, which a module can tell. A saved page is parsed at its own.
 * @param parser which of the wiki's parsers to use, where it runs more than one. `null` leaves it to the
 *   wiki.
 */
public data class RenderRequest(
    val page: PageRef? = null,
    val text: String? = null,
    val context: PageRef? = null,
    val properties: Set<ParseProperty> = ParseProperty.CONTENTS,
    val sandbox: TemplateSandbox? = null,
    val revision: RevisionId? = null,
    val parser: Parser? = null,
) {
    init {
        require((page == null) != (text == null)) {
            "a request parses a saved page or a text, not both or neither"
        }
        require(text == null || context != null) { "a text needs a context to parse it as" }
        require(properties.isNotEmpty()) { "a parse needs at least one property" }
        require(revision == null || text != null) { "a saved page is parsed at its own revision" }
    }

    /** Requests for the two things a parse can be of. */
    public companion object {
        /** Parses the saved [page]. */
        public fun page(
            page: PageRef,
            properties: Set<ParseProperty> = ParseProperty.CONTENTS,
        ): RenderRequest = RenderRequest(page = page, properties = properties)

        /** Parses [text] as if it were saved at [context]. */
        public fun text(
            text: String,
            context: PageRef,
            properties: Set<ParseProperty> = ParseProperty.CONTENTS,
        ): RenderRequest = RenderRequest(text = text, context = context, properties = properties)
    }
}

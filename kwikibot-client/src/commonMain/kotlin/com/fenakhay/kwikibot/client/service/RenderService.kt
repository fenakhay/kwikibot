package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.render.ParsedPage
import com.fenakhay.kwikibot.model.render.RenderedSection

/**
 * The wiki's own view of a page: what it renders, and what it resolves to.
 *
 * Everything here goes through `action=parse`, the only way to ask the wiki about wikitext it has not been
 * given to save. That is what makes it worth having beside the library's own parser in `kwikibot-wikitext`:
 * the local parser reads the text as written and puts it back byte for byte, while this reports what the wiki
 * produced from it, templates and all.
 *
 * Reached as `wiki.renderer`. Not `wiki.parse`, which parses a title.
 */
public interface RenderService {

    /**
     * The headings of a page, in the order they appear.
     *
     * [RenderedSection.index] is what an edit takes as its section, so this is the step before editing one
     * section of a page rather than the whole of it.
     */
    public suspend fun sections(page: PageRef): List<RenderedSection>

    /** The rendered HTML of a saved page. */
    public suspend fun render(page: PageRef): String

    /**
     * The rendered HTML of wikitext that has not been saved.
     *
     * @param wikitext the text to render, which need not be saved anywhere.
     * @param context the title to parse as, which decides what relative links and magic words such as
     *   `PAGENAME` resolve to.
     */
    public suspend fun renderText(wikitext: String, context: PageRef): String

    /**
     * What a saved page resolves to: its links, templates, categories, files and external URLs.
     *
     * @param page the saved page to read.
     * @param properties which of them to ask for. Asking for fewer is cheaper.
     */
    public suspend fun resolve(
        page: PageRef,
        properties: Set<ParseProperty> = ParseProperty.CONTENTS,
    ): ParsedPage

    /**
     * What unsaved wikitext would resolve to, without saving it.
     *
     * The question a bot wants answered before it edits: whether the new text links where it should, and
     * whether any of those links would be red.
     */
    public suspend fun resolveText(
        wikitext: String,
        context: PageRef,
        properties: Set<ParseProperty> = ParseProperty.CONTENTS,
    ): ParsedPage

    /**
     * Parses what [request] names and reports the parts it asks for, all in one request.
     *
     * The general form of the methods above, and the one way to parse with a [TemplateSandbox]: a template or
     * module under development, tried against real pages before it is saved. Asking for [ParseProperty.TEXT]
     * and [ParseProperty.CATEGORIES] together gets the HTML and the categories from one parse.
     *
     * An implementation that does not override this answers through [resolve] and [resolveText], and refuses
     * a sandbox, a revision and a choice of parser.
     */
    public suspend fun parse(request: RenderRequest): ParsedPage {
        check(request.sandbox == null && request.revision == null && request.parser == null) {
            "this RenderService cannot parse with a sandbox, a revision or a chosen parser"
        }
        val page = request.page
        return if (page != null) {
            resolve(page, request.properties)
        } else {
            resolveText(request.text.orEmpty(), checkNotNull(request.context), request.properties)
        }
    }
}

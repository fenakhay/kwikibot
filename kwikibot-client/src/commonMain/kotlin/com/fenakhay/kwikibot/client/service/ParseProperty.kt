package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** A part of a parse result, named as `action=parse` names it. */
@MediaWikiParameter("parse", "prop")
public enum class ParseProperty(internal val apiValue: String) {
    /** The rendered HTML. */
    TEXT("text"),

    /**
     * The headings, each carrying the index an edit takes.
     *
     * Asked for as [TOC_DATA] is, so it goes on working once a wiki removes `sections`.
     */
    @Deprecated(
        "MediaWiki 1.46 (T319141) deprecated parse prop=sections; use TOC_DATA. " +
            "Deprecated since kwikibot 1.2.0.",
        ReplaceWith("ParseProperty.TOC_DATA", "com.fenakhay.kwikibot.client.service.ParseProperty"),
    )
    SECTIONS("sections"),

    /** Pages the text links to, each saying whether it exists. */
    LINKS("links"),

    /** Templates it transcludes, after expansion rather than as written. */
    TEMPLATES("templates"),

    /** Categories it files itself under. */
    CATEGORIES("categories"),

    /** Files it uses. */
    IMAGES("images"),

    /** External URLs it points at. */
    EXTERNAL_LINKS("externallinks"),

    /**
     * How much of each parser limit the parse used: Lua time and memory, expensive functions, expansion size.
     * Arrives in [com.fenakhay.kwikibot.model.render.ParsedPage.limitReport].
     */
    LIMIT_REPORT("limitreportdata"),

    /**
     * The headings, each carrying the index an edit takes, read from the table of contents.
     *
     * Sent as `tocdata` where the wiki has it, which is MediaWiki 1.43.6, 1.44.3, 1.45 and later, and as
     * `sections` where it does not. Either way the headings arrive in
     * [com.fenakhay.kwikibot.model.render.ParsedPage.sections].
     */
    TOC_DATA("tocdata");

    /** The groupings worth asking for as a set. */
    public companion object {
        /** What a page points at, which is what a bot checking its own edit usually wants. */
        public val CONTENTS: Set<ParseProperty> = setOf(LINKS, TEMPLATES, CATEGORIES, IMAGES, EXTERNAL_LINKS)

        /** Everything this service models, leaving out the entries kept only for compatibility. */
        @Suppress("DEPRECATION") public val ALL: Set<ParseProperty> = entries.toSet() - SECTIONS
    }
}

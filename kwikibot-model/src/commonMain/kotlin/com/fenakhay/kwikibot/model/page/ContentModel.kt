package com.fenakhay.kwikibot.model.page

import kotlin.jvm.JvmInline

/** The content model of a page, as MediaWiki names it. */
@JvmInline
public value class ContentModel(
    /** MediaWiki's own name for the model, which is case-sensitive. */
    public val id: String
) {

    /** Whether this is wikitext, the only model the wikitext tooling can edit. */
    public val isWikitext: Boolean
        get() = id == WIKITEXT.id

    /** The model name as the API spells it. */
    override fun toString(): String = id

    /** The models a Wikimedia wiki carries out of the box. A wiki may define others. */
    public companion object {
        /** Ordinary page content, and the only model the wikitext tooling understands. */
        public val WIKITEXT: ContentModel = ContentModel("wikitext")
        /** Structured data pages, such as those the JsonConfig extension serves. */
        public val JSON: ContentModel = ContentModel("json")
        /** User and site stylesheets. */
        public val CSS: ContentModel = ContentModel("css")
        /** User and site scripts. */
        public val JAVASCRIPT: ContentModel = ContentModel("javascript")
        /** Lua modules, which templates call into. */
        public val SCRIBUNTO: ContentModel = ContentModel("Scribunto")
        /** TemplateStyles sheets, stripped of anything a page should not be able to do. */
        public val SANITIZED_CSS: ContentModel = ContentModel("sanitized-css")
        /** Plain text, stored and rendered without wiki markup. */
        public val TEXT: ContentModel = ContentModel("text")
    }
}

package com.fenakhay.kwikibot.bot.run

/** The edit a bot decided to make to one page. */
public data class Edit(
    /** The new text: of the whole page, or of [section] when one is named. */
    val text: String,
    /** The edit summary, which is what a watchlist reader sees. */
    val summary: String,
    /** Whether to mark it minor. */
    val minor: Boolean = false,
    /**
     * Change tags to mark the edit with. Each must be one the wiki has defined for manual use, through
     * Special:Tags or `action=managetags`.
     */
    val tags: List<String> = emptyList(),
    /**
     * The section [text] replaces, by the index `RenderService.sections` reports, or `"new"` to add one with
     * the summary as its heading. `null`, the default, replaces the whole page.
     *
     * A section edit is always sent, since only the wiki can say whether it changes the page.
     */
    val section: String? = null,
    /**
     * Whether the page must not exist yet, so the edit is refused rather than overwriting one created in the
     * meantime. Set on every edit [BotRunBuilder.createMissing] makes.
     */
    val createOnly: Boolean = false,
)

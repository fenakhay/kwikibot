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
     * [sectionTitle] as its heading, or the summary when there is none. `null`, the default, replaces the
     * whole page.
     *
     * A section edit is always sent, since only the wiki can say whether it changes the page, and no guard
     * checks it, since a guard compares whole pages.
     */
    val section: String? = null,
    /**
     * Whether the page must not exist yet, so the edit is refused rather than overwriting one created in the
     * meantime. Set on every edit [BotRunBuilder.createMissing] makes.
     */
    val createOnly: Boolean = false,
    /**
     * The heading of a new section, for a [section] of `"new"`, so [summary] can say something else. `null`,
     * the default, makes the summary the heading.
     */
    @IntroducedAt("1.6.0") val sectionTitle: String? = null,
    /**
     * Whether to flag the edit as a bot's, which hides it from those who hide bot edits. `null`, the default,
     * flags it when the account may; `false` shows it to everyone, as a message delivered to talk pages
     * should be.
     */
    @IntroducedAt("1.6.0") val bot: Boolean? = null,
    /**
     * The guards this edit is checked by, in place of the run's [BotRunBuilder.guards]: [EditGuards.NONE] for
     * an edit meant to empty a page, or stricter ones for one that must not. `null`, the default, uses the
     * run's.
     */
    @IntroducedAt("1.6.0") val guards: EditGuards? = null,
) {
    init {
        require(sectionTitle == null || section == "new") {
            "a section title is for a new section; set section to \"new\""
        }
    }
}

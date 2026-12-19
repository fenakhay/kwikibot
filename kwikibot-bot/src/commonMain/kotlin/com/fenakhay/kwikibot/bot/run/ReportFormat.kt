package com.fenakhay.kwikibot.bot.run

/** The markup a [RunReport] is written in. */
public enum class ReportFormat {
    /** MediaWiki markup, to be saved on a wiki page, as a bot-approval request asks for its trial edits. */
    WIKITEXT,

    /** Markdown as GitHub and GitLab render it, for an issue or a pull request. */
    MARKDOWN,

    /** One HTML file with its styles inside it, to open in a browser. */
    HTML;

    /** The format a report file is written in, judged by its name. */
    public companion object {
        /**
         * The format a file called [name] is written in, by its extension: `.wiki` and `.txt` for [WIKITEXT],
         * `.md` for [MARKDOWN], `.html` and `.htm` for [HTML], in any case. `null` for any other name.
         */
        public fun forFile(name: String): ReportFormat? =
            when (name.substringAfterLast('.', "").lowercase()) {
                "wiki",
                "txt" -> WIKITEXT
                "md" -> MARKDOWN
                "html",
                "htm" -> HTML
                else -> null
            }
    }
}

package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.bot.source.PageSourceSpec
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

/**
 * What every line in `kwikibot shell` runs against: its members are in scope without a name.
 *
 * A line cannot suspend, so [await] runs what does and waits for it, and the helpers here wait for what they
 * read.
 *
 * ```
 * kwikibot> text("volcano").lines().first()
 * kwikibot> await { users.contributions("FenaBot").first() }
 * ```
 *
 * @param wiki the wiki the shell is logged in to.
 * @param options the common flags it was started with.
 * @param config the configuration it started from.
 */
public class ShellContext(
    public val wiki: Wiki,
    public val options: CommonOptions,
    public val config: BotConfig,
) {

    /** Runs [block] on [wiki] and waits for what it gives. */
    public fun <T> await(block: suspend Wiki.() -> T): T = runBlocking { wiki.block() }

    /** The page called [title] on [wiki]. */
    public fun ref(title: String): PageRef = wiki.ref(title)

    /** The page called [title] as the wiki has it, or `null` when there is none. */
    public fun page(title: String): PageContent? = await { pages.content(ref(title)) }

    /**
     * The wikitext of the page called [title].
     *
     * @throws IllegalStateException when there is no such page.
     */
    public fun text(title: String): String =
        checkNotNull(page(title)) { "there is no page called $title" }.text

    /** [text] parsed as wikitext. */
    public fun parse(text: String): Markup = Wikitext.parse(text)

    /** The first [limit] pages [source] names, such as `cat:English lemmas` or `transcludes:Template:IPA`. */
    public fun list(source: String, limit: Int = DEFAULT_LIMIT): List<PageRef> = await {
        PageSourceSpec.parse(source).pages(this).take(limit).toList()
    }

    /** A unified diff from [before] to [after]. */
    public fun diff(before: String, after: String): String = Diffs.unified(before, after, "page")

    private companion object {
        const val DEFAULT_LIMIT = 20
    }
}

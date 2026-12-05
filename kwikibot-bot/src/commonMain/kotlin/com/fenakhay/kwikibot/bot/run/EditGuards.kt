package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.ops.categoryNames

/**
 * Checks an edit must pass before a run saves it, for the transform that goes wrong on a page nobody looked
 * at: none is on unless asked for.
 *
 * An edit a guard stops fails its page with [GuardTripped], so it is in the report's problems and
 * `--retry-failures` comes back to it once the transform is fixed. A dry run checks too, so the report of a
 * trial shows what the guards would stop. Section edits and pages created are not checked, since there is no
 * whole page before them to compare with.
 *
 * Turned on in code, with `guards = EditGuards.ALL`; from the command line, with `--guard all` or `--guard
 * shrink=0.2,categories`; or in `kwikibot.toml`, with `guards = "all"` under `[run]`.
 *
 * @param shrink the most of the page an edit may take away, as a share of its length: `0.3` stops an edit
 *   that leaves less than 70% of it. `null` lets an edit take away anything.
 * @param blanking whether an edit may not leave the page empty.
 * @param categories whether an edit may not take the page out of a category it was in.
 * @param balance whether an edit must leave as many `{{`, `[[` and `{|` open, net of their closings, as there
 *   were, so a template, link or table it cut in half stops it.
 * @param categoryPrefixes the names of the category namespace; a run on a wiki adds the wiki's own.
 */
public data class EditGuards(
    val shrink: Double? = null,
    val blanking: Boolean = false,
    val categories: Boolean = false,
    val balance: Boolean = false,
    val categoryPrefixes: Set<String> = setOf("Category"),
) {
    init {
        require(shrink == null || shrink in 0.0..1.0) {
            "a guard on shrinking needs a share from 0 to 1: $shrink"
        }
    }

    /** Whether any guard is on. */
    public val active: Boolean
        get() = shrink != null || blanking || categories || balance

    /** Why an edit from [before] to [after] may not be saved, or `null` when every guard lets it through. */
    public fun check(before: String, after: String): GuardTripped? =
        blanked(before, after)
            ?: shrunk(before, after)
            ?: uncategorized(before, after)
            ?: unbalanced(before, after)

    private fun blanked(before: String, after: String): GuardTripped? =
        if (blanking && before.isNotBlank() && after.isBlank())
            GuardTripped(BLANKING, "the edit empties the page")
        else null

    private fun shrunk(before: String, after: String): GuardTripped? {
        val most = shrink ?: return null
        if (before.isEmpty() || after.length >= before.length) return null
        val share = 1.0 - after.length.toDouble() / before.length
        if (share <= most) return null
        return GuardTripped(
            SHRINK,
            "the edit takes away ${percent(share)} of the page, more than ${percent(most)}",
        )
    }

    private fun uncategorized(before: String, after: String): GuardTripped? {
        if (!categories) return null
        val kept = Wikitext.parse(after).categoryNames(categoryPrefixes).toSet()
        val lost = Wikitext.parse(before).categoryNames(categoryPrefixes).filter { it !in kept }.distinct()
        if (lost.isEmpty()) return null
        return GuardTripped(CATEGORIES, "the edit takes the page out of ${lost.joinToString()}")
    }

    private fun unbalanced(before: String, after: String): GuardTripped? {
        if (!balance) return null
        for ([open, close] in PAIRS) {
            if (open(before, open, close) != open(after, open, close)) {
                return GuardTripped(BALANCE, "the edit leaves $open and $close unbalanced")
            }
        }
        return null
    }

    /** Reading guards from their names. */
    public companion object {
        /** No guard on: every edit goes through, as it does unless guards are asked for. */
        public val NONE: EditGuards = EditGuards()

        /** The share of a page [ALL] lets an edit take away. */
        public const val DEFAULT_SHRINK: Double = 0.3

        /** Every guard on, shrinking stopped past [DEFAULT_SHRINK]. */
        public val ALL: EditGuards =
            EditGuards(DEFAULT_SHRINK, blanking = true, categories = true, balance = true)

        private const val SHRINK = "shrink"
        private const val BLANKING = "blanking"
        private const val CATEGORIES = "categories"
        private const val BALANCE = "balance"
        private val PAIRS = listOf("{{" to "}}", "[[" to "]]", "{|" to "|}")

        /**
         * The guards [spec] names: `all`, or a comma-separated list of `shrink`, `shrink=0.2`, `blanking`,
         * `categories` and `balance`.
         *
         * @throws IllegalArgumentException for a name it does not know or a share it cannot read.
         */
        public fun parse(spec: String): EditGuards =
            spec
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .fold(NONE) { guards, part ->
                    val name = part.substringBefore('=').trim()
                    val value = part.substringAfter('=', "").trim()
                    when (name) {
                        "all" -> ALL.copy(categoryPrefixes = guards.categoryPrefixes)
                        SHRINK -> guards.copy(shrink = if (value.isEmpty()) DEFAULT_SHRINK else share(value))
                        BLANKING -> guards.copy(blanking = true)
                        CATEGORIES -> guards.copy(categories = true)
                        BALANCE -> guards.copy(balance = true)
                        else ->
                            throw IllegalArgumentException(
                                "no guard called $name: name all, or some of " +
                                    "shrink, blanking, categories and balance"
                            )
                    }
                }

        private fun share(value: String): Double =
            value.toDoubleOrNull()?.takeIf { it in 0.0..1.0 }
                ?: throw IllegalArgumentException(
                    "shrink needs a share from 0 to 1, such as shrink=0.2, not $value"
                )

        private fun open(text: String, open: String, close: String): Int =
            count(text, open) - count(text, close)

        private fun count(text: String, of: String): Int {
            var count = 0
            var at = text.indexOf(of)
            while (at >= 0) {
                count++
                at = text.indexOf(of, at + of.length)
            }
            return count
        }

        private fun percent(share: Double): String = "${(share * PERCENT).toInt()}%"

        private const val PERCENT = 100
    }
}

/**
 * An edit an [EditGuards] guard stopped.
 *
 * @property guard the guard that stopped it: `shrink`, `blanking`, `categories` or `balance`.
 * @param message why it stopped the edit.
 */
public class GuardTripped(public val guard: String, message: String) :
    IllegalStateException("guard $guard: $message")

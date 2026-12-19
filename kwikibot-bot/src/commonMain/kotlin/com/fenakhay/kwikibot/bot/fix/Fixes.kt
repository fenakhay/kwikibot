package com.fenakhay.kwikibot.bot.fix

/**
 * The fixes a bot can be pointed at by name.
 *
 * Only fixes that hold for wikitext generally are registered here. Per-language typo lists are left to the
 * bot that maintains them, since whether a string is a typo depends on the wiki's language; [register] adds
 * them.
 */
public object Fixes {

    private val registry = mutableMapOf<String, Fix>()

    /**
     * Three or more spaces between words, reduced to one.
     *
     * Prose only: runs of spaces lay out tables and indent lists.
     */
    public val EXTRA_SPACES: Fix =
        Fix(
            name = "extra-spaces",
            description = "Collapse runs of spaces inside a line",
            replacements = listOf(Replacement(Regex("""(?<=\S) {2,}(?=\S)"""), " ")),
        )

    /**
     * An ISO date range written with a hyphen, given an en dash.
     *
     * `1990-1995` between digits only. A hyphen elsewhere is a hyphen.
     */
    public val DATE_RANGES: Fix =
        Fix(
            name = "date-ranges",
            description = "Use an en dash between years in a range",
            replacements = listOf(Replacement(Regex("""(?<=\b\d{4})-(?=\d{4}\b)"""), "–")),
        )

    /**
     * Three dots given the ellipsis character.
     *
     * Four or more are left alone: they usually mark an ellipsis of omission with its own convention.
     */
    public val ELLIPSIS: Fix =
        Fix(
            name = "ellipsis",
            description = "Use the ellipsis character for exactly three dots",
            replacements = listOf(Replacement(Regex("""(?<!\.)\.{3}(?!\.)"""), "…")),
        )

    /** Every fix this library ships, plus any that were registered. */
    public val all: Map<String, Fix>
        get() = registry.toMap()

    /** The fix of this name, or `null`. */
    public operator fun get(name: String): Fix? = registry[name]

    /** Adds a fix, replacing one of the same name. */
    public fun register(fix: Fix) {
        registry[fix.name] = fix
    }

    /**
     * The fixes named, in the order named.
     *
     * @throws IllegalArgumentException naming the ones that exist, since a mistyped fix that silently does
     *   nothing looks exactly like a fix that found nothing to do.
     */
    public fun named(names: List<String>): List<Fix> = names.map { name ->
        requireNotNull(registry[name]) {
            "unknown fix '$name'; available: ${registry.keys.sorted().joinToString(", ")}"
        }
    }

    init {
        listOf(EXTRA_SPACES, DATE_RANGES, ELLIPSIS).forEach { register(it) }
    }
}

package com.fenakhay.kwikibot.model.user

/**
 * Whether a wiki auto-creates temporary accounts, and how their names are shaped.
 *
 * Reported by `siprop=autocreatetempuser`. The patterns are the wiki's own — `~2$1` on Wikimedia wikis, where
 * `$1` stands for the rest of the name — so a bare username from a recent change or a signature can be
 * classified without hardcoding a shape that differs per wiki.
 */
public data class TempAccountConfig(
    /** Whether the wiki auto-creates temporary accounts at all. */
    val enabled: Boolean = false,
    /** Name patterns, each with `$1` marking where the variable part goes. */
    val matchPatterns: List<String> = emptyList(),
) {

    /** Whether [name] is a temporary account on this wiki. */
    public fun matches(name: String): Boolean =
        enabled && matchPatterns.any { pattern -> name.fitsPattern(pattern) }

    /**
     * Whether this name fits [pattern], whose placeholder stands for a part that must not be empty: the
     * pattern's fixed text alone is somebody else's account name.
     */
    private fun String.fitsPattern(pattern: String): Boolean {
        val marker = pattern.indexOf(PLACEHOLDER)
        if (marker < 0) return this == pattern

        val prefix = pattern.take(marker)
        val suffix = pattern.drop(marker + PLACEHOLDER.length)

        return length > prefix.length + suffix.length && startsWith(prefix) && endsWith(suffix)
    }

    /** The configuration a wiki without temporary accounts has. */
    public companion object {
        private const val PLACEHOLDER = "$1"

        /** A wiki that does not auto-create temporary accounts. */
        public val DISABLED: TempAccountConfig = TempAccountConfig()
    }
}

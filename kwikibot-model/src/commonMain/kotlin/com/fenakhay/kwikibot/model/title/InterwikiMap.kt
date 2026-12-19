package com.fenakhay.kwikibot.model.title

/**
 * The interwiki prefixes a wiki recognises (`w`, `wikt`, `de`, `commons`, …).
 *
 * A recognised prefix means the target is not a page on this wiki — the distinction that keeps a bot from
 * editing the wrong project.
 *
 * @param prefixes every interwiki prefix the wiki accepts.
 * @param selfPrefixes prefixes pointing back at this same wiki, such as `wikt:` and `en:` on en.wiktionary.
 *   MediaWiki strips those and resolves the rest as an ordinary local title, so `wikt:volcano` is the page
 *   `volcano` rather than a link to another project.
 */
public class InterwikiMap(
    prefixes: Collection<String>,
    selfPrefixes: Collection<String> = emptyList(),
) {

    private val prefixes: Set<String> = prefixes.mapTo(HashSet(), ::normalize)

    private val selfPrefixes: Set<String> = selfPrefixes.mapTo(HashSet(), ::normalize)

    /** Whether [prefix] is an interwiki prefix on this wiki rather than page text. */
    public operator fun contains(prefix: String): Boolean = normalize(prefix) in prefixes

    /** Whether [prefix] names this same wiki, and should therefore be stripped. */
    public fun isSelf(prefix: String): Boolean = normalize(prefix) in selfPrefixes

    private fun normalize(raw: String): String = raw.replace('_', ' ').trim().lowercase()

    /** The map to use where a wiki's own interwiki table has not been read. */
    public companion object {
        /** No interwiki prefixes — every prefix is treated as a namespace or page text. */
        public val EMPTY: InterwikiMap = InterwikiMap(emptyList())
    }
}

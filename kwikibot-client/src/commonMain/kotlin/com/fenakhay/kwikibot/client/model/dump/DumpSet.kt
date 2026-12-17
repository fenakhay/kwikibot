package com.fenakhay.kwikibot.client.model.dump

/**
 * Which of Wikimedia's dumps of a wiki: one of the content exports, or one of the legacy XML dumps that carry
 * on.
 *
 * The two families are published differently. A [content export][Export] lives under
 * `/other/<dataset>/<wiki>/<YYYY-MM-DD>/xml/bzip2/`, is checked by SHA-256, and is ready once its
 * `SHA256SUMS` file appears. A [legacy dump][Legacy] lives under `/<wiki>/<YYYYMMDD>/`, is checked by SHA-1,
 * and is ready once its job in `dumpstatus.json` is `done`. Both hold the same XML, which
 * [XmlDump][com.fenakhay.kwikibot.client.model.XmlDump] reads.
 *
 * The interface is sealed, so a third family can only come with a major release. A `when` over one family's
 * entries should keep an `else` all the same, in case Wikimedia adds one.
 */
public sealed interface DumpSet {

    /** How this set is named on the command line and in page sources: `current`, `articles`. */
    public val id: String

    /**
     * Wikimedia's MediaWiki Content File Exports, published monthly per wiki as of 00:00 UTC on the 1st and
     * made public about a week later.
     */
    public enum class Export(internal val dataset: String) : DumpSet {
        /** The current revision of every page in every namespace, `mediawiki_content_current`. */
        CURRENT("mediawiki_content_current"),

        /** Every revision of every page, `mediawiki_content_history`. */
        HISTORY("mediawiki_content_history");

        override val id: String
            get() = name.lowercase()
    }

    /**
     * The legacy XML dumps Wikimedia keeps publishing after the rest end in January 2027: the content
     * namespaces' current revisions, alone or as a multistream file with an index of where each page is.
     *
     * @property job the `dumpstatus.json` job that holds the whole dump as one file on a large wiki.
     * @property parts the job that holds it in parts there, and as one file on a small wiki, which has no
     *   recombining job.
     */
    public enum class Legacy(internal val job: String, internal val parts: String) : DumpSet {
        /** Articles, templates, modules and the other content namespaces, `pages-articles`. */
        ARTICLES("articlesdumprecombine", "articlesdump"),

        /**
         * The same pages as [ARTICLES] in a multistream file, with an index that finds a page by its title or
         * id without reading the whole dump, `pages-articles-multistream`.
         */
        MULTISTREAM("articlesmultistreamdumprecombine", "articlesmultistreamdump");

        override val id: String
            get() = name.lowercase()
    }

    /** Every set, and finding one by its [id]. */
    public companion object {
        /** Every set, the content exports first. */
        public val entries: List<DumpSet> = Export.entries + Legacy.entries

        /** The set whose [id] is [id], ignoring case, or `null` when there is none. */
        public fun of(id: String): DumpSet? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

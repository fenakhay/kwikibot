package com.fenakhay.kwikibot.model.title

import com.fenakhay.kwikibot.model.WikiError

/**
 * The namespaces of one wiki, indexed for prefix lookup.
 *
 * Prefix matching follows MediaWiki: underscores are equivalent to spaces, surrounding whitespace is ignored,
 * and the comparison is case-insensitive.
 */
public class NamespaceMap(namespaces: Collection<NamespaceInfo>) {

    private val byId: Map<Int, NamespaceInfo> = namespaces.associateBy { it.id.id }

    private val byPrefix: Map<String, NamespaceInfo> = buildMap {
        for (ns in namespaces) {
            for (prefix in ns.prefixes) {
                put(normalizePrefix(prefix), ns)
            }
        }
    }

    /** All namespaces, ordered by number. */
    public val all: List<NamespaceInfo> = namespaces.sortedBy { it.id.id }

    /** What the wiki says about a namespace, or `null` if it has no such namespace. */
    public operator fun get(namespace: Namespace): NamespaceInfo? = byId[namespace.id]

    /** The namespace a title prefix refers to, or `null` if the prefix names none. */
    public fun byPrefix(prefix: String): NamespaceInfo? = byPrefix[normalizePrefix(prefix)]

    /**
     * Renders a local title with its namespace prefix, as MediaWiki would display it.
     *
     * @throws WikiError.Page.BadTitle if this wiki has no namespace [title] is in, or one with no name:
     *   written without a prefix, the title would name a page in the main namespace instead.
     */
    public fun format(title: Title.Local): String {
        val base = if (title.namespace == Namespace.MAIN) title.text else "${prefix(title)}:${title.text}"
        val fragment = title.fragment
        return if (fragment == null) base else "$base#$fragment"
    }

    private fun prefix(title: Title.Local): String {
        val info = this[title.namespace]
        val local = info?.localName
        val canonical = info?.canonicalName
        return when {
            !local.isNullOrEmpty() -> local
            !canonical.isNullOrEmpty() -> canonical
            else ->
                throw WikiError.Page.BadTitle(
                    Title.Invalid(title.toString(), Title.Invalid.Reason.UNKNOWN_NAMESPACE)
                )
        }
    }

    private fun normalizePrefix(raw: String): String = raw.replace('_', ' ').trim().lowercase()

    /** The namespace set to fall back on when a wiki's own has not been read. */
    public companion object {
        /**
         * The canonical namespaces every MediaWiki install has, in English.
         *
         * Useful for tests and for parsing before a wiki's own site info has been fetched; real wikis add
         * local names, aliases and custom namespaces on top.
         */
        public val CANONICAL: NamespaceMap =
            NamespaceMap(
                listOf(
                    NamespaceInfo(Namespace.MEDIA, "Media", "Media"),
                    NamespaceInfo(Namespace.SPECIAL, "Special", "Special"),
                    NamespaceInfo(Namespace.MAIN, "", ""),
                    NamespaceInfo(Namespace.TALK, "Talk", "Talk"),
                    NamespaceInfo(Namespace.USER, "User", "User"),
                    NamespaceInfo(Namespace.USER_TALK, "User talk", "User talk"),
                    NamespaceInfo(Namespace.PROJECT, "Project", "Project"),
                    NamespaceInfo(Namespace.PROJECT_TALK, "Project talk", "Project talk"),
                    NamespaceInfo(Namespace.FILE, "File", "File", aliases = listOf("Image")),
                    NamespaceInfo(
                        Namespace.FILE_TALK,
                        "File talk",
                        "File talk",
                        aliases = listOf("Image talk"),
                    ),
                    NamespaceInfo(Namespace.MEDIAWIKI, "MediaWiki", "MediaWiki"),
                    NamespaceInfo(Namespace.MEDIAWIKI_TALK, "MediaWiki talk", "MediaWiki talk"),
                    NamespaceInfo(Namespace.TEMPLATE, "Template", "Template"),
                    NamespaceInfo(Namespace.TEMPLATE_TALK, "Template talk", "Template talk"),
                    NamespaceInfo(Namespace.HELP, "Help", "Help"),
                    NamespaceInfo(Namespace.HELP_TALK, "Help talk", "Help talk"),
                    NamespaceInfo(Namespace.CATEGORY, "Category", "Category"),
                    NamespaceInfo(Namespace.CATEGORY_TALK, "Category talk", "Category talk"),
                )
            )
    }
}

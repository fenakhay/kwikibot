package com.fenakhay.kwikibot.model.title

/**
 * One namespace as a wiki describes it: its number, its names, and its title casing rule.
 *
 * @param id the namespace's number, which is its identity across wikis.
 * @param canonicalName the English canonical name (`Category`), absent for main space.
 * @param localName the wiki's own name for it (`Kategoria`), equal to [canonicalName] on English wikis.
 * @param aliases additional accepted prefixes, such as `WP` for `Wikipedia`.
 * @param case how the wiki cases the first letter of a title in this namespace.
 * @param subpages whether a slash in a title makes a subpage here.
 */
public data class NamespaceInfo(
    val id: Namespace,
    val canonicalName: String?,
    val localName: String?,
    val aliases: List<String> = emptyList(),
    val case: TitleCase = TitleCase.FIRST_LETTER,
    val subpages: Boolean = false,
) {
    /** Every prefix that resolves to this namespace. */
    public val prefixes: List<String>
        get() = buildList {
            localName?.takeIf { it.isNotEmpty() }?.let(::add)
            canonicalName?.takeIf { it.isNotEmpty() && it != localName }?.let(::add)
            addAll(aliases)
        }
}

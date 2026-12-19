package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.title.TitleCase

/**
 * One namespace as a dump's `<siteinfo>` lists it.
 *
 * @property key the namespace's number.
 * @property case how titles in it are cased, where the dump names a rule kwikibot knows.
 * @property name its name in the wiki's language, empty for the main namespace.
 */
public class DumpNamespace
internal constructor(public val key: Int, public val case: TitleCase?, public val name: String) {

    override fun equals(other: Any?): Boolean =
        other is DumpNamespace && key == other.key && case == other.case && name == other.name

    override fun hashCode(): Int = listOf(key, case, name).hashCode()

    override fun toString(): String = "DumpNamespace(key=$key, case=$case, name=$name)"
}

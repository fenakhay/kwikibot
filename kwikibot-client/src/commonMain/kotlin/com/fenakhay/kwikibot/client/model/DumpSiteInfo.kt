package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceInfo
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.TitleCase

/**
 * What a dump says about its wiki before its first page, in its `<siteinfo>`.
 *
 * Each value is `null` where the dump does not give it.
 *
 * @property siteName the wiki's name, such as `Wiktionary`.
 * @property dbName the wiki's database name, such as `enwiktionary`.
 * @property base the URL of the wiki's main page.
 * @property generator the MediaWiki version that wrote the dump.
 * @property case how the wiki cases the first letter of a title, where the dump names a rule kwikibot knows.
 * @property namespaces the wiki's namespaces, in the dump's order.
 * @property schemaVersion the version of the export format, such as `0.11`.
 * @property language the language of the wiki's content, such as `en`.
 */
public class DumpSiteInfo
internal constructor(
    public val siteName: String?,
    public val dbName: String?,
    public val base: String?,
    public val generator: String?,
    public val case: TitleCase?,
    public val namespaces: List<DumpNamespace>,
    public val schemaVersion: String?,
    public val language: String?,
) {

    /**
     * The namespaces as a [NamespaceMap], to parse and format titles as the wiki does. A dump names each
     * namespace only in the wiki's own language, so the map knows no canonical English names and no aliases.
     */
    public val namespaceMap: NamespaceMap
        get() =
            NamespaceMap(
                namespaces.map { namespace ->
                    NamespaceInfo(
                        id = Namespace(namespace.key),
                        canonicalName = null,
                        localName = namespace.name,
                        case = namespace.case ?: case ?: TitleCase.FIRST_LETTER,
                    )
                }
            )

    override fun equals(other: Any?): Boolean =
        other is DumpSiteInfo &&
            siteName == other.siteName &&
            dbName == other.dbName &&
            base == other.base &&
            generator == other.generator &&
            case == other.case &&
            namespaces == other.namespaces &&
            schemaVersion == other.schemaVersion &&
            language == other.language

    override fun hashCode(): Int =
        listOf(siteName, dbName, base, generator, case, namespaces, schemaVersion, language).hashCode()

    override fun toString(): String =
        "DumpSiteInfo(siteName=$siteName, dbName=$dbName, base=$base, generator=$generator, case=$case, " +
            "namespaces=$namespaces, schemaVersion=$schemaVersion, language=$language)"
}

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

import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bindings.dumps.compressionNamed
import com.fenakhay.kwikibot.client.model.DumpNamespace as ClientDumpNamespace
import com.fenakhay.kwikibot.client.model.DumpSiteInfo as ClientDumpSiteInfo
import com.fenakhay.kwikibot.client.model.XmlDump
import kotlinx.io.Buffer
import kotlinx.io.files.Path
import kotlinx.io.write
import org.khronos.webgl.Uint8Array

/**
 * What a dump says about its wiki before its first page. Each value is `null` where the dump does not say.
 */
@JsExport
public class DumpSiteInfo internal constructor(private val info: ClientDumpSiteInfo) {

    /** The wiki's name, such as `Wiktionary`. */
    public val siteName: String?
        get() = info.siteName

    /** The wiki's database name, such as `enwiktionary`. */
    public val dbName: String?
        get() = info.dbName

    /** The URL of the wiki's main page. */
    public val base: String?
        get() = info.base

    /** The MediaWiki version that wrote the dump. */
    public val generator: String?
        get() = info.generator

    /** How the wiki cases the first letter of a title. */
    public val case: TitleCase?
        get() = info.case?.argumentName()?.unsafeCast<TitleCase>()

    /** The wiki's namespaces, in the dump's order. */
    public val namespaces: Array<DumpNamespace>
        get() = info.namespaces.map(::DumpNamespace).toTypedArray()

    /** The version of the export format, such as `0.11`. */
    public val schemaVersion: String?
        get() = info.schemaVersion

    /** The language of the wiki's content, such as `en`. */
    public val language: String?
        get() = info.language

    /** The namespaces as the lookup a wiki's info gives, by their names in the wiki's language only. */
    public fun namespaceMap(): Namespaces = Namespaces(info.namespaceMap)
}

/** One namespace as a dump's siteinfo lists it. */
@JsExport
public class DumpNamespace internal constructor(private val namespace: ClientDumpNamespace) {

    /** The namespace's number. */
    public val key: Int
        get() = namespace.key

    /** How titles in it are cased, if the dump names a known rule. */
    public val case: TitleCase?
        get() = namespace.case?.argumentName()?.unsafeCast<TitleCase>()

    /** Its name in the wiki's language, empty for the main namespace. */
    public val name: String
        get() = namespace.name
}

/**
 * What the dump file at [path] says about its wiki, or `null` if it says nothing before its first page. Plain
 * XML, `.gz` or `.bz2`, going by the name. Reads only the start of the file. Node only.
 *
 * @param path the dump.
 */
@JsExport
public fun dumpSiteInfo(path: String): DumpSiteInfo? = XmlDump.siteInfo(Path(path))?.let(::DumpSiteInfo)

/**
 * What a dump already in memory says about its wiki, or `null` if it says nothing before its first page.
 *
 * @param bytes the dump, or its start.
 * @param compression `"none"`, `"gzip"` or `"bzip2"`.
 */
@JsExport
public fun dumpSiteInfoOf(
    bytes: Uint8Array,
    compression: DumpCompression = "none".unsafeCast<DumpCompression>(),
): DumpSiteInfo? {
    val source = Buffer().apply { write(asByteArray(bytes)) }
    return XmlDump.siteInfo(source, compressionNamed(compression.unsafeCast<String>()))?.let(::DumpSiteInfo)
}

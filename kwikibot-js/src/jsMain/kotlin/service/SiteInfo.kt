import com.fenakhay.kwikibot.protocol.SiteInfo as ClientSiteInfo

/** What a wiki says about itself, read once when it is opened. */
@JsExport
public class SiteInfo internal constructor(private val info: ClientSiteInfo) {

    /** The wiki's database name, such as `"enwiktionary"`. */
    public val id: String
        get() = info.id.dbName

    /** The name the wiki calls itself, such as `"Wiktionary"`. */
    public val siteName: String
        get() = info.siteName

    /** Its content language, which is not always the language of its titles. */
    public val language: String
        get() = info.language.code

    /** Its host, without a scheme. */
    public val server: String
        get() = info.server

    /** The path pattern articles are served under, carrying a `$1` for the title. */
    public val articlePath: String
        get() = info.articlePath

    /** The title of its main page. */
    public val mainPage: String
        get() = info.mainPage

    /** The MediaWiki version string, such as `"MediaWiki 1.47.0-wmf.17"`. */
    public val generator: String
        get() = info.generator

    /** The MediaWiki version alone, such as `"1.47.0-wmf.17"`. */
    public val version: String
        get() = info.version

    /** Its namespaces. */
    public val namespaces: Namespaces
        get() = Namespaces(info.namespaces)

    /** Its interwiki prefixes. */
    public val interwiki: Interwiki
        get() = Interwiki(info.interwiki)

    /** The zone the wiki writes local times in, such as `"Europe/Berlin"`. */
    public val timezone: String
        get() = info.timezone

    /** Minutes that zone is ahead of UTC at the moment the site information was read. */
    public val timeOffsetMinutes: Int
        get() = info.timeOffsetMinutes

    /** Whether this wiki creates temporary accounts, and the shape of their names. */
    public val tempAccounts: TempAccountConfig
        get() = TempAccountConfig(info.tempAccounts)

    /** The extensions installed, by name. */
    public val extensions: Array<String>
        get() = info.extensions.toTypedArray()

    /** Whether [extension] is installed, compared ignoring case. */
    public fun hasExtension(extension: String): Boolean = info.hasExtension(extension)
}

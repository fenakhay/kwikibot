/** What a title is read against. */
@JsExport
public external interface TitleOptions {
    /** The wiki's namespaces; those every MediaWiki has, in English, unless given. */
    public val namespaces: Namespaces?

    /** The wiki's interwiki prefixes; none unless given. */
    public val interwiki: Interwiki?

    /** The number of the namespace a title with no prefix is in; the main one unless given. */
    public val defaultNamespace: Int?
}

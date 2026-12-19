/** One namespace to give to `createNamespaces`. */
@JsExport
public external interface NamespaceOptions {
    /** Its number. */
    public val id: Int

    /** The English canonical name, such as `"Category"`; absent for the main namespace. */
    public val canonicalName: String?

    /** The wiki's own name for it, such as `"Kategoria"`. */
    public val localName: String?

    /** Other accepted prefixes, such as `"WP"` for `"Wikipedia"`. */
    public val aliases: Array<String>?

    /**
     * How the first letter of a title here is treated: `"first-letter"`, the default, or `"case-sensitive"`.
     */
    public val case: TitleCase?

    /** Whether a slash in a title makes a subpage here; `false` unless given. */
    public val subpages: Boolean?
}

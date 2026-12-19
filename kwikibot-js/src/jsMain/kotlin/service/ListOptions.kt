/** The options of a listing that takes namespaces and a limit. */
@JsExport
public external interface ListOptions {
    /** Only pages in these namespaces, by number. The listing says what it reads without them. */
    public val namespaces: Array<Int>?

    /** How many to give before stopping. */
    public val limit: Int?
}

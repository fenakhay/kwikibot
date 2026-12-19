/** The options of `expandTexts`. */
@JsExport
public external interface ExpandTextsOptions {
    /** The page to expand them as, which decides what `{{PAGENAME}}` and relative transclusions mean. */
    public val title: String?

    /**
     * Whether to report the categories each text would put a page in, `false` unless given. Each text is then
     * sent alone.
     */
    public val categories: Boolean?

    /** Unsaved templates or modules to expand with. */
    public val sandbox: TemplateSandboxOptions?

    /** The revision to expand as, which `{{REVISIONID}}` reads. As a preview unless given. */
    public val revision: Double?
}

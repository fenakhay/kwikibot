/**
 * Unsaved templates and modules to parse with, through the TemplateSandbox extension. Needs [prefixes] or a
 * [title] with its [text].
 */
@JsExport
public external interface TemplateSandboxOptions {
    /**
     * Pages under which sandboxed versions live. With `User:Me/sandbox`, a transclusion of `Template:Foo`
     * uses `User:Me/sandbox/Template:Foo` where that page exists.
     */
    public val prefixes: Array<String>?

    /** One page to stand in for with [text], such as `Module:foo`, for this parse only. */
    public val title: String?

    /** What [title] says for this parse. */
    public val text: String?

    /** The content model of [text], `Scribunto` for a module. The wiki goes by the title unless given. */
    public val contentModel: String?
}

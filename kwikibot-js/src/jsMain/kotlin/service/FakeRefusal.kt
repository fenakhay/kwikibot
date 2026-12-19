/** What a fake wiki says instead of applying an edit. */
@JsExport
public external interface FakeRefusal {
    /**
     * Why, as `EditResult.status` spells it: `"conflict"`, `"protected"`, `"permission-denied"`,
     * `"rate-limited"`, `"filtered"`, `"captcha"`, `"page-changed"` or `"rejected"`.
     */
    public val status: EditRefusal

    /** What the wiki says. */
    public val detail: String?

    /** On a `"conflict"`, the revision the page is on now. */
    public val currentRevision: Double?

    /** On a `"protected"`, the protection level that blocked the edit. */
    public val protectionLevel: String?

    /** On a `"protected"`, whether the protection comes from a page transcluding this one. */
    public val isCascadingProtection: Boolean?

    /** On a `"filtered"`, the filter name or blacklist entry. */
    public val filter: String?

    /** On a `"rate-limited"`, how long the wiki asks to wait, in milliseconds. */
    public val retryAfter: Double?

    /** On a `"captcha"`, the captcha the wiki wants solved. */
    public val captchaId: String?

    /** On a `"page-changed"`, whether the page was deleted. */
    public val wasDeleted: Boolean?

    /** On a `"rejected"`, the wiki's code for it. */
    public val code: String?
}

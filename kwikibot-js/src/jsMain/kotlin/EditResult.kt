import com.fenakhay.kwikibot.bindings.client.EditAnswer
import com.fenakhay.kwikibot.bindings.client.answerOf
import com.fenakhay.kwikibot.model.edit.EditOutcome

/** How the wiki answered an edit. */
@JsExport
public class EditResult
internal constructor(
    /**
     * `"saved"`, `"unchanged"`, or why the wiki refused: `"conflict"`, `"protected"`, `"permission-denied"`,
     * `"rate-limited"`, `"filtered"`, `"captcha"`, `"page-changed"` or `"rejected"`.
     */
    public val status: EditStatus,
    /**
     * The revision saved, or the current one when nothing changed and the wiki said which; `null` when
     * refused.
     */
    public val revision: Double?,
    /** The revision the save replaced, or `null`. */
    public val previousRevision: Double?,
    /** What the wiki said when it refused, or `null`. */
    public val detail: String?,
    private val refused: EditOutcome.Refused? = null,
) {
    private val refusal: EditAnswer?
        get() = refused?.let(::answerOf)

    /** Whether trying again, after reloading or after a wait, could succeed. `false` unless refused. */
    public val isRetryable: Boolean
        get() = refusal?.isRetryable == true

    /** On a `"conflict"`, the revision the page is on now, when the wiki said. */
    public val currentRevision: Double?
        get() = refusal?.currentRevision?.value?.toDouble()

    /** On a `"protected"`, the protection level that blocked the edit, when the wiki named one. */
    public val protectionLevel: String?
        get() = refusal?.protectionLevel

    /** On a `"protected"`, whether the protection comes from a page transcluding this one. */
    public val isCascadingProtection: Boolean?
        get() = refusal?.isCascadingProtection

    /** On a `"filtered"`, the filter name or blacklist entry, when the wiki named one. */
    public val filter: String?
        get() = refusal?.filter

    /** On a `"rate-limited"`, how long the wiki asked to wait, in milliseconds, when it said. */
    public val retryAfter: Double?
        get() = refusal?.retryAfter?.inWholeMilliseconds?.toDouble()

    /** On a `"captcha"`, the captcha the wiki wants solved, when it said. */
    public val captchaId: String?
        get() = refusal?.captchaId

    /**
     * On a `"page-changed"`, whether the page was deleted, where `false` covers both a page never created and
     * one a `createOnly` found existing.
     */
    public val wasDeleted: Boolean?
        get() = refusal?.wasDeleted

    /** On a `"rejected"`, the wiki's code for a refusal this library does not model. */
    public val code: String?
        get() = refusal?.code
}

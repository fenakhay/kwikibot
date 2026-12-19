import com.fenakhay.kwikibot.model.edit.ActionChecks

/** What the logged-in account may do to one page. */
@JsExport
public class PageActions
internal constructor(
    /** The page. */
    public val title: String,
    private val checks: ActionChecks,
) {
    /** Each action that was tested, with the error codes refusing it: none when it is permitted. */
    public val refusals: Record<String, Array<String>>
        get() = checks.refusals.toRecord { it.toTypedArray() }

    /** Whether [action] is permitted. `false` for an action that was not tested. */
    public fun allows(action: String): Boolean = checks.allows(action)

    /** Why [action] was refused, or nothing if it is permitted or was not tested. */
    public fun reasons(action: String): Array<String> = checks.reasons(action).toTypedArray()
}

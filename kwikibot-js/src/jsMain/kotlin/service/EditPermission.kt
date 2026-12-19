import com.fenakhay.kwikibot.bot.EditPermission as ClientEditPermission

/** Why a page may or may not be edited by a bot. */
@JsExport
public class EditPermission internal constructor(private val permission: ClientEditPermission) {

    /** Whether editing is allowed. */
    public val isAllowed: Boolean
        get() = permission.isAllowed

    /** Which exclusion applied, or `null` when nothing on the page objects. */
    public val reason: String?
        get() = (permission as? ClientEditPermission.Denied)?.reason
}

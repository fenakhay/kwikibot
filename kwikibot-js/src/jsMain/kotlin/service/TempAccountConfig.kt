import com.fenakhay.kwikibot.model.user.TempAccountConfig as ClientTempAccountConfig

/** Whether a wiki creates temporary accounts, and the shape of their names. */
@JsExport
public class TempAccountConfig internal constructor(private val config: ClientTempAccountConfig) {

    /** Whether the wiki creates them. */
    public val enabled: Boolean
        get() = config.enabled

    /** The name patterns, each with `$1` where the generated part goes. */
    public val matchPatterns: Array<String>
        get() = config.matchPatterns.toTypedArray()

    /** Whether [name] is a temporary account on this wiki. */
    public fun matches(name: String): Boolean = config.matches(name)
}

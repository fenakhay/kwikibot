import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.model.LiftWingResult as ClientLiftWingResult

/** Why LiftWing could not score a revision. */
@JsExport
public class Unscorable internal constructor(private val unscorable: ClientLiftWingResult.Unscorable) {

    /** The model asked, such as `"enwiki-damaging"`. */
    public val model: String
        get() = unscorable.model

    /** `"missing"`, `"hidden"`, `"first-revision"` or `"other"`. */
    public val reason: UnscorableReason
        get() = unscorable.reason.argumentName().unsafeCast<UnscorableReason>()

    /** LiftWing's own explanation. */
    public val detail: String
        get() = unscorable.detail
}

import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.client.service.EmailOutcome

/** How the wiki answered `email`. */
@JsExport
public class EmailResult internal constructor(private val outcome: EmailOutcome) {

    /** `"sent"`, or why nothing was: `"no-such-user"`, `"no-address"` or `"not-accepted"`. */
    public val kind: EmailStatus
        get() =
            when (outcome) {
                is EmailOutcome.Sent -> "sent"
                is EmailOutcome.Undeliverable -> outcome.reason.argumentName()
            }.unsafeCast<EmailStatus>()

    /** When nothing was sent, the wiki's code for why. */
    public val code: String?
        get() = (outcome as? EmailOutcome.Undeliverable)?.code

    /** When nothing was sent, its text for a person. */
    public val detail: String?
        get() = (outcome as? EmailOutcome.Undeliverable)?.detail
}

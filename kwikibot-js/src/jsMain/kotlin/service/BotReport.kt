import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bot.run.BotReport as ClientBotReport
import com.fenakhay.kwikibot.model.title.NamespaceMap

/** What a run did. A caller that wants every page takes `onOutcome`. */
@JsExport
public class BotReport
internal constructor(internal val report: ClientBotReport, private val namespaces: NamespaceMap) {

    /** How many pages were handled. */
    public val processed: Int
        get() = report.processed

    /** How many edits were saved. */
    public val saved: Int
        get() = report.saved

    /** How many edits were computed but not sent, which is every edit in a dry run. */
    public val pending: Int
        get() = report.pending

    /** How many were left alone, whether deliberately or because they did not exist. */
    public val skipped: Int
        get() = report.skipped

    /** How many the wiki refused. */
    public val refused: Int
        get() = report.refused

    /** How many failed for a reason that was not about the page. */
    public val failed: Int
        get() = report.failed

    /** The refusals and failures, up to `BOT_REPORT_PROBLEM_LIMIT` of them. */
    public val problems: Array<PageOutcome>
        get() = report.problems.map { PageOutcome(it, namespaces) }.toTypedArray()

    /** Whether there were more refusals and failures than [problems] holds. */
    public val problemsTruncated: Boolean
        get() = report.problemsTruncated

    /** Whether the run ended early. */
    public val stopped: Boolean
        get() = report.stopped

    /** How many pages taken from the source were not worked on because the run had stopped. */
    public val notAttempted: Int
        get() = report.notAttempted

    /**
     * How many pages from the source were left out because a run into the same state had already finished
     * them, when `resume` is set. They are not in [processed].
     */
    public val resumed: Int
        get() = report.resumed

    /**
     * Why the run stopped, or `null` if it did not: `"policy"`, `"policy-unreachable"`, `"auth"`,
     * `"read-only"`, `"configuration"` or `"refused"`.
     */
    public val stopReason: StopReason?
        get() = report.stopReason?.argumentName().unsafeCast<StopReason?>()

    /** Whether every page was handled without a refusal or a failure. */
    public val clean: Boolean
        get() = report.clean

    /** The counts as a line of text. */
    override fun toString(): String = report.toString()
}

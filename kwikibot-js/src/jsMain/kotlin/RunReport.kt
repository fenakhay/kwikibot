import com.fenakhay.kwikibot.bindings.bot.problemOf
import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.bot.run.BotReport
import com.fenakhay.kwikibot.model.title.NamespaceMap

/** What a run did, in counts, with its refusals and failures. */
@JsExport
public class RunReport
internal constructor(private val report: BotReport, private val namespaces: NamespaceMap) {

    /** How many pages were handled. */
    public val processed: Int
        get() = report.processed

    /** How many edits were saved. */
    public val saved: Int
        get() = report.saved

    /** How many edits were computed but not saved, which in a dry run is every one. */
    public val pending: Int
        get() = report.pending

    /** How many pages were left alone, deliberately or because they did not exist. */
    public val skipped: Int
        get() = report.skipped

    /** How many edits the wiki refused. */
    public val refused: Int
        get() = report.refused

    /** How many pages failed for a reason that was not about the page. */
    public val failed: Int
        get() = report.failed

    /** How many pages were not worked on because the run had stopped. */
    public val notAttempted: Int
        get() = report.notAttempted

    /**
     * Why the run stopped early, such as `"policy"`, which a reached `maxEdits` also says, or `null` when it
     * did not.
     */
    public val stopReason: StopReason?
        get() = report.stopReason?.argumentName().unsafeCast<StopReason?>()

    /** The refusals and failures, up to the first hundred. */
    public val problems: Array<Problem>
        get() =
            report.problems
                .mapNotNull { problemOf(it, namespaces) }
                .map { Problem(it.title, it.kind.unsafeCast<ProblemKind>(), it.detail) }
                .toTypedArray()
}

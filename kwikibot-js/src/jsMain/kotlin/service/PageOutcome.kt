import com.fenakhay.kwikibot.bindings.bot.baseRevisionOf
import com.fenakhay.kwikibot.bindings.bot.beforeOf
import com.fenakhay.kwikibot.bindings.bot.editOf
import com.fenakhay.kwikibot.bindings.bot.errorOf
import com.fenakhay.kwikibot.bindings.bot.kindOf
import com.fenakhay.kwikibot.bindings.bot.previousRevisionOf
import com.fenakhay.kwikibot.bindings.bot.reasonOf
import com.fenakhay.kwikibot.bindings.bot.refusalOf
import com.fenakhay.kwikibot.bindings.bot.revisionOf
import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.run.PageOutcome as ClientPageOutcome
import com.fenakhay.kwikibot.model.title.NamespaceMap

/** What became of one page in a run. */
@JsExport
public class PageOutcome
internal constructor(internal val outcome: ClientPageOutcome, private val namespaces: NamespaceMap) {

    /**
     * `"missing"`, `"skipped"`, `"unchanged"`, `"pending"` for an edit a dry run computed, `"saved"`,
     * `"refused"`, `"failed"`, or `"not-attempted"` for a page in hand when the run stopped.
     */
    public val kind: PageOutcomeKind
        get() = kindOf(outcome).unsafeCast<PageOutcomeKind>()

    /** The page's title, prefix included. */
    public val title: String
        get() = namespaces.format(outcome.ref.title)

    /**
     * On a `"skipped"`, why. On a `"not-attempted"`, why the run stopped, as `BotReport.stopReason` spells
     * it.
     */
    public val reason: String?
        get() = reasonOf(outcome)

    /** On a `"pending"` or a `"saved"`, the edit. */
    public val edit: PageEdit?
        get() = editOf(outcome)?.let(::pageEditOf)

    /** On a `"pending"` or a `"saved"`, the text as it stood. Empty for a page not yet created. */
    public val before: String?
        get() = beforeOf(outcome)

    /** On a `"pending"`, the revision the edit was computed from, `null` for a page not yet created. */
    public val baseRevision: Double?
        get() = baseRevisionOf(outcome)?.value?.toDouble()

    /** On a `"saved"`, the revision the edit produced. */
    public val revision: Double?
        get() = revisionOf(outcome)?.value?.toDouble()

    /** On a `"saved"`, the revision it replaced, `null` for a page the edit created. */
    public val previousRevision: Double?
        get() = previousRevisionOf(outcome)?.value?.toDouble()

    /** On a `"refused"`, what the wiki said, which tells a conflict from a filter. */
    public val refusal: EditResult?
        get() = refusalOf(outcome)?.let(::editResult)

    /** On a `"failed"`, what went wrong, which `describeError` reads. */
    public val error: Throwable?
        get() = errorOf(outcome)
}

/** [edit] as a plain object. */
internal fun pageEditOf(edit: Edit): PageEdit {
    val plain: dynamic = js("({})")
    plain.text = edit.text
    plain.summary = edit.summary
    plain.minor = edit.minor
    plain.tags = edit.tags.toTypedArray()
    plain.section = edit.section
    plain.createOnly = edit.createOnly
    plain.sectionTitle = edit.sectionTitle
    plain.bot = edit.bot
    return plain.unsafeCast<PageEdit>()
}

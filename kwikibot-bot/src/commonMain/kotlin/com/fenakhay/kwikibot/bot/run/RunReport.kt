package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.bot.writeText
import com.fenakhay.kwikibot.model.title.NamespaceMap
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.io.files.Path

/** The markup a [RunReport] is written in. */
public enum class ReportFormat {
    /** MediaWiki markup, to be saved on a wiki page, as a bot-approval request asks for its trial edits. */
    WIKITEXT,

    /** Markdown as GitHub and GitLab render it, for an issue or a pull request. */
    MARKDOWN,

    /** One HTML file with its styles inside it, to open in a browser. */
    HTML;

    /** The format a report file is written in, judged by its name. */
    public companion object {
        /**
         * The format a file called [name] is written in, by its extension: `.wiki` and `.txt` for [WIKITEXT],
         * `.md` for [MARKDOWN], `.html` and `.htm` for [HTML], in any case. `null` for any other name.
         */
        public fun forFile(name: String): ReportFormat? =
            when (name.substringAfterLast('.', "").lowercase()) {
                "wiki",
                "txt" -> WIKITEXT
                "md" -> MARKDOWN
                "html",
                "htm" -> HTML
                else -> null
            }
    }
}

/**
 * A report of what a run did or would do, for people to read before they let a bot save, as a bot-approval
 * request asks for its trial edits.
 *
 * It has the counts of the run's [BotReport], a table of the pages edited or to be edited with their
 * summaries, a unified diff of each of them up to [maxDiffs], and the pages left alone, refused and failed
 * with why. A section edit is shown as the new text of its section, since it carries only that. Pages are in
 * the order of their titles, not the order they finished in, so two runs over the same pages give the same
 * report, and so do the diffs: the first [maxDiffs] titles get one, and the rest are listed by title.
 *
 * Fed by a run's [BotRunBuilder.onOutcome] and [BotRunBuilder.onFinished], as [record] and [finish], and safe
 * to feed from several threads, or several runs, at once. It keeps a line for each page and the diffs it
 * shows, never a page's whole text. [text] renders it at any moment, and [write] saves it to a file; nothing
 * is ever posted to a wiki. A run that never calls [finish] is counted from the outcomes it was given.
 *
 * ```
 * val report = RunReport(ReportFormat.WIKITEXT, title = "Trial run of MyBot")
 * wiki.botRun(wiki.stopPage()) {
 *     onOutcome = reportTo(options.runLog(wiki)::record, report::record)
 *     onFinished = report::finish
 * }
 * report.write(Path("trial.wiki"))
 * ```
 *
 * In [ReportFormat.WIKITEXT], every title, summary and reason is shown as plain text, so none of them can
 * open a table, a link or a template on the page the report is saved to. Diffs are in `<syntaxhighlight>`,
 * which needs the SyntaxHighlight extension that Wikimedia wikis have.
 *
 * @param format the markup to write.
 * @param maxDiffs how many pages to show a diff for at most; the rest are listed by title.
 * @param context how many unchanged lines to show either side of a change in a diff.
 * @param title the report's heading; `Run report` unless given.
 * @param namespaces the wiki's namespaces, usually `wiki.namespaces`, for naming pages the way it does.
 */
@OptIn(ExperimentalAtomicApi::class)
public class RunReport(
    private val format: ReportFormat,
    private val maxDiffs: Int = DEFAULT_MAX_DIFFS,
    private val context: Int = Diffs.DEFAULT_CONTEXT,
    private val title: String? = null,
    private val namespaces: NamespaceMap? = null,
) {

    init {
        require(maxDiffs >= 0) { "a report shows no diffs or some, not $maxDiffs" }
        require(context >= 0) { "a diff shows no context or some, not $context lines" }
    }

    private val collected = AtomicReference(Collected())
    private val finished = AtomicReference<BotReport?>(null)

    /** Where [finish] writes the report, for the one `--report` asks for. */
    internal var file: Path? = null

    /** Adds [outcome] to the report. */
    public fun record(outcome: PageOutcome) {
        val title = namespaces?.format(outcome.ref.title) ?: outcome.ref.title.toString()
        val change = changeOf(outcome, title, context)
        while (true) {
            val current = collected.load()
            if (collected.compareAndSet(current, current.with(outcome, title, change, maxDiffs))) return
        }
    }

    /**
     * Takes the counts from [report], which knows what the outcomes do not, such as the pages a resumed run
     * left out and why a run stopped. A report made by `CommonOptions` for `--report` also writes its file
     * here.
     */
    public fun finish(report: BotReport) {
        finished.store(report)
        file?.writeText(text())
    }

    /** The report as it stands, in its format. */
    public fun text(): String {
        val content = collected.load().content(title ?: DEFAULT_TITLE, finished.load())
        return when (format) {
            ReportFormat.WIKITEXT -> content.wikitext()
            ReportFormat.MARKDOWN -> content.markdown()
            ReportFormat.HTML -> content.html()
        }
    }

    /**
     * Writes the report as it stands to [path] as UTF-8, replacing what it holds, its directories made first.
     */
    public fun write(path: Path) {
        path.writeText(text())
    }

    /** The defaults a report uses when a caller sets nothing. */
    public companion object {
        /** How many diffs a report shows unless told otherwise. */
        public const val DEFAULT_MAX_DIFFS: Int = 50

        /** The heading of a report given no title. */
        public const val DEFAULT_TITLE: String = "Run report"
    }
}

/**
 * What a report has been given, kept as it came: each page's line, newest first, and the diffs to show, in
 * the order of their titles.
 */
internal class Collected(
    private val lines: Lines? = null,
    private val shown: List<Shown> = emptyList(),
    private val counts: BotReport = BotReport(),
    private val next: Int = 0,
) {

    /** These with [outcome] for the page called [title] added, its [change] kept if it is among the first. */
    fun with(outcome: PageOutcome, title: String, change: Change?, maxDiffs: Int): Collected {
        val row = rowOf(outcome, next, title, change != null)
        val kept =
            if (row == null || change == null) {
                shown
            } else {
                (shown + Shown(row, change)).sortedWith(SHOWN_ORDER).take(maxDiffs)
            }
        return Collected(row?.let { Lines(it, lines) } ?: lines, kept, counts.counting(outcome), next + 1)
    }

    /** What to render, under [heading], with the counts of [report] when the run has finished. */
    fun content(heading: String, report: BotReport?): ReportContent {
        val rows = generateSequence(lines) { it.below }.map { it.row }.sortedWith(ROW_ORDER).toList()
        val shownAt = shown.map { it.row.order }.toSet()
        return ReportContent(
            heading = heading,
            counts = report ?: counts,
            edits = rows.filter { it.kind == RowKind.SAVED || it.kind == RowKind.PENDING },
            shown = shown,
            unshown = rows.filter { it.changed && it.order !in shownAt },
            skipped = rows.filter { it.kind == RowKind.SKIPPED },
            refused = rows.filter { it.kind == RowKind.REFUSED },
            failed = rows.filter { it.kind == RowKind.FAILED },
        )
    }

    private companion object {
        val ROW_ORDER = compareBy<Row>({ it.title }, { it.order })
        val SHOWN_ORDER = compareBy<Shown>({ it.row.title }, { it.row.order })
    }
}

/** One page's line on top of those that came before it. */
internal class Lines(val row: Row, val below: Lines?)

/** These counts with [outcome] counted, as a run counts it. */
private fun BotReport.counting(outcome: PageOutcome): BotReport {
    val handled = if (outcome is PageOutcome.NotAttempted) processed else processed + 1
    return when (outcome) {
        is PageOutcome.Saved -> copy(processed = handled, saved = saved + 1)
        is PageOutcome.Pending -> copy(processed = handled, pending = pending + 1)
        is PageOutcome.Skipped,
        is PageOutcome.Missing -> copy(processed = handled, skipped = skipped + 1)
        is PageOutcome.Refused -> copy(processed = handled, refused = refused + 1)
        is PageOutcome.Failed -> copy(processed = handled, failed = failed + 1)
        is PageOutcome.Unchanged -> copy(processed = handled)
        is PageOutcome.NotAttempted -> copy(notAttempted = notAttempted + 1)
    }
}

/** The line [outcome] gets in a report, or `null` for one that gets none, as an unchanged page does. */
private fun rowOf(outcome: PageOutcome, order: Int, title: String, changed: Boolean): Row? =
    when (outcome) {
        is PageOutcome.Saved ->
            Row(order, title, RowKind.SAVED, outcome.edit?.summary.orEmpty(), outcome.revision, changed)
        is PageOutcome.Pending -> Row(order, title, RowKind.PENDING, outcome.edit.summary, null, changed)
        is PageOutcome.Skipped -> Row(order, title, RowKind.SKIPPED, outcome.reason)
        is PageOutcome.Missing -> Row(order, title, RowKind.SKIPPED, MISSING)
        is PageOutcome.Refused -> Row(order, title, RowKind.REFUSED, outcome.outcome.detail)
        is PageOutcome.Failed -> Row(order, title, RowKind.FAILED, failure(outcome.error))
        is PageOutcome.Unchanged,
        is PageOutcome.NotAttempted -> null
    }

/** What [error] says went wrong, or what it is when it says nothing. */
private fun failure(error: Throwable): String = error.message?.takeIf { it.isNotBlank() } ?: error.toString()

/** What [outcome] changes on the page called [title], or `null` when it changes nothing a report can show. */
private fun changeOf(outcome: PageOutcome, title: String, context: Int): Change? {
    val [edit, before] =
        when (outcome) {
            is PageOutcome.Pending -> outcome.edit to outcome.before
            is PageOutcome.Saved -> (outcome.edit ?: return null) to outcome.before.orEmpty()
            else -> return null
        }
    val section = edit.section
    if (section != null) return Change.Section(section, edit.text)
    return Diffs.unified(before, edit.text, title, context).takeIf { it.isNotEmpty() }?.let(Change::Diff)
}

private const val MISSING = "page does not exist"

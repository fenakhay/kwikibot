package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.CommonOption.ASK
import com.fenakhay.kwikibot.bot.CommonOption.HTTP_CONNECTIONS
import com.fenakhay.kwikibot.bot.CommonOption.LIMIT
import com.fenakhay.kwikibot.bot.CommonOption.REPORT
import com.fenakhay.kwikibot.bot.CommonOption.REPORT_FORMAT
import com.fenakhay.kwikibot.bot.CommonOption.RESUME
import com.fenakhay.kwikibot.bot.CommonOption.RETRY_FAILURES
import com.fenakhay.kwikibot.bot.CommonOption.SAVE
import com.fenakhay.kwikibot.bot.CommonOption.SKIP_EDITED_WITHIN
import com.fenakhay.kwikibot.bot.CommonOption.STATE
import com.fenakhay.kwikibot.bot.CommonOption.STATE_VERSION
import com.fenakhay.kwikibot.bot.CommonOption.TRIAL
import com.fenakhay.kwikibot.bot.OptionProblem.Kind.BAD_VALUE
import com.fenakhay.kwikibot.bot.OptionProblem.Kind.NEEDS_ANOTHER
import com.fenakhay.kwikibot.bot.run.ReportFormat
import kotlin.time.Duration

/**
 * The rules a set of [CommonOptions] must keep, in one table, so the constructor's refusals and a draft's
 * problems never say different things.
 */
internal object OptionRules {

    /** The values the rules look at, taken from options or a draft. */
    class Facts(
        val save: Boolean,
        val limit: Int?,
        val httpConnections: Int?,
        val hasState: Boolean,
        val resume: Boolean,
        val trial: Boolean,
        val hasStateVersion: Boolean,
        val retryFailures: Boolean,
        val reportName: String?,
        val reportFormat: ReportFormat?,
        val ask: Boolean,
        val skipEditedWithin: Duration?,
    )

    /**
     * One rule: when [broken], [option] has a problem of [kind]. [flagged] is how the constructor has always
     * said it; [plain] is how a draft says it. A rule that is not [enforced] is a draft's alone, since the
     * constructor never refused it.
     */
    private class Rule(
        val option: CommonOption,
        val kind: OptionProblem.Kind,
        val needs: Set<CommonOption>,
        val flagged: String,
        val plain: String,
        val enforced: Boolean = true,
        val broken: (Facts) -> Boolean,
    )

    private const val REPORT_NAME =
        "--report needs a name ending in .wiki, .txt, .md, .html or .htm, or --report-format to say which " +
            "format to write"

    private val RULES =
        listOf(
            Rule(
                RESUME,
                NEEDS_ANOTHER,
                setOf(STATE),
                "--resume needs --state, the directory to resume from",
                "Resuming needs a state directory to resume from.",
            ) {
                it.resume && !it.hasState
            },
            Rule(
                RETRY_FAILURES,
                NEEDS_ANOTHER,
                setOf(STATE),
                "--retry-failures needs --state, the directory whose failures to retry",
                "Retrying failures needs the state directory whose failures to retry.",
            ) {
                it.retryFailures && !it.hasState
            },
            Rule(
                STATE_VERSION,
                NEEDS_ANOTHER,
                setOf(STATE),
                "--state-version needs --state, the directory it is for",
                "A state version needs the state directory it is for.",
            ) {
                it.hasStateVersion && !it.hasState
            },
            Rule(
                TRIAL,
                NEEDS_ANOTHER,
                setOf(SAVE, LIMIT),
                "--trial needs --save and --limit, how many pages to try",
                "A trial needs saving on and a limit on how many pages to try.",
            ) {
                it.trial && !(it.save && it.limit != null)
            },
            Rule(
                ASK,
                NEEDS_ANOTHER,
                setOf(SAVE),
                "--ask needs --save; a dry run saves nothing to ask about",
                "Asking before each edit needs saving on; a dry run saves nothing to ask about.",
            ) {
                it.ask && !it.save
            },
            Rule(
                SKIP_EDITED_WITHIN,
                BAD_VALUE,
                emptySet(),
                "--skip-edited-within needs a time longer than zero",
                "The time to leave recently edited pages alone has to be longer than zero.",
            ) {
                it.skipEditedWithin != null && !it.skipEditedWithin.isPositive()
            },
            Rule(
                REPORT_FORMAT,
                NEEDS_ANOTHER,
                setOf(REPORT),
                "--report-format needs --report, the file to write",
                "A report format needs the report's file.",
            ) {
                it.reportFormat != null && it.reportName == null
            },
            Rule(
                REPORT,
                BAD_VALUE,
                emptySet(),
                REPORT_NAME,
                "The report's file has to end in .wiki, .txt, .md, .html or .htm, or a format has to be " +
                    "chosen.",
            ) {
                it.reportName != null &&
                    it.reportFormat == null &&
                    ReportFormat.forFile(it.reportName) == null
            },
            Rule(
                LIMIT,
                BAD_VALUE,
                emptySet(),
                "--limit needs a positive number",
                "The limit has to be at least one page.",
                enforced = false,
            ) {
                it.limit != null && it.limit <= 0
            },
            Rule(
                HTTP_CONNECTIONS,
                BAD_VALUE,
                emptySet(),
                "--http-connections needs a positive number",
                "At least one request has to be let through at a time.",
                enforced = false,
            ) {
                it.httpConnections != null && it.httpConnections <= 0
            },
        )

    /** Throws what the constructor has always thrown for the first rule [facts] break that it enforces. */
    fun require(facts: Facts) {
        RULES.firstOrNull { it.enforced && it.broken(facts) }
            ?.let { throw IllegalArgumentException(it.flagged) }
    }

    /** Every rule [facts] break, as problems a person can read. */
    fun problems(facts: Facts): List<OptionProblem> =
        RULES.filter { it.broken(facts) }.map { OptionProblem(it.option, it.kind, it.needs, it.plain) }
}

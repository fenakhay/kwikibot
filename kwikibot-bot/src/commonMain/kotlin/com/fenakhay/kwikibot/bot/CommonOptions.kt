package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.ActionRunBuilder
import com.fenakhay.kwikibot.bot.run.AskEachAction
import com.fenakhay.kwikibot.bot.run.AskEachEdit
import com.fenakhay.kwikibot.bot.run.BotRunBuilder
import com.fenakhay.kwikibot.bot.run.EditGuards
import com.fenakhay.kwikibot.bot.run.Progress
import com.fenakhay.kwikibot.bot.run.ReportFormat
import com.fenakhay.kwikibot.bot.run.RunLog
import com.fenakhay.kwikibot.bot.run.RunReport
import com.fenakhay.kwikibot.bot.run.RunState
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.Throttle
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.time.Duration
import kotlinx.io.files.Path

private val log = KotlinLogging.logger("com.fenakhay.kwikibot.bot.CommonOptions")

/**
 * The flags most bots take, read from their arguments without a command-line library.
 *
 * These say whether to save, how far to go, where to log and which page stops the bot. Whatever else is on
 * the command line is handed back, so a bot keeps its own flags and its own way of reading them.
 *
 * ```
 * fun main(args: Array<String>) = runBlocking {
 *     val [options, rest] = CommonOptions.parse(args)
 *     val config = options.applyTo(BotConfig.find()!!.toWikiConfig())
 *     WikiClient(config, Credentials.fromEnvironment()).use { client ->
 *         val wiki = client.wiki(LangCode("en"), Family.WIKTIONARY)
 *         wiki.botRun(options.stopPolicy(wiki)) {
 *             options.applyTo(this, wiki)
 *             onOutcome = options.runLog(wiki)::record
 *             …
 *         }
 *     }
 * }
 * ```
 *
 * @param save whether to save edits, `--save`. A run is a dry run without it.
 * @param limit how many pages to work through at most, `--limit`.
 * @param diffLog where to write diffs, `--diff-log`.
 * @param skipLog where to write the pages left alone, `--skip-log`.
 * @param stopPage the page that stops the bot when it says anything but `false`, `--stop-page`.
 * @param readDelay the least time between reads, `--read-delay 100ms`.
 * @param writeDelay the least time between writes, `--write-delay 10s`.
 * @param httpConnections how many requests may be in flight at once, `--http-connections`.
 * @param contact where an operator can be reached, for the user agent, `--contact`.
 * @param state where the run records what it has done, `--state`.
 * @param resume whether to carry on from where a run into [state] stopped, `--resume`.
 * @param trial whether to save as an account outside the bot group, `--trial`, for the trial edits a wiki
 *   asks for before it grants the bot flag. Needs [save] and [limit], so a trial always ends. Without it,
 *   `botMain` saves only as an account in the bot group.
 * @param stateVersion the version of the bot's logic [state] is for, `--state-version`. A state written under
 *   another one is put aside and the run starts afresh; see [RunState].
 * @param retryFailures whether to work through only the pages that failed or were refused in runs into
 *   [state], `--retry-failures`, in place of the bot's own source.
 * @param report where to write a report of the run when it finishes, `--report`, for people to read before
 *   they let the bot save; see [RunReport]. Its format is [reportFormat], or else the one its extension
 *   names: `.wiki` or `.txt` for wikitext, `.md` for Markdown, `.html` or `.htm` for HTML.
 * @param reportFormat the format to write [report] in whatever its name, `--report-format`.
 * @param ask whether to show each edit's diff and ask before saving it, `--ask`; see [AskEachEdit]. Needs
 *   [save], since a dry run saves nothing to ask about.
 * @param guards the checks each edit must pass before it is saved, `--guard all` or `--guard
 *   shrink=0.2,categories`; see [EditGuards]. `null`, the default, leaves the run's own.
 * @param progress whether to show the run's progress on standard error while it is a terminal;
 *   `--no-progress` turns it off. A bot that sets its own [BotRunBuilder.progress] keeps it.
 * @param stopOnMessage whether to stop when the bot's talk page has a message it has not seen,
 *   `--stop-on-message`; see [StopPolicy.newMessages]. It joins [stopPage] rather than replacing it.
 * @param skipEditedWithin leave alone a page edited less than this long ago, `--skip-edited-within 1h`, so
 *   the bot does not step into a discussion or an edit war under way; see [BotRunBuilder.skipEditedWithin].
 * @param skipLastEditors leave alone a page whose last edit is by one of these accounts, `--skip-last-editor
 *   NAME`, once for each; see [BotRunBuilder.skipLastEditedBy].
 */
public data class CommonOptions(
    val save: Boolean = false,
    val limit: Int? = null,
    val diffLog: Path? = null,
    val skipLog: Path? = null,
    val stopPage: String? = null,
    val readDelay: Duration? = null,
    val writeDelay: Duration? = null,
    val httpConnections: Int? = null,
    val contact: String? = null,
    val state: Path? = null,
    val resume: Boolean = false,
    val trial: Boolean = false,
    @IntroducedAt("1.5.0") val stateVersion: String? = null,
    @IntroducedAt("1.5.0") val retryFailures: Boolean = false,
    @IntroducedAt("1.5.0") val report: Path? = null,
    @IntroducedAt("1.5.0") val reportFormat: ReportFormat? = null,
    @IntroducedAt("1.6.0") val ask: Boolean = false,
    @IntroducedAt("1.6.0") val guards: EditGuards? = null,
    @IntroducedAt("1.6.0") val progress: Boolean = true,
    @IntroducedAt("1.6.0") val stopOnMessage: Boolean = false,
    @IntroducedAt("1.6.0") val skipEditedWithin: Duration? = null,
    @IntroducedAt("1.6.0") val skipLastEditors: Set<String> = emptySet(),
) {
    init {
        OptionRules.require(facts())
    }

    /** What the rules every set of options keeps look at. */
    internal fun facts(): OptionRules.Facts =
        OptionRules.Facts(
            save = save,
            limit = limit,
            httpConnections = httpConnections,
            hasState = state != null,
            resume = resume,
            trial = trial,
            hasStateVersion = stateVersion != null,
            retryFailures = retryFailures,
            reportName = report?.name,
            reportFormat = reportFormat,
            ask = ask,
            skipEditedWithin = skipEditedWithin,
        )

    /** The format to write [file], the report, in: the one asked for, or else the one its name says. */
    private fun formatOf(file: Path): ReportFormat = reportFormat ?: ReportFormat.forFile(file.name)!!

    /** [config] with what these flags change about the client: its pace, its connections and its contact. */
    public fun applyTo(config: WikiConfig): WikiConfig {
        val throttle =
            if (readDelay == null && writeDelay == null) {
                config.throttle
            } else {
                Throttle(
                    read = readDelay ?: config.throttle.read,
                    write = writeDelay ?: config.throttle.write,
                )
            }
        val http =
            if (httpConnections == null) config.http
            else
                config.http.copy(
                    maxConcurrentRequests = httpConnections,
                    maxIdleConnections = httpConnections,
                )
        val userAgent = if (contact == null) config.userAgent else config.userAgent.copy(contact = contact)
        return config.copy(throttle = throttle, http = http, userAgent = userAgent)
    }

    /**
     * Applies these flags to a run on [wiki]: whether it saves, how far it goes, its stop page, its state,
     * its report, the pages it leaves alone for their last edit, and whether each edit is asked about on the
     * terminal first. A stop page, and the stop on a talk-page message, join whatever stop policy the run was
     * already given, such as a fleet's shared one, rather than replacing it: the run stops when any says so.
     *
     * The state is opened here and flushed as it is written, so it needs no closing for a bot that runs once
     * and exits. The report is told of every outcome and written when the run finishes, beside whatever
     * [BotRunBuilder.onOutcome] and [BotRunBuilder.onFinished] the bot sets, so it needs nothing from the
     * bot.
     */
    public fun applyTo(builder: BotRunBuilder, wiki: Wiki) {
        builder.dryRun = !save
        limit?.let { builder.limit = it }
        if (ask) builder.review = AskEachEdit(namespaces = wiki.namespaces)::review
        guards?.let { builder.guards = it }
        if (progress && builder.progress == null)
            builder.progress = Progress(total = null).also { it.automatic = true }
        applyStopsTo(builder, wiki)
        state?.let {
            builder.state = RunState(it, stateVersion)
            builder.resume = resume
            builder.retryFailures = retryFailures
        }
        report?.let { file ->
            builder.flagReport =
                RunReport(formatOf(file), namespaces = wiki.namespaces).also { it.file = file }
        }
    }

    /**
     * Sets up an [action run][com.fenakhay.kwikibot.bot.run.actionRun] as these flags say: dry unless
     * `--save`, `--limit`, `--ask` with [AskEachAction], the stops, the progress line, and `--state` with
     * `--resume` and `--retry-failures`. The flags that are about edits, `--guard`, `--report`, `--diff-log`
     * and the ones that leave pages alone for their last edit, are not used, since an action reads no page.
     */
    public fun applyTo(builder: ActionRunBuilder, wiki: Wiki) {
        builder.dryRun = !save
        limit?.let { builder.limit = it }
        if (ask) builder.review = AskEachAction()::review
        if (progress && builder.progress == null) builder.progress = Progress(total = null)
        stops(wiki)?.let { stops -> builder.stopPolicy = StopPolicy.allOf(builder.stopPolicy, stops) }
        state?.let {
            builder.state = RunState(it, stateVersion)
            builder.resume = resume
            builder.retryFailures = retryFailures
        }
    }

    /**
     * The stop policy these flags ask for, for starting a run with.
     *
     * The page `--stop-page` names, joined by a stop on a talk-page message under `--stop-on-message`, or
     * none. A run told to save with none logs a warning, since it cannot be stopped from the wiki.
     */
    public fun stopPolicy(wiki: Wiki): StopPolicy {
        stops(wiki)?.let {
            return it
        }
        if (save) log.warn { "--save with no --stop-page: this run cannot be stopped from the wiki" }
        return StopPolicy.NONE
    }

    /**
     * Joins the stops these flags ask for to [builder]'s own, and has it leave pages alone for their last
     * edit as they say.
     */
    private fun applyStopsTo(builder: BotRunBuilder, wiki: Wiki) {
        stops(wiki)?.let { stops ->
            builder.stopPolicy =
                if (builder.stopPolicyChosen) StopPolicy.allOf(builder.stopPolicy, stops) else stops
        }
        skipEditedWithin?.let { builder.skipEditedWithin = it }
        if (skipLastEditors.isNotEmpty()) builder.skipLastEditedBy += skipLastEditors
    }

    /** The stop page and the stop on a talk-page message these flags ask for, as one policy, or `null`. */
    private fun stops(wiki: Wiki): StopPolicy? {
        val stops =
            listOfNotNull(
                stopPage?.let { StopPolicy.page(wiki.pages, wiki.ref(it)) },
                if (stopOnMessage) StopPolicy.newMessages(wiki.users) else null,
            )
        return if (stops.size > 1) StopPolicy.allOf(*stops.toTypedArray()) else stops.singleOrNull()
    }

    /**
     * A log writing diffs to [diffLog] and skips to [skipLog], added to whatever is already in them.
     *
     * Each record is flushed as it is written, so the files are complete at any moment the bot stops.
     */
    public fun runLog(wiki: Wiki): RunLog =
        RunLog(diffs = diffLog?.appending(), skips = skipLog?.appending(), namespaces = wiki.namespaces)

    /** Reading the flags. */
    public companion object {
        /** The flags, one per line, for a bot to print in its own help. */
        public val usage: String =
            """
            --save                  save edits; without it a run only shows what it would do
            --ask                   show each edit's diff and ask before saving it; needs --save
            --guard GUARDS          stop edits that fail checks: all, or shrink[=0.3],blanking,categories,balance
            --limit N               work through at most N pages
            --diff-log FILE         write the diff of each edit to FILE
            --skip-log FILE         write each page left alone, and why, to FILE
            --stop-page TITLE       stop when TITLE says anything but "false"
            --stop-on-message       stop when the bot's talk page has a new message
            --skip-edited-within D  leave alone pages edited less than D ago: 1h
            --skip-last-editor NAME leave alone pages NAME edited last; may be given again
            --read-delay DURATION   wait at least this long between reads: 100ms
            --write-delay DURATION  wait at least this long between writes: 10s
            --http-connections N    let N requests be in flight at once
            --contact URL           where an operator can be reached, for the user agent
            --state DIR             record what the run does in DIR
            --resume                carry on from where the run recorded in --state stopped
            --retry-failures        work through only the pages that failed in --state
            --state-version V       start --state afresh when it was written by another version
            --trial                 save without the bot flag, for a trial; needs --save and --limit
            --report FILE           write a report of the run to FILE when it ends: .wiki, .md or .html
            --report-format F       write --report as wikitext, markdown or html, whatever its name
            --no-progress           draw no progress line on standard error
            """
                .trimIndent()

        /** The flag naming the state's version, read apart since it may come before `--state`. */
        private const val STATE_VERSION = "--state-version"

        /** The flag naming the report's file, read apart since `--report-format` may come before it. */
        private const val REPORT = "--report"

        /** The flag naming the report's format, read apart since it may come before `--report`. */
        private const val REPORT_FORMAT = "--report-format"

        /** The flags that take a value but are only checked once every flag has been read. */
        private val DEFERRED = setOf(STATE_VERSION, REPORT, REPORT_FORMAT)

        /** The switches read apart, since each needs a flag that may come after it. */
        private val LATE_SWITCHES = setOf("--resume", "--trial", "--retry-failures", "--ask")

        /** The flags that take nothing after them. */
        private val SWITCHES: Map<String, (CommonOptions) -> CommonOptions> =
            mapOf(
                "--save" to { it.copy(save = true) },
                "--no-progress" to { it.copy(progress = false) },
                "--stop-on-message" to { it.copy(stopOnMessage = true) },
            )

        /** The flags that take a value, and how each reads it. */
        private val VALUES: Map<String, (CommonOptions, String) -> CommonOptions> =
            mapOf(
                "--limit" to { options, value -> options.copy(limit = positive("--limit", value)) },
                "--diff-log" to { options, value -> options.copy(diffLog = Path(value)) },
                "--skip-log" to { options, value -> options.copy(skipLog = Path(value)) },
                "--stop-page" to { options, value -> options.copy(stopPage = value) },
                "--read-delay" to
                    { options, value ->
                        options.copy(readDelay = duration("--read-delay", value))
                    },
                "--write-delay" to
                    { options, value ->
                        options.copy(writeDelay = duration("--write-delay", value))
                    },
                "--http-connections" to
                    { options, value ->
                        options.copy(httpConnections = positive("--http-connections", value))
                    },
                "--contact" to { options, value -> options.copy(contact = value) },
                "--state" to { options, value -> options.copy(state = Path(value)) },
                "--guard" to { options, value -> options.copy(guards = EditGuards.parse(value)) },
                "--skip-edited-within" to
                    { options, value ->
                        options.copy(skipEditedWithin = duration("--skip-edited-within", value))
                    },
                "--skip-last-editor" to
                    { options, value ->
                        options.copy(skipLastEditors = options.skipLastEditors + value)
                    },
            )

        /**
         * Reads the common flags out of [args], and hands back everything else in the order it came.
         *
         * A flag's value may follow it or be joined to it with `=`, `--limit 10` or `--limit=10`. Everything
         * after `--` is handed back untouched. `--resume`, `--retry-failures`, `--state-version`,
         * `--report-format`, `--trial` and `--ask` may come before the flags they need.
         *
         * @throws IllegalArgumentException naming the flag, when one is missing its value or has a bad one.
         */
        public fun parse(args: List<String>): Pair<CommonOptions, List<String>> {
            var options = CommonOptions()
            val late = mutableSetOf<String>()
            val deferred = mutableMapOf<String, String>()
            val rest = mutableListOf<String>()
            var index = 0

            while (index < args.size) {
                val arg = args[index]
                val name = arg.substringBefore('=')
                val joined = if ('=' in arg) arg.substringAfter('=') else null
                val switch = SWITCHES[arg]
                val valued = VALUES[name]
                when {
                    arg == "--" -> {
                        rest += args.subList(index + 1, args.size)
                        index = args.size
                    }
                    arg in LATE_SWITCHES -> late += arg
                    switch != null -> options = switch(options)
                    valued != null || name in DEFERRED -> {
                        val value =
                            joined
                                ?: args.getOrNull(++index)
                                ?: throw IllegalArgumentException("$name needs a value")
                        if (valued != null) options = valued(options, value) else deferred[name] = value
                    }
                    else -> rest += arg
                }
                index++
            }

            return options.copy(
                resume = "--resume" in late,
                trial = "--trial" in late,
                stateVersion = deferred[STATE_VERSION],
                retryFailures = "--retry-failures" in late,
                report = deferred[REPORT]?.let(::Path),
                reportFormat = deferred[REPORT_FORMAT]?.let(::reportFormat),
                ask = "--ask" in late,
            ) to rest
        }

        /** Reads the common flags out of [args]. */
        public fun parse(args: Array<String>): Pair<CommonOptions, List<String>> = parse(args.toList())

        private fun positive(flag: String, value: String): Int =
            value.toIntOrNull()?.takeIf { it > 0 }
                ?: throw IllegalArgumentException("$flag needs a positive number, not '$value'")

        private fun reportFormat(value: String): ReportFormat =
            ReportFormat.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: throw IllegalArgumentException(
                    "$REPORT_FORMAT needs wikitext, markdown or html, not '$value'"
                )

        private fun duration(flag: String, value: String): Duration = runCatching {
            Duration.parse(value)
        }
            .getOrElse {
                throw IllegalArgumentException("$flag needs a duration such as 100ms or 10s, not '$value'")
            }
    }
}

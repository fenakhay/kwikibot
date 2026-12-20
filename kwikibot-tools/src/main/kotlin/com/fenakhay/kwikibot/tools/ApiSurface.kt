package com.fenakhay.kwikibot.tools

import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.Throttle
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.KtorTransport
import com.fenakhay.kwikibot.protocol.ParamInfo
import java.nio.file.Path
import kotlin.io.path.appendText
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking

/**
 * Wildcards covering the whole surface: every action and output format, every submodule of `query`, and
 * `main` itself.
 */
private val PATTERNS = arrayOf("main", "*", "query+*")

/**
 * Writes or checks the recorded surface.
 *
 * The first argument is the file to write. `--check` compares instead of writing, prints what changed, and
 * exits non-zero when the production wikis differ from the file. `--registry <file>` names the values the
 * library sends, so changes that touch them are marked, and `--report <file>` keeps the report as well as
 * printing it.
 */
@NotCoverable("the entry point of a program, which reads the real wikis and ends the process")
public fun main(args: Array<String>) {
    exitProcess(runBlocking { writeOrCheckSurface(args, ToolEnvironment.SYSTEM) })
}

/**
 * What [main] does with [args], reading the wikis and printing through [environment]. Returns the status to
 * exit with: 1 when a wiki could not be read or has drifted from the file, 0 otherwise. A wiki that refuses
 * or cannot be reached ends the run with one line, which also goes to the report, so the job's artifacts keep
 * the reason.
 */
internal suspend fun writeOrCheckSurface(args: Array<String>, environment: ToolEnvironment): Int {
    val options = Options.parse(args, environment.workingDirectory)
    val rendered =
        try {
            collect(options.lane, environment)
        } catch (e: WikiError) {
            val message = "${options.lane.title}: could not read the surface: ${e.message}"
            environment.log.appendLine(withoutWorkflowCommands(message))
            options.report?.let { it.createParentDirectories().writeText("$message\n") }
            return 1
        }

    if (!options.checking) {
        options.target.writeText(rendered)
        environment.output.appendLine("wrote ${options.target}")
        return 0
    }

    val recorded = if (options.target.exists()) options.target.readText() else ""
    val registry = options.registry
    val usage = if (registry != null && registry.exists()) Usage.parse(registry.readText()) else Usage.NONE
    val report = SurfaceReport.compare(Surface.parse(recorded), Surface.parse(rendered), usage)
    val markdown =
        report.render(options.lane.title, options.target.name) +
            if (report.isEmpty) ""
            else "\nReview the lines above, then run `./gradlew ${options.dumpTask}`.\n"

    environment.output.appendLine(withoutWorkflowCommands(markdown))
    options.report?.let { it.createParentDirectories().writeText(markdown) }
    val summary = environment.variables("GITHUB_STEP_SUMMARY").orEmpty()
    if (summary.isNotEmpty()) environment.workingDirectory.resolve(summary).appendText(markdown + "\n")

    return if (report.isEmpty) 0 else 1
}

private class Options(
    val target: Path,
    val checking: Boolean,
    val lane: Lane,
    val registry: Path?,
    val report: Path?,
) {
    val dumpTask: String
        get() = "wikiApiDump"

    companion object {
        /** The options [args] give, with each file in them taken from [directory] unless it names its own. */
        fun parse(args: Array<String>, directory: Path): Options {
            val valued = setOf("--lane", "--registry", "--report")
            val named =
                args.toList().windowed(2).filter { [key, _] -> key in valued }.associate { [k, v] -> k to v }
            val positional = args.filterIndexed { i, arg ->
                !arg.startsWith("--") && args.getOrNull(i - 1) !in valued
            }
            val lane =
                when (val name = named["--lane"]) {
                    null -> Lane.PRODUCTION
                    else -> Lane.valueOf(name.uppercase())
                }

            return Options(
                target = directory.resolve(positional.firstOrNull() ?: "api-surface.tsv"),
                checking = "--check" in args,
                lane = lane,
                registry = named["--registry"]?.let(directory::resolve),
                report = named["--report"]?.let(directory::resolve),
            )
        }
    }
}

/**
 * The surface [lane]'s wikis report, rendered. The reads are politely slow, and read-only, since these are
 * somebody else's production wikis. They ignore replica lag: paraminfo describes how a wiki is set up, which
 * replica lag does not change, so lag is no reason to hold it back, and left on, a lagging Wikidata fails the
 * run.
 */
private suspend fun collect(lane: Lane, environment: ToolEnvironment): String {
    val userAgent =
        UserAgent(
            "kwikibot-api-surface",
            "0.2.0",
            "https://en.wiktionary.org/wiki/User:Fenakhay",
        )

    val byWiki =
        environment.client().use { client ->
            lane.wikis.mapValues { [_, server] ->
                val transport =
                    KtorTransport(
                        client = client,
                        endpoint = ApiEndpoint(server = server),
                        userAgent = userAgent,
                        throttle = Throttle(read = 500.milliseconds, timeSource = environment.timeSource),
                        maxlag = null,
                    )

                val modules = ParamInfo(transport).modules(*PATTERNS)
                environment.log.appendLine("$server: ${modules.size} modules")
                Surface.rows(modules)
            }
        }

    return Surface.render(Surface.merge(byWiki))
}

/**
 * [text] with every line that GitHub Actions would read as a workflow command, one starting with `::`, made
 * plain text by a zero-width space between the colons. What a reference wiki says reaches the job's log, and
 * there a line such as `::error::` or `::add-mask::` would act rather than show.
 */
internal fun withoutWorkflowCommands(text: String): String =
    text.lines().joinToString("\n") { line ->
        if (line.trimStart().startsWith("::")) line.replaceFirst("::", ":\u200B:") else line
    }

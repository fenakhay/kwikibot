package com.fenakhay.kwikibot.scripting

import java.io.File
import kotlin.script.experimental.api.EvaluationResult
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.constructorArgs
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.createJvmCompilationConfigurationFromTemplate
import kotlin.script.experimental.jvmhost.createJvmEvaluationConfigurationFromTemplate
import kotlin.system.exitProcess

/**
 * Compiles and runs bot scripts, `*.bot.kts`, as [BotScript] defines them.
 *
 * `kwikibot run` reaches this through the `kotlin` tool, which fetches this library from Maven; it can also
 * be run as a main class with the script and its arguments.
 */
public object BotScripts {

    /** Runs the script named by the first of [args] with the rest, and exits with its status. */
    @JvmStatic
    public fun main(args: Array<String>) {
        exitProcess(run(args.toList(), System.err::println))
    }

    /**
     * Compiles the script at the first of [args] and runs it with the rest, writing what the compiler or the
     * script reported through [report]. A script that calls `bot { }` exits there with its status; one that
     * returns gives 0, and one that fails to compile or throws gives 1.
     */
    public fun run(args: List<String>, report: (String) -> Unit): Int {
        val path = args.firstOrNull() ?: return usage(report)
        val script = File(path)
        if (!script.isFile) {
            report("no script at $path")
            return FAILED
        }
        val result = evaluate(script, args.drop(1).toTypedArray())
        result.reports
            .filter { it.severity >= ScriptDiagnostic.Severity.WARNING }
            .forEach { report(describe(it)) }
        return when (result) {
            is ResultWithDiagnostics.Failure -> FAILED
            is ResultWithDiagnostics.Success -> statusOf(result.value, report)
        }
    }

    /** What compiling and running [script] with [args] came to. */
    public fun evaluate(script: File, args: Array<String>): ResultWithDiagnostics<EvaluationResult> {
        val compilation = createJvmCompilationConfigurationFromTemplate<BotScript>()
        val evaluation = createJvmEvaluationConfigurationFromTemplate<BotScript> { constructorArgs(args) }
        return BasicJvmScriptingHost().eval(script.toScriptSource(), compilation, evaluation)
    }

    private fun statusOf(result: EvaluationResult, report: (String) -> Unit): Int {
        val value = result.returnValue
        if (value !is ResultValue.Error) return 0
        report(value.error.stackTraceToString())
        return FAILED
    }

    private fun describe(diagnostic: ScriptDiagnostic): String {
        val where =
            diagnostic.location?.let { location ->
                "${diagnostic.sourcePath ?: "script"}:${location.start.line}:${location.start.col}: "
            }
        val cause = diagnostic.exception?.let { "\n" + it.stackTraceToString() }.orEmpty()
        return "${diagnostic.severity.name.lowercase()}: ${where.orEmpty()}${diagnostic.message}$cause"
    }

    private fun usage(report: (String) -> Unit): Int {
        report("usage: BotScripts <script.bot.kts> [arguments]")
        return USAGE
    }

    private const val FAILED = 1
    private const val USAGE = 2
}

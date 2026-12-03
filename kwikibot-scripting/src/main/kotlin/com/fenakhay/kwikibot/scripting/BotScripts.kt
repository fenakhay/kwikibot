package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.net.Kwikibot
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import kotlin.script.experimental.api.EvaluationResult
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.api.constructorArgs
import kotlin.script.experimental.api.dependencies
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.compilationCache
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.CompiledScriptJarsCache
import kotlin.script.experimental.jvmhost.createJvmCompilationConfigurationFromTemplate
import kotlin.script.experimental.jvmhost.createJvmEvaluationConfigurationFromTemplate
import kotlin.system.exitProcess

/**
 * Compiles and runs bot scripts, `*.bot.kts`, as [BotScript] defines them.
 *
 * `kwikibot run` reaches this through the `kotlin` tool, which fetches this library from Maven; it can also
 * be run as a main class with the script and its arguments.
 *
 * A script is compiled once and kept as a jar in [defaultCache], so running it again starts at once. The jar
 * is found again by a hash of the script's text and place, its dependencies, this library's version and the
 * compiler's: change any of them and the script is compiled afresh.
 */
public object BotScripts {

    /** Runs the script named by the first of [args] with the rest, and exits with its status. */
    @JvmStatic
    public fun main(args: Array<String>) {
        exitProcess(run(args.toList(), System.err::println, defaultCache()))
    }

    /**
     * Compiles the script at the first of [args] and runs it with the rest, writing what the compiler or the
     * script reported through [report]. A script that calls `bot { }` exits there with its status; one that
     * returns gives 0, and one that fails to compile or throws gives 1.
     */
    public fun run(args: List<String>, report: (String) -> Unit): Int = run(args, report, defaultCache())

    /**
     * [run], keeping compiled scripts in [cache], or compiling every time when it is `null`.
     *
     * A cache that another user owns or can write to is not used, since a jar planted there would run as this
     * user. One that is not there yet is made, readable by this user alone.
     */
    public fun run(args: List<String>, report: (String) -> Unit, cache: File?): Int {
        val path = args.firstOrNull() ?: return usage(report)
        val script = File(path)
        if (!script.isFile) {
            report("no script at $path")
            return FAILED
        }
        val usable = cache?.takeIf { ownOnly(it, report) }
        val result = evaluate(script, args.drop(1).toTypedArray(), usable)
        result.reports
            .filter { it.severity >= ScriptDiagnostic.Severity.WARNING }
            .forEach { report(describe(it)) }
        return when (result) {
            is ResultWithDiagnostics.Failure -> FAILED
            is ResultWithDiagnostics.Success -> statusOf(result.value, report)
        }
    }

    /** What compiling and running [script] with [args] came to. */
    public fun evaluate(script: File, args: Array<String>): ResultWithDiagnostics<EvaluationResult> =
        evaluate(script, args, null)

    /** What compiling and running [script] with [args] came to, keeping the compiled script in [cache]. */
    public fun evaluate(
        script: File,
        args: Array<String>,
        cache: File?,
    ): ResultWithDiagnostics<EvaluationResult> {
        val compilation = createJvmCompilationConfigurationFromTemplate<BotScript>()
        val evaluation = createJvmEvaluationConfigurationFromTemplate<BotScript> { constructorArgs(args) }
        val host =
            if (cache == null) {
                BasicJvmScriptingHost()
            } else {
                BasicJvmScriptingHost(
                    ScriptingHostConfiguration {
                        jvm {
                            compilationCache(
                                CompiledScriptJarsCache { source, config -> jarFor(cache, source, config) }
                            )
                        }
                    }
                )
            }
        return host.eval(script.toScriptSource(), compilation, evaluation)
    }

    /**
     * Where compiled scripts are kept: `KWIKIBOT_SCRIPT_CACHE`, or `kwikibot/scripts` in the user's cache
     * directory, `XDG_CACHE_HOME` or `~/.cache`, and `LOCALAPPDATA` on Windows. `KWIKIBOT_SCRIPT_CACHE=none`
     * turns the cache off.
     */
    public fun defaultCache(): File? = cacheIn(System.getenv())

    internal fun cacheIn(environment: Map<String, String>): File? {
        val chosen = environment["KWIKIBOT_SCRIPT_CACHE"]?.takeIf { it.isNotBlank() }
        if (chosen == "none") return null
        if (chosen != null) return File(chosen)
        val base =
            environment["XDG_CACHE_HOME"]?.takeIf { it.isNotBlank() }
                ?: environment["LOCALAPPDATA"]?.takeIf { it.isNotBlank() }
                ?: System.getProperty("user.home")?.let { "$it/.cache" }
                ?: return null
        return File(File(base, "kwikibot"), "scripts")
    }

    /** The jar [source] compiles to under [config], named by a hash of everything that goes into it. */
    private fun jarFor(cache: File, source: SourceCode, config: ScriptCompilationConfiguration): File {
        val digest = MessageDigest.getInstance("SHA-256")
        for (part in
            listOf(
                Kwikibot.version,
                KotlinVersion.CURRENT.toString(),
                source.locationId.orEmpty(),
                config[ScriptCompilationConfiguration.dependencies].orEmpty().joinToString("\n"),
                source.text,
            )) {
            digest.update(part.length.toString().toByteArray())
            digest.update(':'.code.toByte())
            digest.update(part.toByteArray())
        }
        return File(cache, digest.digest().joinToString("") { "%02x".format(it) } + ".jar")
    }

    /**
     * Whether [cache] is this user's alone, creating it so if it is not there. Where the file system has no
     * POSIX permissions, as on Windows, a directory under the user's profile is taken as theirs.
     */
    private fun ownOnly(cache: File, report: (String) -> Unit): Boolean {
        val path = cache.toPath()
        val posix = "posix" in path.fileSystem.supportedFileAttributeViews()
        try {
            if (!Files.isDirectory(path)) {
                if (posix) {
                    path.parent?.let { Files.createDirectories(it) }
                    Files.createDirectory(path, PosixFilePermissions.asFileAttribute(OWNER_ONLY))
                } else {
                    Files.createDirectories(path)
                }
            }
            if (!posix) return true
            val writable = Files.getPosixFilePermissions(path).intersect(WRITE_BY_OTHERS).isNotEmpty()
            val mine = Files.getOwner(path).name == System.getProperty("user.name")
            if (mine && !writable) return true
            report("warning: not caching compiled scripts in $cache, which others can write to; chmod 700 it")
        } catch (e: java.io.IOException) {
            report("warning: not caching compiled scripts in $cache: ${e.message}")
        }
        return false
    }

    private val OWNER_ONLY: Set<PosixFilePermission> =
        setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.OWNER_EXECUTE,
        )

    private val WRITE_BY_OTHERS: Set<PosixFilePermission> =
        setOf(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE)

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

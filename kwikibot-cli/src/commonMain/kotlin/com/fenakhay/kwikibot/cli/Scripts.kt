package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.net.Kwikibot
import com.fenakhay.kwikibot.net.displayable
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory

/**
 * Runs a bot script, `*.bot.kts`, through the `kotlin` tool.
 *
 * The tool fetches `kwikibot-scripting` of this version from Maven, which compiles the script with kwikibot
 * imported and runs it with what follows it on the command line. A JDK and a `kotlin` at least as new as the
 * one kwikibot is built with are all that is needed: no Gradle project.
 *
 * A name that is not a file, such as `replace`, runs the script of that name bundled with this version, which
 * `kwikibot scripts` lists.
 *
 * The arguments `[scripts.<name>]` in `kwikibot.toml` gives the script go before those on the command line,
 * so the command line wins.
 */
internal class RunScript(private val environment: CliEnvironment) : SuspendingCliktCommand(name = "run") {
    override fun help(context: Context): String = "Run a bot script, a .bot.kts file."

    override val treatUnknownOptionsAsArgs: Boolean = true

    init {
        context { allowInterspersedArgs = false }
    }

    private val kotlin: String? by
        option(
            "--kotlin",
            help = "The kotlin tool to run the script with. Defaults to KOTLIN_HOME's, then PATH's.",
        )

    private val scriptingVersion: String by
        option("--scripting-version", help = "The kwikibot-scripting version to fetch.")
            .default(Kwikibot.version)

    private val repositories: List<String> by
        option("--repository", help = "A Maven repository to fetch from as well as Maven Central.").multiple()

    private val script: String by argument(help = "The .bot.kts script, or a bundled script's name.")

    private val scriptArguments: List<String> by argument(help = "What the script is given.").multiple()

    override suspend fun run() {
        val file = scriptFile()
        val defaults = scriptDefaults()
        if (defaults.isNotEmpty()) {
            echo(
                displayable("${BotConfig.FILE_NAME} gives $scriptName: ${defaults.joinToString(" ")}"),
                err = true,
            )
        }
        val launch = KotlinLaunch(environment, kotlin, scriptingVersion, repositories)
        launch(
            currentContext.readEnvvar("KOTLIN_HOME"),
            SCRIPTS_MAIN,
            listOf(file.toString()) + defaults + scriptArguments,
        )
    }

    /** What `[scripts.<name>]` knows [script] by: a bundled script's name, or a file's without `.bot.kts`. */
    private val scriptName: String
        get() =
            if (SystemFileSystem.exists(Path(script))) Path(script).name.removeSuffix(".bot.kts") else script

    /**
     * The arguments `[scripts.<name>]` of the configuration the script will read gives it, to go before its
     * own so that those win. A configuration that cannot be read gives none, and the script reports it. One
     * found in the working directory may not name a file for the script to write to, as `BotConfig.find`
     * refuses it.
     */
    private fun scriptDefaults(): List<String> {
        val path = environment.configFile() ?: return emptyList()
        val config = runCatching { BotConfig.read(path) }.getOrNull() ?: return emptyList()
        val defaults = config.scripts[scriptName] ?: return emptyList()
        if (path == environment.workingDirectoryFile && defaults.writesFiles) {
            throw CliktError(
                displayable(
                    "${BotConfig.FILE_NAME} in the working directory would have $scriptName write to a " +
                        "file it names; set KWIKIBOT_CONFIG to its absolute path if you trust it"
                )
            )
        }
        return defaults.arguments
    }

    /** The file [script] names, or the bundled script of that name written out to run. */
    private fun scriptFile(): Path {
        if (SystemFileSystem.exists(Path(script))) return Path(script)
        val bundled =
            bundledScript(script)
                ?: throw CliktError(
                    displayable(
                        "no script at $script, and no bundled script of that name; see kwikibot scripts"
                    )
                )
        val file = Path(SystemTemporaryDirectory, "kwikibot-${Kwikibot.version}-${bundled.name}.bot.kts")
        writeReplacing(file, bundled.text)
        return file
    }
}

/**
 * Starts `kwikibot shell`: Kotlin a line at a time against the wiki, through the `kotlin` tool as [RunScript]
 * runs a script.
 *
 * Read-only unless given `--save`, and then each change is shown and asked about before it is sent.
 */
internal class RunShell(private val environment: CliEnvironment) : SuspendingCliktCommand(name = "shell") {
    override fun help(context: Context): String = "Run Kotlin a line at a time against the wiki."

    override val treatUnknownOptionsAsArgs: Boolean = true

    init {
        context { allowInterspersedArgs = false }
    }

    private val kotlin: String? by
        option(
            "--kotlin",
            help = "The kotlin tool to run the shell with. Defaults to KOTLIN_HOME's, then PATH's.",
        )

    private val scriptingVersion: String by
        option("--scripting-version", help = "The kwikibot-scripting version to fetch.")
            .default(Kwikibot.version)

    private val repositories: List<String> by
        option("--repository", help = "A Maven repository to fetch from as well as Maven Central.").multiple()

    private val flags: List<String> by
        argument(help = "The common flags, and --anonymous to start without logging in.").multiple()

    override suspend fun run() {
        val launch = KotlinLaunch(environment, kotlin, scriptingVersion, repositories)
        launch(currentContext.readEnvvar("KOTLIN_HOME"), SHELL_MAIN, flags)
    }
}

/**
 * Runs [main] of `kwikibot-scripting` at [version] with arguments, through the `kotlin` tool: [kotlin], or
 * `KOTLIN_HOME`'s, or the one on `PATH`.
 */
private class KotlinLaunch(
    private val environment: CliEnvironment,
    private val kotlin: String?,
    private val version: String,
    private val repositories: List<String>,
) {
    operator fun invoke(kotlinHome: String?, main: String, arguments: List<String>) {
        val name = main.substringAfterLast('.').lowercase()
        val bootstrap = Path(SystemTemporaryDirectory, "kwikibot-$name-$version.main.kts")
        writeReplacing(bootstrap, bootstrapScript(version, repositories, main))
        val tool = kotlin ?: kotlinHome?.let { "$it/bin/kotlin" } ?: "kotlin"
        val status = environment.processes(listOf(tool, bootstrap.toString()) + arguments)
        if (status != 0) throw ProgramResult(status)
    }
}

/** Lists the bot scripts bundled with this version. */
internal class ListScripts : SuspendingCliktCommand(name = "scripts") {
    override fun help(context: Context): String = "List the bot scripts kwikibot run knows by name."

    override suspend fun run() {
        val width = BUNDLED_SCRIPTS.map { it.name.length }.max()
        for (script in BUNDLED_SCRIPTS) echo(script.name.padEnd(width + 2) + script.summary)
        echo()
        echo("Run one with: kwikibot run <name> --contact <your user page> [its arguments]")
        echo("Copy one to change it with: kwikibot init-script --from <name>")
    }
}

/** Writes a starter bot script. */
internal class InitScript : SuspendingCliktCommand(name = "init-script") {
    override fun help(context: Context): String = "Write a starter bot script to run with kwikibot run."

    private val out: Path by
        option("--out", help = "Where to write it.").convert { Path(it) }.default(Path("bot.bot.kts"))

    private val force: Boolean by option("--force", help = "Overwrite an existing file.").flag()

    private val from: String? by option("--from", help = "A bundled script to start from, by name.")

    override suspend fun run() {
        val name = from
        val text =
            if (name == null) {
                SCRIPT_STARTER
            } else {
                val bundled =
                    bundledScript(name)
                        ?: throw CliktError(
                            displayable("no bundled script named $name; see kwikibot scripts")
                        )
                bundled.text
            }
        if (SystemFileSystem.exists(out) && !force) {
            throw CliktError(displayable("$out already exists; pass --force to overwrite it"))
        }
        writeReplacing(out, text)
        echo(displayable("wrote $out"))
        echo(displayable("Run it with: kwikibot run $out --contact <your user page>"))
    }
}

/**
 * The script the `kotlin` tool runs: it fetches `kwikibot-scripting` at [version], from Maven Central and
 * [repositories], and hands it the bot script and its arguments.
 */
internal fun bootstrapScript(
    version: String,
    repositories: List<String>,
    main: String = SCRIPTS_MAIN,
): String = buildString {
    for (repository in repositories) appendLine("@file:Repository(${kotlinString(repository)})")
    appendLine("@file:DependsOn(${kotlinString("com.fenakhay.kwikibot:kwikibot-scripting:$version")})")
    appendLine()
    appendLine("$main.main(args)")
}

/** What runs a bot script. */
internal const val SCRIPTS_MAIN: String = "com.fenakhay.kwikibot.scripting.BotScripts"

/** What runs the shell. */
internal const val SHELL_MAIN: String = "com.fenakhay.kwikibot.scripting.BotShell"

/** [text] as a Kotlin string literal that reads back as exactly [text]. */
private fun kotlinString(text: String): String = buildString {
    append('"')
    for (char in text) {
        when (char) {
            '\\',
            '"',
            '$' -> append('\\').append(char)
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(char)
        }
    }
    append('"')
}

/** What `kwikibot init-script` writes: a bot that reads one page and adds a line to it. */
internal val SCRIPT_STARTER: String =
    """
    |bot {
    |    val report =
    |        wiki.botRun(options.stopPolicy(wiki)) {
    |            options.applyTo(this, wiki)
    |            source(flowOf(wiki.ref("User:${'$'}{wiki.identity.name}/sandbox")))
    |            transform { page -> Edit(page.text + "\nHello from kwikibot.", "Saying hello") }
    |        }
    |    println(report)
    |    0
    |}
    |"""
        .trimMargin()

/**
 * A bot script bundled with the command, from `scripts/` in the source.
 *
 * @property name what `kwikibot run` knows it by.
 * @property summary what it does, in a line.
 * @property text the script.
 */
internal data class BundledScript(val name: String, val summary: String, val text: String)

/** The bundled script named [name], or `null`. */
internal fun bundledScript(name: String): BundledScript? = BUNDLED_SCRIPTS.firstOrNull { it.name == name }

/** Runs [command] with this process's standard streams and waits for it, giving its exit status. */
internal expect fun runProcess(command: List<String>): Int

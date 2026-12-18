package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.BotConfig
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.groups.default
import com.github.ajalt.clikt.parameters.groups.mutuallyExclusiveOptions
import com.github.ajalt.clikt.parameters.groups.single
import com.github.ajalt.clikt.parameters.options.check
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.options.switch
import com.github.ajalt.clikt.parameters.types.choice
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** The commands for running a bot on Wikimedia Toolforge. */
internal class Toolforge : SuspendingCliktCommand(name = "toolforge") {
    override fun help(context: Context): String = "Run a bot on Wikimedia Toolforge."

    override suspend fun run(): Unit = Unit
}

/**
 * Writes the `jobs.yaml` that runs a bot's jar on Toolforge, and says what to do on Toolforge next.
 *
 * The configuration it reads is the bot's own `kwikibot.toml`, for the names of the environment variables its
 * credentials are in and for the contact its User-Agent needs. It never reads what those variables hold.
 */
internal class ToolforgeInit(private val environment: CliEnvironment) :
    SuspendingCliktCommand(name = "init") {
    override fun help(context: Context): String = "Write a jobs.yaml that runs a bot's jar on Toolforge."

    override fun helpEpilog(context: Context): String =
        "The job runs java -jar on the $JDK_IMAGE image, in the tool's home directory. It is written to a " +
            "file of its own: init never adds to an existing jobs.yaml. Toolforge runs the command through " +
            "/bin/sh, so every word that needs it is in single quotes, and nothing in the jar path or the " +
            "arguments is expanded by the shell, \$TOOL_DATA_DIR included."

    private val name: String by
        option("--name", help = "Job name: lower-case letters, digits, dashes and dots, up to 52.")
            .required()
            .check({ "Toolforge takes up to $JOB_NAME_MAX_LENGTH lower-case letters, digits, '-' and '.'" }) {
                isJobName(it)
            }

    private val jar: String by
        option("--jar", help = "The bot's jar on Toolforge, relative to the tool's home directory.")
            .required()
            .check("must not be empty") { it.isNotEmpty() }

    private val kind: JobKind by
        mutuallyExclusiveOptions(
                option(
                        "--schedule",
                        metavar = "CRON",
                        help = "Run on a schedule: five cron fields, or a macro such as @daily.",
                    )
                    .convert { schedule ->
                        if (isSchedule(schedule)) JobKind.Scheduled(schedule)
                        else fail("expected five cron fields or one of ${SCHEDULE_MACROS.joinToString()}")
                    },
                option(help = "Run all the time, started again whenever it stops.")
                    .switch("--continuous" to JobKind.Continuous),
            )
            .single()
            .default(JobKind.OneOff)

    private val arguments: List<String> by
        option("--args", metavar = "ARG", help = "An argument for the bot. Repeat it for each.").multiple()

    private val javaOptions: List<String> by
        option("--java-option", metavar = "OPT", help = "An option for java. Repeat it for each.").multiple()

    private val mem: String? by
        option("--mem", help = "Memory limit, such as 512Mi or 1Gi. Toolforge's default is 512Mi.").check(
            "expected a quantity such as 512Mi or 1Gi"
        ) {
            isQuantity(it)
        }

    private val cpu: String? by
        option("--cpu", help = "CPU limit, such as 0.5 or 1. Toolforge's default is 0.1.").check(
            "expected a quantity such as 0.5 or 1"
        ) {
            isQuantity(it)
        }

    private val emails: String? by
        option("--emails", help = "When Toolforge emails the tool's maintainers. Its default is none.")
            .choice("none", "all", "onfinish", "onfailure")

    private val mount: String? by
        option(
                "--mount",
                help =
                    "Whether the job sees Toolforge's shared disk, /public/dumps among it. " +
                        "The JDK image does.",
            )
            .choice("all", "none")

    private val state: String? by
        option("--state", metavar = "DIR", help = "Run state directory. Adds --state DIR --resume.").check(
            "must not be empty"
        ) {
            it.isNotEmpty()
        }

    private val configPath: Path? by
        option(
                "--config",
                help = "The bot's kwikibot.toml. Defaults to the first kwikibot.toml on the search path.",
            )
            .convert { Path(it) }

    private val out: Path by
        option("--output", help = "Where to write the job.").convert { Path(it) }.default(Path("jobs.yaml"))

    private val force: Boolean by option("--force", help = "Overwrite an existing file.").flag()

    override suspend fun run() {
        if (SystemFileSystem.exists(out) && !force) {
            throw CliktError("$out already exists; pass --force to overwrite it")
        }
        val config = (configPath ?: environment.configFile())?.let(::readConfiguration)

        val job = ToolforgeJob(name, command(), kind, mem = mem, cpu = cpu, emails = emails, mount = mount)
        writeReplacing(out, job.yaml())
        echo("wrote $out")

        warnAboutContact(config)
        envvars(config ?: template)
        echo("Then load the job from the tool's home directory:")
        echo("  toolforge jobs load ${shellWord(out.name)}")
    }

    /** `java`, its options, the jar, the state flags and then the bot's own arguments. */
    private fun command(): List<String> = buildList {
        add("java")
        addAll(javaOptions)
        add("-jar")
        add(jar)
        state?.let { addAll(listOf("--state", it, "--resume")) }
        addAll(arguments)
    }

    /** Warns when the job's User-Agent would have no contact an operator can reach. */
    private fun warnAboutContact(config: BotConfig?) {
        val problem =
            when {
                config == null -> "no kwikibot.toml was found"
                config.bot.contact.isBlank() -> "[bot] contact is empty"
                config.bot.contact == template.bot.contact -> "[bot] contact is the one init-config writes"
                else -> return
            }
        echo(
            "warning: $problem, so the bot's User-Agent names no contact of yours, which Wikimedia " +
                "requires. Set [bot] contact in the bot's kwikibot.toml.",
            err = true,
        )
    }

    /**
     * Prints the `toolforge envvars create` line for each credential variable of [config], with no value.
     *
     * Only for a name Toolforge takes, which needs no quoting; any other gets a warning instead, the name
     * written as a YAML string so that a line break or a terminal control in it shows rather than acts.
     */
    private fun envvars(config: BotConfig) {
        val variables = config.credentialVariables()
        if (variables.isEmpty()) {
            echo("The configuration names no credentials, so there is no envvar to create.")
            return
        }
        echo("Create the envvars the credentials are read from; each command asks for its value:")
        variables.filter(::isEnvvarName).forEach { echo("  toolforge envvars create ${shellWord(it)}") }
        variables.filterNot(::isEnvvarName).forEach {
            echo(
                "warning: Toolforge refuses ${yamlString(it)} as an envvar name: it takes four or more " +
                    "upper-case letters, digits and underscores, not starting with a digit or TOOL_.",
                err = true,
            )
        }
    }

    private companion object {
        /** What `kwikibot init-config` writes, which stands in for a bot that has no configuration yet. */
        val template: BotConfig by lazy { BotConfig.parse(BotConfig.template()) }
    }
}

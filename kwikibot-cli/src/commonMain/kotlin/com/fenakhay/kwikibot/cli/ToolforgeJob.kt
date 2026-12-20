package com.fenakhay.kwikibot.cli

/**
 * The Toolforge image a job runs a jar on: the newest JDK Toolforge offers, which runs the Java 21 bytecode
 * the library is built for.
 */
internal const val JDK_IMAGE: String = "jdk21"

/** When a Toolforge job runs. */
internal sealed interface JobKind {
    /** Once, when the file is loaded, and never again. */
    data object OneOff : JobKind

    /**
     * On [schedule], a cron expression of five fields or one of the macros Toolforge spreads over their
     * period, such as `@daily`.
     */
    data class Scheduled(val schedule: String) : JobKind

    /** All the time: Toolforge starts it again whenever it stops. */
    data object Continuous : JobKind
}

/**
 * One job of the `jobs.yaml` that `toolforge jobs load` reads.
 *
 * @param name the job's name, which Toolforge keeps it under.
 * @param command the words of the command. Toolforge runs the command through `/bin/sh`, so [commandLine]
 *   quotes every word that needs it.
 * @param kind when it runs.
 * @param image the image it runs on.
 * @param mem its memory limit, or `null` for the Toolforge default.
 * @param cpu its CPU limit, or `null` for the Toolforge default.
 * @param emails when Toolforge emails the tool's maintainers about it, or `null` for the Toolforge default.
 * @param mount whether the job sees Toolforge's shared disk, `/public/dumps` and the tool's home among it:
 *   `all` or `none`, or `null` for the image's default, which for a pre-built image such as the JDK's is
 *   `all`.
 */
internal data class ToolforgeJob(
    val name: String,
    val command: List<String>,
    val kind: JobKind,
    val image: String = JDK_IMAGE,
    val mem: String? = null,
    val cpu: String? = null,
    val emails: String? = null,
    val mount: String? = null,
) {
    /** [command] as one line for `/bin/sh`, each word that is not plainly safe in single quotes. */
    val commandLine: String
        get() = command.joinToString(" ", transform = ::shellWord)

    /**
     * This job as a `jobs.yaml` of one entry, its fields in the order the Toolforge documentation lists them.
     * Every string is double-quoted, so no value can be read back as a number, a boolean or anything else.
     */
    fun yaml(): String {
        val fields = buildList {
            add("name" to yamlString(name))
            add("command" to yamlString(commandLine))
            add("image" to yamlString(image))
            when (kind) {
                is JobKind.OneOff -> Unit
                is JobKind.Scheduled -> add("schedule" to yamlString(kind.schedule))
                is JobKind.Continuous -> add("continuous" to "true")
            }
            mem?.let { add("mem" to yamlString(it)) }
            cpu?.let { add("cpu" to yamlString(it)) }
            emails?.let { add("emails" to yamlString(it)) }
            mount?.let { add("mount" to yamlString(it)) }
        }
        return fields.joinToString("") { "  ${it.first}: ${it.second}\n" }.replaceFirst("  ", "- ")
    }
}

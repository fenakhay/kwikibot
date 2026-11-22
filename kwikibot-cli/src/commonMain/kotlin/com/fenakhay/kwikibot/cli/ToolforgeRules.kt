package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.bot.BotConfig

/**
 * A job name Toolforge takes: a lower-case DNS name, of letters, digits, dashes and dots, each dot-separated
 * part starting and ending with a letter or digit.
 */
private val JOB_NAME = Regex("[a-z0-9]([-a-z0-9]*[a-z0-9])?([.][a-z0-9]([-a-z0-9]*[a-z0-9])?)*")

/** The longest job name Toolforge takes, which is what a Kubernetes cron job allows. */
internal const val JOB_NAME_MAX_LENGTH: Int = 52

/** The schedule macros Toolforge takes, each run at a time it picks within the period. */
internal val SCHEDULE_MACROS: List<String> = listOf("@hourly", "@daily", "@weekly", "@monthly", "@yearly")

/** How many space-separated fields a cron expression has. */
private const val CRON_FIELDS = 5

/** One field of a cron expression: numbers, names, `*`, ranges, lists and steps. */
private val CRON_FIELD = Regex("[0-9A-Za-z*,/-]+")

/** A Kubernetes quantity, such as `512Mi`, `1Gi`, `0.5` or `500m`. */
private val QUANTITY = Regex("[0-9]+([.][0-9]+)?(Ki|Mi|Gi|Ti|Pi|Ei|n|u|m|k|M|G|T|P|E)?")

/** An envvar name Toolforge takes: upper case, as a shell variable is named. */
private val ENVVAR_NAME = Regex("[A-Z_][A-Z0-9_]*")

/** The shortest envvar name Toolforge takes. */
private const val ENVVAR_MIN_LENGTH = 4

/** The prefix of the envvars Toolforge sets itself, which a tool cannot. */
private const val SYSTEM_ENVVAR_PREFIX = "TOOL_"

/** Whether Toolforge takes [name] as the name of a job. */
internal fun isJobName(name: String): Boolean = name.length <= JOB_NAME_MAX_LENGTH && JOB_NAME.matches(name)

/** Whether Toolforge takes [schedule]: five cron fields separated by spaces, or one of [SCHEDULE_MACROS]. */
internal fun isSchedule(schedule: String): Boolean {
    if (schedule.startsWith("@")) return schedule in SCHEDULE_MACROS
    val fields = schedule.split(' ').filter { it.isNotEmpty() }
    return fields.size == CRON_FIELDS && fields.all(CRON_FIELD::matches)
}

/** Whether [text] is a Kubernetes quantity, as `--mem` and `--cpu` take. */
internal fun isQuantity(text: String): Boolean = QUANTITY.matches(text)

/** Whether `toolforge envvars create` takes [name]. */
internal fun isEnvvarName(name: String): Boolean =
    name.length >= ENVVAR_MIN_LENGTH && ENVVAR_NAME.matches(name) && !name.startsWith(SYSTEM_ENVVAR_PREFIX)

/**
 * The environment variables [BotConfig.credentials] reads the secrets of this configuration from: the bot
 * password's, the OAuth 2.0 token's and the four of an OAuth 1.0a consumer, for those it configures.
 */
internal fun BotConfig.credentialVariables(): List<String> =
    (listOfNotNull(login?.passwordEnv, oauth?.tokenEnv) + oauth1?.variables.orEmpty()).distinct()

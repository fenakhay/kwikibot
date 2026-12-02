package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.bot.source.PageSourceSpec

/**
 * A script's own arguments: what `bot { }` leaves in `arguments` once the common flags are read.
 *
 * Options that take a value are named in [valued], `--from x` or `--from=x`, and switches in [flags]. What is
 * left are page sources, `cat:English lemmas` and the like. Anything else that starts with `--` is a mistake,
 * and so is a required option that is missing: both are a [ScriptUsage], which `bot { }` answers by printing
 * [usage] and exiting with 2.
 *
 * ```
 * val given = ScriptArguments(arguments, "replace --from TEXT --to TEXT SOURCE...", setOf("--from", "--to"))
 * val from = given.required("--from")
 * ```
 *
 * @param arguments what the script was given.
 * @param usage how the script is called, shown when it is called wrongly.
 * @param valued the options that take a value.
 * @param flags the switches, which take none.
 */
public class ScriptArguments(
    arguments: List<String>,
    public val usage: String,
    valued: Set<String> = emptySet(),
    flags: Set<String> = emptySet(),
) {
    private val values = mutableMapOf<String, MutableList<String>>()
    private val switches = mutableSetOf<String>()

    /** What is left once the options are taken out, in order: the page sources. */
    public val rest: List<String>

    init {
        val left = mutableListOf<String>()
        var index = 0
        while (index < arguments.size) {
            val argument = arguments[index]
            val name = argument.substringBefore('=')
            when {
                name in valued -> {
                    val value =
                        if ('=' in argument) argument.substringAfter('=')
                        else arguments.getOrNull(++index) ?: throw ScriptUsage("$name needs a value", usage)
                    values.getOrPut(name) { mutableListOf() } += value
                }
                argument in flags -> switches += argument
                argument.startsWith("--") -> throw ScriptUsage("unknown option $argument", usage)
                else -> left += argument
            }
            index++
        }
        rest = left
    }

    /** The last value given for [name], or `null`. */
    public fun value(name: String): String? = values[name]?.lastOrNull()

    /** Every value given for [name], in order. */
    public fun values(name: String): List<String> = values[name].orEmpty()

    /** The value given for [name], which the script cannot do without. */
    public fun required(name: String): String = value(name) ?: throw ScriptUsage("$name is required", usage)

    /** Whether the switch [name] was given. */
    public fun flag(name: String): Boolean = name in switches

    /**
     * The pages [rest] names, or those [default] names when it names none.
     *
     * @throws ScriptUsage when neither names any.
     */
    public fun sources(default: String? = null): PageSource {
        val specs = rest.ifEmpty { listOfNotNull(default) }
        if (specs.isEmpty()) fail("name the pages to work on, such as cat:Name or page:Title")
        return try {
            PageSourceSpec.parseAll(specs)
        } catch (e: IllegalArgumentException) {
            throw ScriptUsage(e.message ?: "a page source cannot be read", usage, e)
        }
    }

    /** Stops the script as called wrongly, saying [problem]. */
    public fun fail(problem: String): Nothing = throw ScriptUsage(problem, usage)
}

/**
 * A script called wrongly, which `bot { }` reports with its [usage] and an exit status of 2, rather than as a
 * stack trace.
 *
 * @param problem what was wrong.
 * @param usage how the script is called.
 * @param cause what the problem was found from, if anything.
 */
public class ScriptUsage(problem: String, public val usage: String, cause: Throwable? = null) :
    Exception(problem, cause)

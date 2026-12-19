package com.fenakhay.kwikibot.scripting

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

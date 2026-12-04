package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.net.displayable
import java.io.File
import java.io.IOException
import kotlin.script.experimental.api.ScriptDiagnostic

/**
 * Reads lines, runs each as Kotlin with [eval], and shows what it came to, until `:quit` or the end of the
 * input.
 *
 * A line whose brackets, braces or strings are still open goes on to the next. Everything shown that came
 * from a value, a wiki's text among them, has its control characters escaped, so it cannot move the cursor or
 * rewrite the terminal.
 *
 * @param eval runs one entry.
 * @param input the next line typed, or `null` at the end.
 * @param output writes to the terminal, without adding a line break.
 */
internal class Shell(
    private val eval: (String) -> ReplEngine.Outcome,
    private val input: () -> String?,
    private val output: (String) -> Unit,
) {
    private var lastError: Throwable? = null

    /** Runs until `:quit` or the end of the input. */
    fun run() {
        var going = true
        while (going) {
            going = read()?.let(::handle) ?: false
        }
        output("\n")
    }

    /** Runs or obeys [entry]; `false` when it ends the shell. */
    private fun handle(entry: String): Boolean {
        val command = entry.trim()
        if (command.startsWith(":") && '\n' !in command) return command(command)
        if (command.isNotEmpty()) show(eval(entry))
        return true
    }

    /** One entry: a line, and the lines after it while it is unfinished. `null` at the end of the input. */
    private fun read(): String? {
        output(PROMPT)
        val first = input() ?: return null
        val entry = StringBuilder(first)
        while (Unfinished.check(entry)) {
            output(MORE)
            entry.append('\n').append(input() ?: return null)
        }
        return entry.toString()
    }

    /** Does [command]; `false` when it ends the shell. */
    private fun command(command: String): Boolean {
        val name = command.substringBefore(' ')
        val argument = command.substringAfter(' ', "").trim()
        when (name) {
            ":quit",
            ":q" -> return false
            ":help" -> line(HELP)
            ":imports" -> IMPORTS.forEach { line("import $it") }
            ":paste" -> paste()
            ":load" -> load(argument)
            ":trace" ->
                line(
                    lastError?.stackTraceToString()?.let { displayable(it, multiline = true) }
                        ?: "no error yet"
                )
            else -> line("unknown command $name; :help lists them")
        }
        return true
    }

    private fun paste() {
        line("// pasting: end with an empty line")
        val lines = generateSequence { input()?.takeIf { it.isNotEmpty() } }.toList()
        if (lines.isNotEmpty()) show(eval(lines.joinToString("\n")))
    }

    private fun load(path: String) {
        if (path.isEmpty()) return line("error: :load needs a file")
        val code =
            try {
                File(path).readText()
            } catch (e: IOException) {
                return line("error: cannot read $path: ${e.message}")
            }
        show(eval(code))
    }

    private fun show(outcome: ReplEngine.Outcome) {
        when (outcome) {
            is ReplEngine.Outcome.Value ->
                line("${outcome.name}: ${shortType(outcome.type)} = ${render(outcome.value)}")
            is ReplEngine.Outcome.Nothing -> Unit
            is ReplEngine.Outcome.NotCompiled ->
                outcome.reports.filter { it.isError() }.forEach { line(describe(it)) }
            is ReplEngine.Outcome.Threw -> {
                lastError = outcome.error
                val message =
                    outcome.error.message?.takeIf { it.isNotBlank() } ?: outcome.error::class.simpleName
                line("error: ${displayable(message.orEmpty())}")
            }
        }
    }

    private fun line(text: String) = output(text + "\n")

    private fun ScriptDiagnostic.isError(): Boolean = severity >= ScriptDiagnostic.Severity.ERROR

    private fun describe(report: ScriptDiagnostic): String {
        val where = report.location?.start?.let { "line ${it.line}:${it.col}: " }.orEmpty()
        return "error: $where${displayable(report.message)}"
    }

    internal companion object {
        const val PROMPT = "kwikibot> "
        const val MORE = "     ...> "
        const val SHOWN_ITEMS = 20
        const val SHOWN_CHARACTERS = 2000

        val HELP =
            """
            Each line is Kotlin, run against the wiki: wiki, options and config are in scope, and so are
              await { … }        run something that suspends, such as await { pages.content(ref("X")) }
              page(title)        the page as the wiki has it, or null
              text(title)        its wikitext
              parse(text)        the wikitext parsed
              ref(title)         the page, to hand to the services
              list(source, n)    the first n pages a source names, such as list("cat:English lemmas", 5)
              diff(old, new)     a unified diff
            Commands:
              :paste             read lines until an empty one, then run them together
              :load FILE         run a file
              :imports           list what every line imports
              :trace             show where the last error was thrown
              :quit              leave, as Ctrl-D does
            """
                .trimIndent()

        /** [type] without its packages: `kotlin.collections.List<kotlin.String>` as `List<String>`. */
        fun shortType(type: String): String = type.replace(Regex("""\b(?:[a-z][a-z0-9_]*\.)+(?=[A-Z])"""), "")

        /**
         * [value] as a line or a few, cut short past [SHOWN_ITEMS] items or [SHOWN_CHARACTERS] characters.
         */
        fun render(value: Any?): String {
            val text =
                when (value) {
                    is String -> "\"$value\""
                    is Collection<*> -> items(value.take(SHOWN_ITEMS + 1), value.size)
                    is Array<*> -> items(value.take(SHOWN_ITEMS + 1), value.size)
                    else -> value.toString()
                }
            val cut =
                if (text.length <= SHOWN_CHARACTERS) text
                else "${text.take(SHOWN_CHARACTERS)}… ($SHOWN_CHARACTERS of ${text.length} characters)"
            return displayable(cut, multiline = value !is String)
        }

        private fun items(items: List<Any?>, size: Int): String {
            val shown = items.take(SHOWN_ITEMS).joinToString(", ", "[", "")
            return if (size > SHOWN_ITEMS) "$shown, …] ($size)" else "$shown]"
        }
    }
}

/** Whether an entry is still open: a bracket, a brace, a string or a comment not yet closed. */
internal object Unfinished {

    fun check(code: CharSequence): Boolean {
        var depth = 0
        var index = 0
        while (index < code.length) {
            val skipped = skip(code, index) ?: return true
            if (skipped != index) {
                index = skipped
                continue
            }
            when (code[index]) {
                '(',
                '[',
                '{' -> depth++
                ')',
                ']',
                '}' -> depth--
            }
            index++
        }
        return depth > 0
    }

    /**
     * Where the comment, string or character at [index] ends, [index] itself when there is none there, or
     * `null` when it runs past the end of [code] and so goes on to the next line.
     */
    private fun skip(code: CharSequence, index: Int): Int? =
        when {
            code.startsWith("//", index) -> code.indexOf('\n', index).let { if (it < 0) code.length else it }
            code.startsWith("/*", index) -> code.indexOf("*/", index + 2).takeIf { it >= 0 }?.plus(2)
            code.startsWith(RAW, index) ->
                code.indexOf(RAW, index + RAW.length).takeIf { it >= 0 }?.plus(RAW.length)
            code[index] == '"' || code[index] == '\'' -> quoted(code, index)
            else -> index
        }

    /** The end of the one-line string or character at [index]; one left open ends with its line. */
    private fun quoted(code: CharSequence, index: Int): Int {
        val quote = code[index]
        var at = index + 1
        while (at < code.length && code[at] != quote && code[at] != '\n') {
            if (code[at] == '\\') at++
            at++
        }
        return minOf(at + 1, code.length)
    }

    private const val RAW = "\"\"\""
}

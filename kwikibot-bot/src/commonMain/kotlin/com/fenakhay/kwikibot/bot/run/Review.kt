package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.Choice
import com.fenakhay.kwikibot.bot.Prompt
import com.fenakhay.kwikibot.bot.TerminalPrompt
import com.fenakhay.kwikibot.bot.fix.Diffs
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.model.title.NamespaceMap

/** What a person reviewing an edit decided, as [BotRunBuilder.review] answers. */
public sealed interface EditDecision {
    /** Save the edit as it is. */
    public data object Save : EditDecision

    /** Save [edit] in its place: the reviewed one as the person changed it. */
    public class Changed(public val edit: Edit) : EditDecision {
        override fun equals(other: Any?): Boolean = other is Changed && other.edit == edit

        override fun hashCode(): Int = edit.hashCode()

        override fun toString(): String = "Changed(edit=$edit)"
    }

    /** Leave the page as it is and go on to the next. */
    public data object Skip : EditDecision

    /** Save nothing more: the run stops, with [StopReason.POLICY]. */
    public data object Stop : EditDecision
}

/**
 * Shows each edit's diff and asks whether to save it, as `--ask` does: `y` saves it, `n` leaves the page, `a`
 * saves it and every edit after it without asking again, `e` opens it in [editor] to change before asking
 * again, and `q` stops the run.
 *
 * An answer that cannot be read, as when standard input is closed, stops the run, so a bot that lost its
 * terminal does not go on saving or skip through every page.
 *
 * ```
 * wiki.botRun(options.stopPolicy(wiki)) {
 *     review = AskEachEdit(namespaces = wiki.namespaces)::review
 *     …
 * }
 * ```
 *
 * @param prompt where the question is asked.
 * @param namespaces how to write the page's title.
 * @param editor where `e` opens the edit's text, or `null` to offer no `e`; [TextEditor.system] by default.
 */
public class AskEachEdit(
    private val prompt: Prompt = TerminalPrompt(),
    private val namespaces: NamespaceMap = NamespaceMap.CANONICAL,
    private val editor: TextEditor? = TextEditor.system(),
) {
    private var all = false

    /** Asks about [edit] to [content], unless an earlier answer was `a`. */
    public suspend fun review(content: PageContent, edit: Edit): EditDecision {
        if (all) return EditDecision.Save
        var current = edit
        while (true) {
            val answer = prompt.choose(question(content, current), if (editor == null) CHOICES else EDITING)
            if (answer == ALL) all = true
            val decision =
                when (answer) {
                    SAVE,
                    ALL -> if (current === edit) EditDecision.Save else EditDecision.Changed(current)
                    SKIP -> EditDecision.Skip
                    EDIT -> null
                    else -> EditDecision.Stop
                }
            if (decision != null) return decision
            current = editor?.edit(current.text)?.let { current.copy(text = it) } ?: current
        }
    }

    private fun question(content: PageContent, edit: Edit): String {
        val title = namespaces.format(content.title)
        val change =
            when (val section = edit.section) {
                null -> Diffs.unified(content.text, edit.text, title)
                else -> "section $section of $title becomes:\n${edit.text}"
            }
        return "$change\n\n$title: ${edit.summary}\nSave this edit?"
    }

    private companion object {
        const val SAVE = "save"
        const val SKIP = "skip"
        const val ALL = "all"
        const val QUIT = "quit"
        const val EDIT = "edit"

        val CHOICES: List<Choice<String>> =
            listOf(
                Choice('q', "quit", QUIT),
                Choice('y', "save", SAVE),
                Choice('n', "skip", SKIP),
                Choice('a', "save this and the rest", ALL),
            )

        val EDITING: List<Choice<String>> = CHOICES + Choice('e', "edit", EDIT)
    }
}

/**
 * Opens text for a person to change, as `--ask`'s `e` does.
 *
 * ```
 * review = AskEachEdit(editor = TextEditor { text -> text.replace("colour", "color") })::review
 * ```
 */
public fun interface TextEditor {
    /** [text] as the person left it, or `null` when the editor could not be run or reported a failure. */
    public suspend fun edit(text: String): String?

    /** The editor of the machine the bot runs on. */
    public companion object {
        /**
         * The editor `VISUAL` or `EDITOR` names, or `vi` (`notepad` on Windows), opened on a temporary file
         * that is removed after; `null` where no editor can be started, as in a browser.
         */
        public fun system(): TextEditor? = systemTextEditor()
    }
}

/** [TextEditor.system] on this platform. */
internal expect fun systemTextEditor(): TextEditor?

/** The command line to open a file in: `VISUAL`, then `EDITOR`, then the platform's own editor. */
internal fun editorCommand(visual: String?, editor: String?, windows: Boolean): String =
    listOf(visual, editor).firstOrNull { !it.isNullOrBlank() } ?: if (windows) "notepad" else "vi"

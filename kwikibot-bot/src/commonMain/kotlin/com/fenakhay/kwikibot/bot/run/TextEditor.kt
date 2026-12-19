package com.fenakhay.kwikibot.bot.run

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

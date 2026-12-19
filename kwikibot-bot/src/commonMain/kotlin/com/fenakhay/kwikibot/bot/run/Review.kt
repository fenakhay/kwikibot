package com.fenakhay.kwikibot.bot.run

/** The command line to open a file in: `VISUAL`, then `EDITOR`, then the platform's own editor. */
internal fun editorCommand(visual: String?, editor: String?, windows: Boolean): String =
    listOf(visual, editor).firstOrNull { !it.isNullOrBlank() } ?: if (windows) "notepad" else "vi"

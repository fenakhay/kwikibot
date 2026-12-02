/**
 * Adds text to the end of pages, or with --top to the start.
 *
 * \n in the text is a new line. --unless skips a page whose text already matches a regular expression, so
 * running it twice does not add the text twice: without it, a page that already holds the text is skipped.
 */

val usage = "addtext --text TEXT [--top] [--unless REGEX] [--summary TEXT] SOURCE..."

bot {
    val given =
        ScriptArguments(arguments, usage, valued = setOf("--text", "--unless", "--summary"), flags = setOf("--top"))
    val added = given.required("--text").replace("\\n", "\n")
    val unless =
        given.value("--unless")?.let {
            try {
                Regex(it)
            } catch (e: IllegalArgumentException) {
                given.fail("--unless $it is not a regular expression: ${e.message}")
            }
        } ?: Regex(Regex.escape(added.trim()))
    val summary = given.value("--summary") ?: "Adding text"
    sweep(given.sources()) {
        transform { page ->
            if (unless.containsMatchIn(page.text)) return@transform null
            val text =
                if (given.flag("--top")) added + "\n" + page.text
                else page.text.trimEnd() + "\n" + added
            Edit(text, summary)
        }
    }
}

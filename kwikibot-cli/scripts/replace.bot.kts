/**
 * Replaces text on pages, as written or, with --regex, as a regular expression.
 *
 * Only prose is changed: text inside comments, nowiki, templates and links is left alone. With --regex, the
 * replacement may name groups as $1. --from and --to may be given several times, and are applied in order.
 */

val usage = "replace --from TEXT --to TEXT [--regex] [--summary TEXT] SOURCE..."

bot {
    val given =
        ScriptArguments(arguments, usage, valued = setOf("--from", "--to", "--summary"), flags = setOf("--regex"))
    val froms = given.values("--from")
    val tos = given.values("--to")
    if (froms.isEmpty()) given.fail("--from is required")
    if (froms.size != tos.size) given.fail("give one --to for each --from")
    val regex = given.flag("--regex")
    val replacements =
        froms.zip(tos).map { (from, to) ->
            val pattern =
                try {
                    if (regex) Regex(from) else Regex(Regex.escape(from))
                } catch (e: IllegalArgumentException) {
                    given.fail("--from $from is not a regular expression: ${e.message}")
                }
            pattern to if (regex) to else Regex.escapeReplacement(to)
        }
    val summary = given.value("--summary") ?: froms.zip(tos).joinToString("; ") { (from, to) -> "$from → $to" }
    sweep(given.sources()) {
        transform { page ->
            val code =
                replacements.fold(Wikitext.parse(page.text)) { code, (pattern, to) -> code.replaceText(pattern, to) }
            val text = code.serialize()
            if (text == page.text) null else Edit(text, summary)
        }
    }
}

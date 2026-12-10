/**
 * Replaces text on pages, as written or, with --regex, as a regular expression.
 *
 * Only prose is changed: text inside comments, nowiki, templates and links is left alone. With --regex, the
 * replacement may name groups as $1. --from and --to may be given several times, and are applied in order.
 * --fix names a set of replacements kwikibot.toml holds under [fixes.<name>], made before any --from, and may
 * be given several times too.
 */

val usage = "replace (--from TEXT --to TEXT [--regex] | --fix NAME)... [--summary TEXT] SOURCE..."

bot {
    val given =
        ScriptArguments(
            arguments,
            usage,
            valued = setOf("--from", "--to", "--fix", "--summary"),
            flags = setOf("--regex"),
        )
    val froms = given.values("--from")
    val tos = given.values("--to")
    val fixes =
        given.values("--fix").map { name ->
            name to (config.fix(name) ?: given.fail("kwikibot.toml has no [fixes.$name]"))
        }
    if (froms.isEmpty() && fixes.isEmpty()) given.fail("--from is required")
    if (froms.size != tos.size) given.fail("give one --to for each --from")
    val regex = given.flag("--regex")
    val replacements =
        fixes.flatMap { it.second.patterns() } +
            froms.zip(tos).map { (from, to) ->
                val pattern =
                    try {
                        if (regex) Regex(from) else Regex(Regex.escape(from))
                    } catch (e: IllegalArgumentException) {
                        given.fail("--from $from is not a regular expression: ${e.message}")
                    }
                pattern to if (regex) to else Regex.escapeReplacement(to)
            }
    val summary =
        given.value("--summary")
            ?: (fixes.map { (name, fix) -> fix.summary ?: "Applying the $name fixes" } +
                    froms.zip(tos).map { (from, to) -> "$from → $to" })
                .joinToString("; ")
    sweep(given.sources()) {
        transform { page ->
            val code =
                replacements.fold(Wikitext.parse(page.text)) { code, (pattern, to) -> code.replaceText(pattern, to) }
            val text = code.serialize()
            if (text == page.text) null else Edit(text, summary)
        }
    }
}

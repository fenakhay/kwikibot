/**
 * Adds a list of references to pages that cite with <ref> but show the citations nowhere.
 *
 * A page with a <references /> tag, or a call to a template --templates names, Reflist, References, Refs and
 * Reference list unless told otherwise, is left alone. The list goes under the page's heading named --heading,
 * References unless told otherwise, or in a new section of that name before the categories, language links,
 * sort key and stub templates that end the page. A page whose citations name a group is skipped, since which
 * list it wants is not for a bot to guess.
 */

val usage = "noreferences [--heading TEXT] [--templates NAME,...] [--summary TEXT] SOURCE..."

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--heading", "--templates", "--summary"))
    val heading = given.value("--heading") ?: "References"
    val templates =
        given.value("--templates")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: listOf("Reflist", "References", "Refs", "Reference list")
    val summary = given.value("--summary") ?: "Adding a list of references"
    val rules = wiki.titleRules()
    val categories = (wiki.namespaces[Namespace.CATEGORY]?.prefixes.orEmpty() + "Category").distinct()
    val headingLine = Regex("(?mi)^(=+)[ \\t]*" + Regex.escape(heading) + "[ \\t]*\\1[ \\t]*$")
    val category = "\\[\\[\\s*(?:" + categories.joinToString("|") { Regex.escape(it) } + ")\\s*:[^\\]]*\\]\\]"
    val languageLink = "\\[\\[[a-z]{2,3}(?:-[a-z0-9]+)*:[^\\]]*\\]\\]"
    val endTemplate = "\\{\\{[^{}]*(?:stub|DEFAULTSORT)[^{}]*\\}\\}"
    val furniture = Regex("(?i)\\s*(?:(?:$category|$languageLink|$endTemplate)\\s*)*")
    sweep(given.sources()) {
        transform { page ->
            val code = Wikitext.parse(page.text)
            val refs = code.tags("ref")
            if (refs.isEmpty()) return@transform null
            if (code.tags("references").isNotEmpty() || code.templates(templates, rules).isNotEmpty()) {
                return@transform null
            }
            if (refs.any { ref -> ref.attributes.any { it.name.serialize().trim().equals("group", true) } }) {
                skip("a <ref> names a group")
            }
            val text = page.text
            val under = headingLine.find(text)
            val added =
                if (under != null) {
                    val end = under.range.last + 1
                    text.substring(0, end) + "\n<references />" + text.substring(end)
                } else {
                    val lines = text.trimEnd().lines()
                    var cut = lines.size
                    while (cut > 0 && furniture.matches(lines[cut - 1])) cut--
                    val body = lines.take(cut).joinToString("\n").trimEnd()
                    val end = lines.drop(cut).joinToString("\n").trim()
                    body + "\n\n== $heading ==\n<references />" + (if (end.isEmpty()) "\n" else "\n\n$end\n")
                }
            Edit(added, summary)
        }
    }
}

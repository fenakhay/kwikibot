/**
 * Renames a template where pages call it, or removes the calls.
 *
 * Takes its pages from those transcluding the template when no source is named. Whitespace around the name
 * is kept as written, so a call laid out over several lines stays that way.
 */

val usage = "template (--rename NAME --to NAME | --remove NAME) [--summary TEXT] [SOURCE...]"

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--rename", "--to", "--remove", "--summary"))
    val rename = given.value("--rename")
    val remove = given.value("--remove")
    if (listOfNotNull(rename, remove).size != 1) given.fail("give one of --rename and --remove")
    val name = rename ?: checkNotNull(remove)
    val to = rename?.let { given.required("--to") }
    val rules = wiki.titleRules()
    val summary =
        given.value("--summary")
            ?: if (to != null) "Renaming {{$name}} to {{$to}}" else "Removing {{$name}}"
    sweep(given.sources("transcludes:Template:$name")) {
        transform { page ->
            val code = Wikitext.parse(page.text)
            val changed =
                if (to != null) {
                    code.mapTemplates(listOf(name), rules) { call ->
                        val written = call.name.serialize()
                        val lead = written.takeWhile { it.isWhitespace() }
                        val trail = written.takeLastWhile { it.isWhitespace() }
                        call.copy(name = Markup.of(lead + to + trail))
                    }
                } else {
                    var left = code
                    while (true) {
                        val call = left.templates(listOf(name), rules).firstOrNull() ?: break
                        val next = left.remove(call)
                        if (next.serialize() == left.serialize()) skip("a call to {{$name}} cannot be removed")
                        left = next
                    }
                    left
                }
            val text = changed.serialize()
            if (text == page.text) null else Edit(text, summary)
        }
    }
}

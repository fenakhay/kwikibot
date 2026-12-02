/**
 * Removes the links to a page from the pages that link to it, leaving the words they showed.
 *
 * Takes its pages from those linking to the target when no source is named. Links inside file captions and
 * template parameters are unlinked too.
 */

val usage = "unlink --target TITLE [--summary TEXT] [SOURCE...]"

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--target", "--summary"))
    val name = given.required("--target")
    val target = wiki.parse(name) as? Title.Local ?: given.fail("$name is not a title on this wiki")
    val rules = wiki.titleRules()
    val unlinker = Unlinker(target.namespace.id !in rules.caseSensitive, wiki.namespaces)
    val summary = given.value("--summary") ?: "Unlinking [[:${wiki.namespaces.format(target)}]]"
    sweep(given.sources("backlinks:$name")) {
        transform { page ->
            val text = unlinker.unlink(page.text, target)
            if (text == page.text) null else Edit(text, summary)
        }
    }
}

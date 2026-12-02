/**
 * Lists the pages a source names, one title a line, without logging in or editing.
 *
 * Useful to check what a source holds before another script works through it.
 */

val usage = "listpages SOURCE..."

bot(anonymous = true) {
    val given = ScriptArguments(arguments, usage)
    val limit = options.limit
    val pages = given.sources().pages(wiki)
    (if (limit == null) pages else pages.take(limit)).collect { println(wiki.namespaces.format(it.title)) }
    0
}

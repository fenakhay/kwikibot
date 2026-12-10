/**
 * Counts the pages that transclude each template named, by namespace, without logging in or editing.
 *
 * A template is named with or without its Template: prefix. --namespace counts only the pages in the
 * namespaces it names by number, and may be given more than once. --list prints the pages as well.
 */

val usage = "templatecount [--namespace N]... [--list] TEMPLATE..."

bot(anonymous = true) {
    val given = ScriptArguments(arguments, usage, valued = setOf("--namespace"), flags = setOf("--list"))
    if (given.rest.isEmpty()) given.fail("name the templates to count")
    val namespaces =
        given
            .values("--namespace")
            .map { Namespace(it.toIntOrNull() ?: given.fail("--namespace takes a namespace number, not $it")) }
            .toSet()
    fun shown(text: String): String = com.fenakhay.kwikibot.net.displayable(text)
    fun named(id: Int): String =
        if (id == Namespace.MAIN.id) "(main)"
        else wiki.namespaces[Namespace(id)]?.prefixes?.firstOrNull() ?: "namespace $id"
    for (name in given.rest) {
        val template = wiki.ref(name, Namespace.TEMPLATE)
        val counts = sortedMapOf<Int, Int>()
        wiki.lists.transclusions(template, namespaces).collect { page ->
            counts.merge(page.title.namespace.id, 1, Int::plus)
            if (given.flag("--list")) println(shown(wiki.namespaces.format(page.title)))
        }
        println(shown("${wiki.namespaces.format(template.title)}: ${counts.values.sum()} pages"))
        for (entry in counts) println(shown("  ${named(entry.key)}: ${entry.value}"))
    }
    0
}

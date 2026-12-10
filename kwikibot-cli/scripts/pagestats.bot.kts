/**
 * Sums up the pages a source names, how many, how large and which largest, without logging in or editing.
 *
 * Says how many pages the source named, how many of them exist and are redirects, their size in bytes in all,
 * on average and at the median, how many there are in each namespace, and which are largest, as many as --top
 * says, five unless told otherwise. --limit caps the pages read.
 */

val usage = "pagestats [--top N] SOURCE..."

bot(anonymous = true) {
    val given = ScriptArguments(arguments, usage, valued = setOf("--top"))
    val written = given.value("--top") ?: "5"
    val top = written.toIntOrNull()?.takeIf { it >= 0 } ?: given.fail("--top takes a number, not $written")
    fun shown(text: String): String = com.fenakhay.kwikibot.net.displayable(text)
    val limit = options.limit
    var named = 0
    var redirects = 0
    val sizes = mutableListOf<Pair<String, Int>>()
    val byNamespace = sortedMapOf<Int, Int>()
    val pages = given.sources().pages(wiki)
    (if (limit == null) pages else pages.take(limit))
        .onEach { named++ }
        .withContent(wiki)
        .collect { page ->
            if (page.isRedirect) redirects++
            byNamespace.merge(page.title.namespace.id, 1, Int::plus)
            sizes += wiki.namespaces.format(page.title) to page.text.encodeToByteArray().size
        }
    val total = sizes.sumOf { it.second.toLong() }
    val sorted = sizes.map { it.second }.sorted()
    println("pages named:  $named")
    println("existing:     ${sizes.size}")
    println("missing:      ${named - sizes.size}")
    println("redirects:    $redirects")
    println("bytes:        $total")
    if (sizes.isNotEmpty()) {
        println("mean bytes:   ${total / sizes.size}")
        println("median bytes: ${sorted[sorted.size / 2]}")
    }
    for (entry in byNamespace) {
        val name =
            if (entry.key == Namespace.MAIN.id) "(main)"
            else wiki.namespaces[Namespace(entry.key)]?.prefixes?.firstOrNull() ?: "namespace ${entry.key}"
        println(shown("in $name: ${entry.value}"))
    }
    val largest = sizes.sortedByDescending { it.second }.take(top)
    if (largest.isNotEmpty()) println("largest:")
    for (entry in largest) println(shown("  ${entry.first}: ${entry.second} bytes"))
    0
}

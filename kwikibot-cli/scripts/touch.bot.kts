/**
 * Purges pages and updates their links, so a template change shows in their categories and link tables.
 *
 * Nothing is sent without --save: the pages are listed instead. Pages go to the wiki fifty at a time.
 */

val usage = "touch [--save] SOURCE..."

bot {
    val given = ScriptArguments(arguments, usage)
    val batch = mutableListOf<PageRef>()
    var touched = 0
    suspend fun send() {
        if (batch.isEmpty()) return
        if (options.save) wiki.pages.purge(batch.toList(), forceLinkUpdate = true)
        else batch.forEach { println(wiki.namespaces.format(it.title)) }
        touched += batch.size
        batch.clear()
    }
    val limit = options.limit
    given.sources().pages(wiki).takeWhile { limit == null || touched + batch.size < limit }.collect { page ->
        batch += page
        if (batch.size == 50) send()
    }
    send()
    System.err.println(if (options.save) "purged $touched pages" else "would purge $touched pages; pass --save to")
    0
}

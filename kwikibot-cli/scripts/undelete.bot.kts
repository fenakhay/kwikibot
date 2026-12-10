/**
 * Restores deleted pages with every revision they had, giving the reason the deletion log records.
 *
 * Nothing is restored without --save: the pages are listed instead. --talk restores each page's talk page with
 * it. A page that exists, as one created again since it was deleted, is skipped rather than merged with what
 * was deleted. The account needs the undelete right.
 */

val usage = "undelete [--reason TEXT] [--talk] SOURCE..."

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--reason"), flags = setOf("--talk"))
    val reason = given.value("--reason").orEmpty()
    act(given.sources()) { page ->
        if (wiki.pages.exists(page)) skip("it exists")
        PageAction("undelete ${wiki.namespaces.format(page.title)}") {
            wiki.pages.undelete(page, reason, undeleteTalk = given.flag("--talk"))
        }
    }
}

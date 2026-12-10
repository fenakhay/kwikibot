/**
 * Deletes pages, giving the reason the deletion log records.
 *
 * Nothing is deleted without --save: the pages are listed instead. --talk deletes each page's talk page with
 * it. A page that does not exist is skipped. The account needs the delete right.
 */

val usage = "delete --reason TEXT [--talk] SOURCE..."

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--reason"), flags = setOf("--talk"))
    val reason = given.required("--reason")
    act(given.sources()) { page ->
        if (!wiki.pages.exists(page)) skip("it does not exist")
        PageAction("delete ${wiki.namespaces.format(page.title)}") {
            wiki.pages.delete(page, reason, deleteTalk = given.flag("--talk"))
        }
    }
}

/**
 * Fixes double and broken redirects.
 *
 * A double redirect is pointed at the page at the end of its chain. A broken redirect whose target was moved
 * is pointed at where it went; one whose target is gone is tagged with --tag-broken, such as "{{db-r1}}", or
 * deleted with --delete, which needs the delete right. Takes its pages from Special:DoubleRedirects, from
 * Special:BrokenRedirects with --broken, or from both with --double --broken, when no source is named.
 *
 * Nothing is pointed at a missing page, a redirect, or a section the page at the end does not have, and a
 * redirect is not changed back to what it was before its last edit, which two bots fixing it differently
 * would do to each other. A broken redirect that holds more than a redirect, or points at a user page, is
 * left alone. --tag-avoided adds a template, such as "R avoided double redirect", naming the redirect a fix
 * went past, unless a page move left that redirect.
 */

val usage =
    "redirects [--double] [--broken] [--tag-broken TEXT] [--delete] [--reason TEXT] " +
        "[--tag-avoided TEMPLATE] [--summary TEXT] [SOURCE...]"

bot {
    val given =
        ScriptArguments(
            arguments,
            usage,
            valued = setOf("--summary", "--tag-broken", "--reason", "--tag-avoided"),
            flags = setOf("--double", "--broken", "--delete"),
        )
    val broken = given.flag("--broken")
    val double = given.flag("--double") || !broken
    val deleting = given.flag("--delete")
    val tag = given.value("--tag-broken")
    val avoided = given.value("--tag-avoided")
    if (deleting && "delete" !in wiki.identity.rights) given.fail("--delete needs the delete right")
    val sources =
        when {
            given.rest.isNotEmpty() -> given.sources()
            double && broken ->
                PageSource.concat(
                    listOf("special:DoubleRedirects", "special:BrokenRedirects").map(PageSourceSpec::parse)
                )
            broken -> given.sources("special:BrokenRedirects")
            else -> given.sources("special:DoubleRedirects")
        }
    val fixer = RedirectFixer(wiki)
    val doomed = java.util.concurrent.CopyOnWriteArrayList<PageRef>()
    fun shown(title: Title.Local) = wiki.namespaces.format(title.copy(fragment = null))

    val edits =
        sweep(sources) {
            fun forBroken(page: PageContent, fix: RedirectFix.Broken): Edit {
                val missing = shown(fix.missing)
                if (!broken) skip("a broken redirect to [[:$missing]]; --broken handles it")
                if (deleting) {
                    doomed += page.ref
                    skip("a broken redirect, to be deleted")
                }
                if (tag == null) skip("a broken redirect; --tag-broken or --delete handles it")
                if (tag in page.text) skip("already tagged")
                val summary = given.value("--summary") ?: "Tagging a broken redirect to [[:$missing]] for deletion"
                return Edit("$tag\n${page.text}", summary)
            }

            suspend fun tagged(fix: RedirectFix.Retarget): String {
                val bypassed = fix.bypassed
                val template = avoided ?: return fix.text
                val present = Regex("""\{\{\s*${Regex.escape(template)}\s*[|}]""", RegexOption.IGNORE_CASE)
                if (bypassed == null || present.containsMatchIn(fix.text) || fixer.wasLeftByMove(bypassed)) {
                    return fix.text
                }
                return "${fix.text}\n{{$template|${shown(bypassed)}}}"
            }

            suspend fun forRetarget(fix: RedirectFix.Retarget): Edit {
                val moved = fix.movedFrom
                if (moved != null && !broken) skip("its target was moved; --broken retargets it")
                if (moved == null && !double) skip("a double redirect; --double fixes it")
                val target = shown(fix.target)
                val summary =
                    given.value("--summary")
                        ?: if (moved == null) "Fixing a double redirect to [[:$target]]"
                        else "Retargeting a redirect to [[:${shown(moved)}]], which was moved to [[:$target]]"
                return Edit(if (moved == null) tagged(fix) else fix.text, summary, minor = true)
            }

            transform { page ->
                val edit =
                    when (val fix = fixer.examine(page)) {
                        is RedirectFix.Leave -> skip(fix.reason)
                        is RedirectFix.Broken -> forBroken(page, fix)
                        is RedirectFix.Retarget -> forRetarget(fix)
                    }
                if (fixer.wouldUndoLastEdit(page, edit.text)) {
                    skip("it would undo the page's last edit; two bots may be fixing it differently")
                }
                edit
            }
        }

    if (doomed.isEmpty()) {
        edits
    } else {
        val reason = given.value("--reason") ?: "Broken redirect"
        val deletions =
            act(doomed.asFlow()) { page ->
                PageAction("delete ${wiki.namespaces.format(page.title)}") { wiki.pages.delete(page, reason) }
            }
        maxOf(edits, deletions)
    }
}

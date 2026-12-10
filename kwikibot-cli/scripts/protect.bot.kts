/**
 * Protects pages, or with --unprotect lifts their protection, giving the reason the protection log records.
 *
 * Each of --edit, --move, --create and --upload names the group that may still do that, such as sysop or
 * autoconfirmed, or all to lift that one protection. An action not named keeps the protection it had. --expiry
 * says when the protections named end: infinite, the default, a time such as 2027-01-01T00:00:00Z, or a span
 * such as 30d. Nothing is changed without --save: the changes are listed instead. A page already protected so
 * is skipped. The account needs the protect right.
 */

val usage =
    "protect (--edit LEVEL | --move LEVEL | --create LEVEL | --upload LEVEL... | --unprotect) [--expiry TIME] " +
        "[--cascade] [--reason TEXT] SOURCE..."

bot {
    val actions = listOf("edit", "move", "create", "upload")
    val given =
        ScriptArguments(
            arguments,
            usage,
            valued = actions.map { "--$it" }.toSet() + setOf("--expiry", "--reason"),
            flags = setOf("--unprotect", "--cascade"),
        )
    val levels = actions.mapNotNull { action -> given.value("--$action")?.let { action to it } }.toMap()
    val unprotect = given.flag("--unprotect")
    if (levels.isEmpty() != unprotect) {
        given.fail("give --unprotect, or a level for some of --edit, --move, --create and --upload")
    }
    val written = given.value("--expiry") ?: "infinite"
    val expiry =
        if (written.lowercase() in setOf("infinite", "infinity", "indefinite", "never")) {
            com.fenakhay.kwikibot.model.edit.Expiry.Never
        } else {
            runCatching { kotlin.time.Clock.System.now() + kotlin.time.Duration.parse(written) }
                .recoverCatching { kotlin.time.Instant.parse(written) }
                .map { com.fenakhay.kwikibot.model.edit.Expiry.At(it) }
                .getOrElse {
                    given.fail(
                        "--expiry $written is not infinite, a time such as 2027-01-01T00:00:00Z, or a span such as 30d"
                    )
                }
        }
    val cascade = given.flag("--cascade")
    val named =
        levels
            .filterValues { it != "all" }
            .map { [action, level] -> com.fenakhay.kwikibot.model.edit.Protection(action, level, expiry, cascade) }
    val reason = given.value("--reason").orEmpty()
    act(given.sources()) { page ->
        val title = wiki.namespaces.format(page.title)
        val now = wiki.pages.protections(listOf(page))[page].orEmpty()
        val wanted = if (unprotect) emptyList() else now.filter { it.action !in levels } + named
        if (wanted.toSet() == now.toSet()) skip(if (unprotect) "it is not protected" else "it is protected so already")
        val change =
            if (wanted.isEmpty()) "unprotect $title"
            else "protect $title: " + wanted.joinToString(", ") { "${it.action}=${it.level} until ${it.expiry}" }
        PageAction(change) { wiki.pages.protect(page, wanted, reason, cascade) }
    }
}

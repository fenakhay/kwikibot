/**
 * Moves pages to new titles, named in pairs or worked out from the titles of a source's pages.
 *
 * Pairs are given with --from and --to, or in a --pairs file. Nothing is moved without --save: the moves are
 * listed instead. A --pairs file holds a move a line, written
 * Old title -> New title, with blank lines and # comments left out. --pattern renames each page of a source by
 * a regular expression on its title, whose --replacement may name groups as $1. A page that does not exist,
 * or whose new title is taken, is skipped. A redirect is left behind and the talk page moved with the page
 * unless --no-redirect or --no-talk says otherwise.
 */

val usage =
    "movepages (--from TITLE --to TITLE... | --pairs FILE | --pattern REGEX --replacement TEXT SOURCE...) " +
        "[--no-redirect] [--no-talk] [--subpages] [--reason TEXT]"

bot {
    val given =
        ScriptArguments(
            arguments,
            usage,
            valued = setOf("--from", "--to", "--pairs", "--pattern", "--replacement", "--reason"),
            flags = setOf("--no-redirect", "--no-talk", "--subpages"),
        )
    val froms = given.values("--from")
    val tos = given.values("--to")
    if (froms.size != tos.size) given.fail("give one --to for each --from")
    val listed =
        given.value("--pairs")?.let { name ->
            val file = java.io.File(name)
            if (!file.isFile) given.fail("--pairs $name is not a file")
            file.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { line ->
                if ("->" !in line) given.fail("--pairs $name: write each move as Old title -> New title")
                line.substringBefore("->").trim() to line.substringAfter("->").trim()
            }
        }.orEmpty()
    val pairs = froms.zip(tos) + listed
    val pattern = given.value("--pattern")
    val pages: Flow<PageRef>
    val renamed: (String) -> String
    if (pattern != null) {
        if (pairs.isNotEmpty()) given.fail("give --pattern or the pairs to move, not both")
        val regex =
            try {
                Regex(pattern)
            } catch (e: IllegalArgumentException) {
                given.fail("--pattern $pattern is not a regular expression: ${e.message}")
            }
        val replacement = given.required("--replacement")
        pages = given.sources().pages(wiki)
        renamed = { title -> regex.replace(title, replacement) }
    } else {
        if (pairs.isEmpty()) given.fail("name the moves with --from and --to, --pairs, or --pattern and a source")
        if (given.rest.isNotEmpty()) given.fail("a source goes with --pattern; pairs name their own pages")
        val targets = pairs.associate { [from, to] -> wiki.namespaces.format(wiki.ref(from).title) to to }
        pages = pairs.map { wiki.ref(it.first) }.asFlow()
        renamed = { title -> targets.getValue(title) }
    }
    val reason = given.value("--reason").orEmpty()
    act(pages) { page ->
        val from = wiki.namespaces.format(page.title)
        val target = wiki.ref(renamed(from))
        val to = wiki.namespaces.format(target.title)
        if (to == from) skip("its title would not change")
        if (!wiki.pages.exists(page)) skip("it does not exist")
        if (wiki.pages.exists(target)) skip("$to already exists")
        PageAction("move $from to $to") {
            wiki.pages.move(
                page,
                target,
                reason,
                leaveRedirect = !given.flag("--no-redirect"),
                moveTalk = !given.flag("--no-talk"),
                moveSubpages = given.flag("--subpages"),
            )
        }
    }
}

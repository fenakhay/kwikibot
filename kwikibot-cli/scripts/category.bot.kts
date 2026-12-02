/**
 * Adds a category to pages, removes one, or moves pages from one category to another.
 *
 * --move takes its pages from the category it moves them out of when no source is named. --prefix is the
 * category namespace as the wiki writes it, Category unless told otherwise.
 */

val usage =
    "category (--add NAME [--sort-key KEY] | --remove NAME | --move FROM --to TO) [--prefix NAME] " +
        "[--summary TEXT] [SOURCE...]"

bot {
    val given =
        ScriptArguments(
            arguments,
            usage,
            valued = setOf("--add", "--sort-key", "--remove", "--move", "--to", "--prefix", "--summary"),
        )
    val prefix = given.value("--prefix") ?: "Category"
    val add = given.value("--add")
    val remove = given.value("--remove")
    val move = given.value("--move")
    if (listOfNotNull(add, remove, move).size != 1) given.fail("give one of --add, --remove and --move")
    val sources: PageSource
    val summary: String
    val change: (Markup) -> Markup
    when {
        add != null -> {
            sources = given.sources()
            summary = "Adding [[:$prefix:$add]]"
            change = { it.addCategory(add, given.value("--sort-key"), prefix) }
        }
        remove != null -> {
            sources = given.sources("cat:$remove")
            summary = "Removing [[:$prefix:$remove]]"
            change = { it.removeCategory(remove, prefix) }
        }
        else -> {
            val from = checkNotNull(move)
            val to = given.required("--to")
            sources = given.sources("cat:$from")
            summary = "Moving from [[:$prefix:$from]] to [[:$prefix:$to]]"
            change = { it.changeCategory(from, to, prefix) }
        }
    }
    sweep(sources) {
        transform { page ->
            val text = change(Wikitext.parse(page.text)).serialize()
            if (text == page.text) null else Edit(text, given.value("--summary") ?: summary)
        }
    }
}

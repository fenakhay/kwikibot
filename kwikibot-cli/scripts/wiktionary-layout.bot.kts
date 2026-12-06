/**
 * Lays Wiktionary entries out as WT:ELE says: heading names, no rules between languages, their order.
 *
 * Every rule of EntryNormalizer.ELE is applied, or only those --rules names, from headings, separators,
 * languages and order. A page already laid out right is skipped, and the edits are minor. Run it with
 * --guard all to stop an edit that would lose a category or leave a template open.
 */

val usage = "wiktionary-layout [--rules headings,separators,languages,order] [--summary TEXT] SOURCE..."

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--rules", "--summary"))
    val rules =
        mapOf(
            "headings" to EntryNormalizer.HEADING_NAMES,
            "separators" to EntryNormalizer.NO_SEPARATORS,
            "languages" to EntryNormalizer.LANGUAGE_ORDER,
            "order" to EntryNormalizer.HEADING_ORDER,
        )
    val chosen = given.value("--rules")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
    val normalizer =
        if (chosen == null) EntryNormalizer.ELE
        else
            EntryNormalizer(
                chosen.map { rules[it] ?: given.fail("no rule called $it: name some of ${rules.keys.joinToString()}") }
            )
    val summary = given.value("--summary") ?: "Entry layout per [[WT:ELE]]"
    sweep(given.sources()) {
        transform { page ->
            val text = normalizer.normalize(page.text)
            if (text == page.text) null else Edit(text, summary, minor = true)
        }
    }
}

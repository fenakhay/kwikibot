/**
 * Makes the safe cosmetic changes to pages: trailing whitespace, stray blank lines and the like.
 *
 * The edits are minor. A page the changes leave as it was is skipped.
 */

val usage = "cosmetic [--summary TEXT] SOURCE..."

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--summary"))
    val summary = given.value("--summary") ?: "Cosmetic changes"
    sweep(given.sources()) {
        transform { page ->
            val text = CosmeticChanges.SAFE.apply(page.text)
            if (text == page.text) null else Edit(text, summary, minor = true)
        }
    }
}

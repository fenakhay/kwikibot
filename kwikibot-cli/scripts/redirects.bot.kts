/**
 * Fixes double redirects, pointing each redirect straight at the page its target redirects to.
 *
 * Takes its pages from Special:DoubleRedirects when no source is named. A redirect whose chain leads back to
 * itself is skipped, as is one whose target is no longer a redirect.
 */

val usage = "redirects [--summary TEXT] [SOURCE...]"

bot {
    val given = ScriptArguments(arguments, usage, valued = setOf("--summary"))
    sweep(given.sources("special:DoubleRedirects")) {
        transform { page ->
            val target = page.redirectTarget as? Title.Local ?: skip("not a local redirect")
            val next = wiki.pages.content(wiki.ref(target))?.redirectTarget as? Title.Local ?: return@transform null
            if (next.copy(fragment = null) == page.title.copy(fragment = null)) skip("a redirect loop")
            val final = next.copy(fragment = target.fragment ?: next.fragment)
            val code = Wikitext.parse(page.text)
            val link = code.wikilinks().firstOrNull() ?: skip("no link to change")
            val forced = final.namespace == Namespace.CATEGORY || final.namespace == Namespace.FILE
            val written = buildString {
                if (forced) append(':')
                append(wiki.namespaces.format(final))
                final.fragment?.let { append('#').append(it) }
            }
            val text = code.replace(link, link.copy(target = Markup.of(written))).serialize()
            val shown = wiki.namespaces.format(final)
            if (text == page.text) null
            else Edit(text, given.value("--summary") ?: "Fixing a double redirect to [[:$shown]]", minor = true)
        }
    }
}

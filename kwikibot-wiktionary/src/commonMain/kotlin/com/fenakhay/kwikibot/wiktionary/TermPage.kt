package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language
import com.fenakhay.polyglossa.LanguageType

/**
 * A term of a language and the page English Wiktionary keeps it on, worked out as `Module:links` works out
 * the page a `{{l}}` links to.
 *
 * A term written with a leading `*`, such as `*fehu`, is reconstructed, and lives in the Reconstruction
 * namespace under the language's name: `Reconstruction:Proto-Germanic/fehu`. A term of an
 * appendix-constructed language lives in the Appendix namespace the same way. An etymology-only language is
 * named by the full language it belongs to. A term starting with `:` is a page title already, and is taken as
 * it is.
 *
 * ```
 * TermPage.of(Language.of("gem-pro"), "*fehu").title  // Reconstruction:Proto-Germanic/fehu
 * TermPage.parse("Reconstruction:Proto-Germanic/fehu").language?.code  // gem-pro
 * wiki.termPages(Language.of("la"), listOf("amō")).single().title  // amo
 * ```
 *
 * Offline, the term is kept as written, as [of] says. Wiktionary also strips a language's diacritics from it
 * (Latin `amō` is on `amo`, Arabic `كَتَبَ` on `كتب`) by rules that only its modules run, which
 * [Wiki.termPages] asks the wiki for.
 *
 * @property language the language of the term, or `null` for a page whose title does not say.
 * @property term the term as it is written in a link, `*` and all: `*fehu`.
 * @property title the page the term is on.
 */
public data class TermPage(val language: Language?, val term: String, val title: String) {

    /** Whether the term is reconstructed, written with a leading `*`. */
    public val reconstructed: Boolean
        get() = term.startsWith("*")

    /** Working out pages and terms. */
    public companion object {
        /**
         * The page [term] of [language] is on, with [entryName] for its entry name: the term itself, without
         * a leading `*` or `!!`, unless a caller that knows the language's rules passes one.
         *
         * @throws IllegalArgumentException if [language] is reconstructed, or a substrate, and [term] does
         *   not start with `*`, as Wiktionary refuses such a link. A leading `!!` marks a term of such a
         *   language that links to a page of its own.
         */
        public fun of(language: Language, term: String, entryName: String? = null): TermPage {
            val written = term.trim()
            if (written.startsWith(":")) return TermPage(language, written, written.drop(1))
            val reconstructed = written.length > 1 && written.startsWith("*")
            val escaped = !reconstructed && written.length > 2 && written.startsWith("!!")
            val bare =
                when {
                    reconstructed -> written.drop(1)
                    escaped -> written.drop(2)
                    else -> written
                }
            val name = entryName ?: bare
            val full = language.full
            val title =
                when {
                    reconstructed -> "Reconstruction:${full.name}/$name"
                    !escaped && unattested(language) ->
                        throw IllegalArgumentException(
                            "${language.name} is unattested, so its term '$written' needs a leading *"
                        )
                    full.type == LanguageType.APPENDIX_CONSTRUCTED -> "Appendix:${full.name}/$name"
                    else -> name
                }
            return TermPage(language, written, title)
        }

        /**
         * The term on the page [title], and its language when the title says it: a reconstruction or an
         * appendix page names its language, as `Reconstruction:Proto-Germanic/fehu` does, and gives the term
         * with its `*`. Any other page gives its title as the term, with no language, since an entry holds
         * the terms of many.
         */
        public fun parse(title: String, catalog: Catalog = Catalog.BUNDLED): TermPage {
            val namespace = title.substringBefore(':', "")
            val rest = title.substringAfter(':')
            val [name, term] = rest.substringBefore('/') to rest.substringAfter('/', "")
            val language = if (term.isEmpty()) null else catalog.named(name)?.takeIf { !it.isEtymologyOnly }
            return when {
                language != null && namespace == "Reconstruction" -> TermPage(language, "*$term", title)
                language != null && namespace == "Appendix" -> TermPage(language, term, title)
                else -> TermPage(null, title, title)
            }
        }

        private fun unattested(language: Language): Boolean =
            language.full.type == LanguageType.RECONSTRUCTED || language.full.family?.code == SUBSTRATES

        private const val SUBSTRATES = "qfa-sub"
    }
}

/**
 * The pages [terms] of [language] are on, as English Wiktionary works them out: [TermPage.of], with the
 * language's own entry-name rules run by the wiki, which strip what a page title leaves out (Latin `amō` is
 * on `amo`). The terms are sent many to a request.
 *
 * @throws IllegalArgumentException as [TermPage.of] does, for a term of an unattested language without `*`.
 */
public suspend fun Wiki.termPages(language: Language, terms: List<String>): List<TermPage> {
    val written = terms.map { it.trim() }
    val asked = written.map { term ->
        val bare = term.removePrefix("*").removePrefix("!!").replace("|", "{{!}}")
        "{{#invoke:languages/templates|getByCodeAllowEtym|${language.code}|makeEntryName|3=$bare}}"
    }
    val names = pages.expandTexts(asked).map { it.text.trim() }
    return written.zip(names).map { [term, name] ->
        if (term.startsWith(":")) TermPage.of(language, term) else TermPage.of(language, term, name)
    }
}

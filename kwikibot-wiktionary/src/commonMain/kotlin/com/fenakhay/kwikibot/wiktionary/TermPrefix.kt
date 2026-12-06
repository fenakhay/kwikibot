package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language

/**
 * What a term written with a prefix names, as `parse_term_with_lang` in `Module:parse utilities` reads it: a
 * language, `la:cattus`; several, `nan-hbl+hak:毋知`; or a page on Wikipedia or Wikisource, `w:Abatemarco`,
 * `w:it:Colle Val d'Elsa`, `lw:ru:Филарет`, `s:Walden`.
 *
 * Templates that take terms of other languages, such as `{{af}}` and `{{col}}`, read it; most do not, so it
 * is read only when a caller asks, with [of].
 *
 * @property prefix the prefix as it is written, colon and all: `la:`, `w:it:`.
 * @property languages the languages it names that the catalog knows: the term's own, or for `lw:` and `ls:`,
 *   the language of the wiki.
 * @property unknownCodes the codes it names that look like language codes but that the catalog does not know,
 *   which Wiktionary refuses.
 * @property wiki `w` for Wikipedia or `s` for Wikisource, or `null` for a language prefix.
 * @property wikiCode the code of the Wikipedia or Wikisource it names, `it` in `w:it:`, or `null`.
 * @property term the term after the prefix.
 */
public data class TermPrefix(
    val prefix: String,
    val languages: List<Language>,
    val unknownCodes: List<String>,
    val wiki: String?,
    val wikiCode: String?,
    val term: String,
) {
    /** The prefix and the term, as they are written. */
    public fun serialize(): String = prefix + term

    /** Reading prefixes. */
    public companion object {
        /**
         * The prefix [term] starts with, or `null` for a term with none. A colon followed by a space is no
         * prefix, nor is one before something that does not look like a language code.
         *
         * @param term the term, as a link writes it.
         * @param multiple whether several codes joined by `+` or `,` are read, as templates that allow them
         *   do.
         * @param catalog the languages codes are looked up in.
         */
        public fun of(
            term: String,
            multiple: Boolean = true,
            catalog: Catalog = Catalog.BUNDLED,
        ): TermPrefix? {
            wiki(term, catalog)?.let {
                return it
            }
            val code = term.substringBefore(':', "")
            val rest = term.substringAfter(':', "")
            if (code.isEmpty() || rest.isEmpty() || rest.first() == ' ') return null
            val codes = if (multiple) code.split('+', ',') else listOf(code)
            if (!codes.all(::possibleCode)) return null
            val known = codes.mapNotNull { catalog[it] }
            return TermPrefix("$code:", known, codes.filter { catalog[it] == null }, null, null, rest)
        }

        private fun wiki(term: String, catalog: Catalog): TermPrefix? {
            FOREIGN_WIKI.matchEntire(term)?.let { match ->
                val [kind, code, rest] = match.destructured
                val languages = listOfNotNull(if (kind.startsWith("l")) catalog[code] else null)
                val unknown = if (kind.startsWith("l") && languages.isEmpty()) listOf(code) else emptyList()
                return TermPrefix("$kind:$code:", languages, unknown, kind.last().toString(), code, rest)
            }
            return PLAIN_WIKI.matchEntire(term)?.let { match ->
                val [kind, rest] = match.destructured
                TermPrefix("$kind:", emptyList(), emptyList(), kind, null, rest)
            }
        }

        private fun possibleCode(code: String): Boolean = CODE.any { it.matches(code) }

        private val FOREIGN_WIKI = Regex("""(l?[ws]):([a-z][a-z][a-z-]*):([^ ][\s\S]*)""")
        private val PLAIN_WIKI = Regex("""([ws]):([^ ][\s\S]*)""")
        private val CODE =
            listOf(
                Regex("""[A-Z]L\."""),
                Regex("""[a-z]{2,3}"""),
                Regex("""[a-z]{2,3}-[A-Z]{2}"""),
                Regex("""[a-z]{2,3}-[a-z]{2,}"""),
                Regex("""[a-z]{2,3}-[a-z]{2,}-[A-Z]{2}"""),
                Regex("""[a-z]{2,3}-[a-z]{2,}-[a-z]{2,}"""),
            )
    }
}

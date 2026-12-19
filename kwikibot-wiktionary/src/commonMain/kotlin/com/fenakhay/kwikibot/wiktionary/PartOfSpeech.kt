package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language

/**
 * A part-of-speech section, such as `===Noun===`: its headword line and its definitions.
 *
 * @property section the section itself.
 * @property language the language of the section it is in, when known.
 */
public class PartOfSpeech(public val section: Section, public val language: Language? = null) {

    /** Its heading, such as `Noun` or `Proper noun`. */
    public val name: String
        get() = section.title.orEmpty()

    /** The templates on its headword line, before the first definition, such as `{{en-noun}}`. */
    public val headwords: List<Template> by lazy {
        val before = section.content.serialize().lines().takeWhile { !it.startsWith("#") }.joinToString("\n")
        Wikitext.parse(before).nodes.filterIsInstance<Template>()
    }

    /** Its definitions, `#` lines, each with the examples and quotations under it, in order. */
    public val definitions: List<Definition> by lazy { Definition.read(section.content.serialize()) }

    /**
     * The language its headword template names: the first argument of `{{head}}`, or what a template named
     * for a language starts with, as `en` in `{{en-noun}}`, when [catalog] knows that code.
     */
    public fun headwordLanguage(catalog: Catalog = Catalog.BUNDLED): Language? {
        for (template in headwords) {
            val name = template.title
            if (name == "head")
                template.value("1")?.let {
                    return catalog[it]
                }
            val code =
                generateSequence(name.substringBeforeLast('-', "")) { it.substringBeforeLast('-', "") }
                    .takeWhile { it.isNotEmpty() }
                    .firstOrNull { it in catalog }
            if (code != null) return catalog[code]
        }
        return null
    }

    /**
     * This part of speech with a definition, `# [text]`, after its last one, each of [examples] on a `#:`
     * line under it. With no definitions yet, it goes after the headword line, a blank line between them.
     */
    public fun withDefinition(text: String, examples: List<String> = emptyList()): PartOfSpeech {
        val content = section.content.serialize()
        val added = (listOf("# $text") + examples.map { "#: $it" }).joinToString("\n")
        val lines = content.split("\n")
        val last = lines.indexOfLast { it.startsWith("#") }
        val edited =
            if (last >= 0) (lines.take(last + 1) + added + lines.drop(last + 1)).joinToString("\n")
            else {
                val before = content.trimEnd()
                before +
                    (if (before.isEmpty()) "\n" else "\n\n") +
                    added +
                    content.substring(before.length).ifEmpty { "\n" }
            }
        return PartOfSpeech(section.withContent(Wikitext.parse(edited)), language)
    }

    /**
     * This part of speech with a section headed [title], such as `Synonyms` or `Translations`, holding
     * [content], one level below it and where the layout orders the headings after the definitions.
     */
    public fun withSection(title: String, content: String = ""): PartOfSpeech =
        PartOfSpeech(
            section.withChildText(
                position(section, title, underPartOfSpeech = true),
                sectionText(title, section.level + 1, content),
            ),
            language,
        )
}

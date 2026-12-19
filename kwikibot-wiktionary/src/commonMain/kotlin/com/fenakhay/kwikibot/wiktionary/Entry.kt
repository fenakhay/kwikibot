package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.kwikibot.wikitext.ops.outline
import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language

/**
 * A Wiktionary entry as its headings lay it out: a section for each language, in each the etymologies and the
 * parts of speech, and under each part of speech its headword and its definitions.
 *
 * It reads what is there, as English Wiktionary's layout has it, and leaves the text as it was: an entry laid
 * out another way still parses, with what it holds where it is. Its edits put what they add where the
 * [entry layout](https://en.wiktionary.org/wiki/Wiktionary:Entry_layout) says it goes, and leave every other
 * byte as it was, so [serialize] after no edit is the page as it was read.
 *
 * ```
 * val entry = Entry.parse(page.text)
 * val french = Language.of("fr")
 * val edited =
 *     entry.withLanguage(french).edit(french) { section ->
 *         section
 *             .withSection("Noun", "{{fr-noun|m}}\n\n# [[cat]]")
 *             .withCategories(topic(french, "Cats"))
 *     }
 * Edit(edited.serialize(), "Add French", minor = false)
 * ```
 */
public class Entry private constructor(private val root: Section, private val catalog: Catalog) {

    /** What comes before the first heading, such as `{{also}}`. */
    public val lead: Section = Section(null, root.nodes)

    /** The language sections, in the order they are on the page. */
    public val languages: List<LanguageSection> =
        root.subsections
            .flatMap { if (it.level == LANGUAGE_LEVEL) listOf(it) else it.languageLevel() }
            .map { LanguageSection(it, catalog.named(it.title.orEmpty()), catalog) }

    /** The section headed [name], such as `English`, or `null`. */
    public operator fun get(name: String): LanguageSection? = languages.firstOrNull { it.name == name.trim() }

    /** The section for [language], or `null`. */
    public operator fun get(language: Language): LanguageSection? = languages.firstOrNull {
        it.language?.code == language.code || it.name == language.name
    }

    /** The entry as wikitext: the page as it was read, with the edits made to it. */
    public fun serialize(): String = root.serialize()

    /** [serialize]. */
    override fun toString(): String = serialize()

    /**
     * This entry with a section for [language], `==French==`, holding [content], placed as the layout orders
     * languages: Translingual, English, then the others by name.
     *
     * @throws IllegalArgumentException if the entry has a section for [language] already.
     */
    public fun withLanguage(language: Language, content: String = ""): Entry {
        require(this[language] == null) { "the entry has a ${language.name} section already" }
        val rank = EntryNormalizer.languageRank(language.name)
        val index =
            root.subsections
                .indexOfFirst { section ->
                    val other = EntryNormalizer.languageRank(section.title.orEmpty())
                    compareValuesBy(other, rank, { it.first }, { it.second }) > 0
                }
                .let { if (it < 0) root.subsections.size else it }
        return reread(root.withChildText(index, sectionText(language.name, LANGUAGE_LEVEL, content)))
    }

    /**
     * This entry with the section for [language] as [change] makes it.
     *
     * @throws IllegalArgumentException if the entry has no section for [language].
     */
    public fun edit(language: Language, change: (LanguageSection) -> LanguageSection): Entry {
        val section = requireNotNull(this[language]) { "the entry has no ${language.name} section" }
        return edit(section, change)
    }

    /** This entry with [section], one of its [languages], as [change] makes it. */
    public fun edit(section: LanguageSection, change: (LanguageSection) -> LanguageSection): Entry =
        reread(root.replace(section.section, change(section).section))

    private fun reread(edited: Section): Entry = parse(edited.serialize(), catalog)

    /** Reading entries. */
    public companion object {
        /** [wikitext] laid out as an entry, its language sections matched to the languages of [catalog]. */
        public fun parse(wikitext: String, catalog: Catalog = Catalog.BUNDLED): Entry =
            of(Wikitext.parse(wikitext), catalog)

        /** [code] laid out as an entry, its language sections matched to the languages of [catalog]. */
        public fun of(code: Markup, catalog: Catalog = Catalog.BUNDLED): Entry =
            Entry(code.outline(), catalog)

        private fun Section.languageLevel(): List<Section> = subsections.flatMap {
            if (it.level == LANGUAGE_LEVEL) listOf(it) else it.languageLevel()
        }

        private const val LANGUAGE_LEVEL = 2
    }
}

/**
 * Where a section headed [title] goes among [parent]'s subsections: before the first one the layout puts
 * after it, or last. Numbered sections, such as `Etymology 1` and `Etymology 2`, hold the parts of speech, so
 * they are ranked among them: a section shared by all of them goes above the first, and one the layout puts
 * after the parts of speech goes below the last.
 */
internal fun position(
    parent: Section,
    title: String,
    underPartOfSpeech: Boolean,
    numbered: Set<String> = EntryNormalizer.NUMBERED_HEADINGS,
): Int {
    val counting = !underPartOfSpeech && parent.subsections.any { isNumbered(it.title, numbered) }
    fun rankOf(heading: String): Pair<Int, Int> =
        if (counting && isNumbered(heading, numbered)) 1 to 0
        else EntryNormalizer.rank(heading, underPartOfSpeech, numbered)
    val rank = rankOf(title)
    val index =
        parent.subsections.indexOfFirst {
            compareValuesBy(rankOf(it.title.orEmpty()), rank, { it.first }, { it.second }) > 0
        }
    return if (index < 0) parent.subsections.size else index
}

private fun isNumbered(title: String?, numbered: Set<String>): Boolean =
    EntryNormalizer.numberedHeading(title.orEmpty(), numbered)?.second != null

package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.kwikibot.wikitext.ops.categories
import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language

/**
 * The section of an entry for one language, `==English==` and what is under it.
 *
 * @property section the section itself.
 * @property language the language its heading names, when the catalog it was read with knows it.
 * @param catalog the languages its categorization templates are read with.
 */
public class LanguageSection(
    public val section: Section,
    public val language: Language?,
    private val catalog: Catalog = Catalog.BUNDLED,
) {

    /** Its heading: the language's name. */
    public val name: String
        get() = section.title.orEmpty()

    /** Its etymology sections, `===Etymology===` or `===Etymology 1===` and on, in order. */
    public val etymologies: List<Etymology> =
        section.subsections.filter { ETYMOLOGY.matches(it.title.orEmpty()) }.map(::Etymology)

    /** Every part of speech in it, at any depth, in the order they are on the page. */
    public val partsOfSpeech: List<PartOfSpeech> =
        section
            .all()
            .filter { it !== section && PartsOfSpeech.isPartOfSpeech(it.title) }
            .map { PartOfSpeech(it, language) }
            .toList()

    /** Its `{{cat}}`, `{{cln}}` and `{{C}}` templates, at any depth, in the order they are written. */
    public val categorizations: List<Categorization>
        get() = section.all().flatMap { Categorization.all(it.content, catalog) }.toList()

    /**
     * The categories written in it, without the `Category:` prefix: those its [categorizations] name, then
     * its `[[Category:…]]` links. Its headword and other templates add more when the page is rendered, which
     * only the wiki can tell.
     */
    public val categories: List<String>
        get() =
            (categorizations.flatMap { it.categories } +
                    section
                        .all()
                        .flatMap { it.content.categories() }
                        .filterNot { it.title.startsWith(":") }
                        .map { it.title.substringAfter(':').trim() })
                .distinct()

    /** The sections in it with the heading [title], such as `Pronunciation`, at any depth. */
    public fun sections(title: String): List<Section> =
        section.all().filter { it !== section && it.title == title.trim() }.toList()

    /**
     * This section with a new section put where the layout says among the others: before the parts of speech,
     * among them or after them. A heading the layout does not know goes among the parts of speech.
     *
     * @param title its heading, such as `Noun` or `Pronunciation`.
     * @param content what goes under the heading.
     * @param etymology the etymology to put it under, for a language with several. Without one, it goes
     *   directly under the language, and a section the layout puts before the parts of speech, such as a
     *   pronunciation shared by every etymology, goes above `Etymology 1`.
     * @param numbered the headings this entry numbers, [EntryNormalizer.NUMBERED_HEADINGS] unless it numbers
     *   others too, such as `Pronunciation 1`.
     * @throws IllegalArgumentException if [title] is a part of speech and the language has numbered
     *   etymologies but [etymology] is not given, or if [etymology] is not one of this section's.
     */
    public fun withSection(
        title: String,
        content: String = "",
        etymology: Etymology? = null,
        numbered: Set<String> = EntryNormalizer.NUMBERED_HEADINGS,
    ): LanguageSection {
        val several = etymologies.any { it.number != null }
        require(etymology != null || !several || !PartsOfSpeech.isPartOfSpeech(title)) {
            "$name has numbered etymologies; say which one the $title goes under"
        }
        require(etymology == null || section.all().any { it === etymology.section }) {
            "that etymology is not in the $name section"
        }
        val parent = if (etymology == null) section else etymology.section
        val added =
            parent.withChildText(
                position(parent, title, underPartOfSpeech = false, numbered),
                sectionText(title, parent.level + 1, content),
            )
        return copied(section.replace(parent, added))
    }

    /**
     * This section with [categorization] in it: its names are added to a template of the same kind for the
     * same languages if the section has one, or else the template goes on a line at the end of the section.
     * Names it is in already are left out, and a section in all of them is returned as it was.
     */
    public fun withCategories(categorization: Categorization): LanguageSection {
        val have = categories.toSet()
        val missing =
            categorization.names.filter { name ->
                categorization.languages.any { categorization.format.category(it, name) !in have }
            }
        if (missing.isEmpty()) return this
        val same =
            section.all().firstNotNullOfOrNull { holder ->
                holder.nodes
                    .firstNotNullOfOrNull { node ->
                        (node as? Template)?.takeIf { template ->
                            Categorization.of(template, catalog)?.let {
                                it.format == categorization.format &&
                                    it.languages.map { language -> language.code } ==
                                        categorization.languages.map { language -> language.code }
                            } == true
                        }
                    }
                    ?.let { holder to it }
            }
        if (same == null) {
            val adding =
                Categorization(
                    categorization.format,
                    categorization.languages,
                    missing,
                    categorization.sortKey,
                    categorization.sortKeys,
                    categorization.template,
                )
            return copied(section.withLastLine(adding.toWikitext()))
        }
        val [holder, template] = same
        val extended =
            missing.fold(template) { current, name ->
                current.withParameter((current.parameters.count { !it.showKey } + 1).toString(), name)
            }
        val nodes = holder.nodes.map { if (it === template) extended else it }
        return copied(section.replace(holder, holder.copy(nodes = nodes)))
    }

    /** This section with [partOfSpeech], one of its [partsOfSpeech], as [change] makes it. */
    public fun edit(partOfSpeech: PartOfSpeech, change: (PartOfSpeech) -> PartOfSpeech): LanguageSection =
        copied(section.replace(partOfSpeech.section, change(partOfSpeech).section))

    private fun copied(edited: Section): LanguageSection = LanguageSection(edited, language, catalog)

    private companion object {
        private val ETYMOLOGY = Regex("""Etymology(?: \d+)?""")
    }
}

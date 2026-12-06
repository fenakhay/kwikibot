package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.kwikibot.wikitext.ops.categories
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
     *   directly under the language.
     * @throws IllegalArgumentException if [title] is a part of speech and the language has numbered
     *   etymologies but [etymology] is not given, or if [etymology] is not one of this section's.
     */
    public fun withSection(
        title: String,
        content: String = "",
        etymology: Etymology? = null,
    ): LanguageSection {
        val numbered = etymologies.any { it.number != null }
        require(etymology != null || !numbered || !PartsOfSpeech.isPartOfSpeech(title)) {
            "$name has numbered etymologies; say which one the $title goes under"
        }
        require(etymology == null || section.all().any { it === etymology.section }) {
            "that etymology is not in the $name section"
        }
        val parent = etymology?.section ?: section
        val added =
            parent.withChildText(
                position(parent, title, underPartOfSpeech = false),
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
        val ETYMOLOGY = Regex("""Etymology(?: \d+)?""")
    }
}

/**
 * Where a section headed [title] goes among [parent]'s subsections: before the first one the layout puts
 * after it, or last.
 */
internal fun position(parent: Section, title: String, underPartOfSpeech: Boolean): Int {
    val rank = EntryNormalizer.rank(title, underPartOfSpeech)
    val index =
        parent.subsections.indexOfFirst {
            val other = EntryNormalizer.rank(it.title.orEmpty(), underPartOfSpeech)
            compareValuesBy(other, rank, { it.first }, { it.second }) > 0
        }
    return if (index < 0) parent.subsections.size else index
}

/**
 * An etymology section, and the parts of speech under it, as an entry with several etymologies has them.
 *
 * @property section the section itself.
 */
public class Etymology(public val section: Section) {

    /** Its number, `2` for `===Etymology 2===`, or `null` for one with none. */
    public val number: Int?
        get() = section.title?.substringAfter("Etymology", "")?.trim()?.toIntOrNull()

    /** What it says, as wikicode, without the sections under it. */
    public val text: Markup
        get() = section.content

    /** The parts of speech under it. */
    public fun partsOfSpeech(language: Language? = null): List<PartOfSpeech> =
        section
            .all()
            .filter { it !== section && PartsOfSpeech.isPartOfSpeech(it.title) }
            .map { PartOfSpeech(it, language) }
            .toList()
}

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

/**
 * One definition line, `# a volcanic rock`, with the lines under it.
 *
 * @property text the definition, without its `#` marks.
 * @property depth how deep it is: 1 for `#`, 2 for a subsense `##`.
 * @property examples its usage examples, `#:` lines, without their marks.
 * @property quotations its quotations, `#*` lines, without their marks.
 */
public data class Definition(
    val text: String,
    val depth: Int,
    val examples: List<String> = emptyList(),
    val quotations: List<String> = emptyList(),
) {
    internal companion object {
        /** The definitions in a part-of-speech section's [content], each line read once. */
        fun read(content: String): List<Definition> {
            val found = mutableListOf<Definition>()
            for (line in content.lines()) {
                if (!line.startsWith("#")) continue
                val marks = line.takeWhile { it == '#' }.length
                val rest = line.drop(marks)
                val kind = rest.firstOrNull()
                val text = rest.drop(if (kind == ':' || kind == '*') 1 else 0).trimStart(':', '*').trim()
                val last = found.lastOrNull()
                when {
                    (kind == ':' || kind == '*') && last != null && marks >= last.depth ->
                        found[found.lastIndex] =
                            if (kind == ':') last.copy(examples = last.examples + text)
                            else last.copy(quotations = last.quotations + text)
                    kind == ':' || kind == '*' -> Unit
                    text.isNotEmpty() -> found += Definition(text, marks)
                }
            }
            return found
        }
    }
}

/** The part-of-speech headings English Wiktionary's entry layout, WT:ELE, allows. */
public object PartsOfSpeech {

    /** Every heading taken for a part of speech. */
    public val NAMES: Set<String> =
        setOf(
            "Adjective",
            "Adverb",
            "Ambiposition",
            "Article",
            "Circumposition",
            "Classifier",
            "Conjunction",
            "Contraction",
            "Counter",
            "Determiner",
            "Ideophone",
            "Interjection",
            "Noun",
            "Numeral",
            "Participle",
            "Particle",
            "Postposition",
            "Preposition",
            "Pronoun",
            "Proper noun",
            "Verb",
            "Circumfix",
            "Combining form",
            "Infix",
            "Interfix",
            "Prefix",
            "Root",
            "Suffix",
            "Diacritical mark",
            "Letter",
            "Ligature",
            "Number",
            "Punctuation mark",
            "Syllable",
            "Symbol",
            "Phrase",
            "Proverb",
            "Prepositional phrase",
            "Han character",
            "Hanzi",
            "Kanji",
            "Hanja",
            "Romanization",
            "Logogram",
            "Determinative",
        )

    /** Whether [title] is a part-of-speech heading. */
    public fun isPartOfSpeech(title: String?): Boolean = title?.trim() in NAMES
}

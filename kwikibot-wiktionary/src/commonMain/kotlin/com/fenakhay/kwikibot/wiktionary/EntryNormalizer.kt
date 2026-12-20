package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.kwikibot.wikitext.ops.outline
import com.fenakhay.polyglossa.Catalog

/**
 * Lays an entry out as English Wiktionary's
 * [entry layout](https://en.wiktionary.org/wiki/Wiktionary:Entry_layout) says, a rule at a time, touching
 * nothing else.
 *
 * [ELE] applies every rule: [HEADING_NAMES], [NO_SEPARATORS], [LANGUAGE_ORDER] and [HEADING_ORDER]. A page
 * that needs none of them is returned as it was. Sections that move keep their text; only the blank lines
 * between the moved sections are made one.
 *
 * ```
 * val text = EntryNormalizer.ELE.normalize(page.text)
 * if (text != page.text) Edit(text, "Entry layout per [[WT:ELE]]", minor = true) else null
 * ```
 *
 * A bot running it saves only with `--save`, and `--guard all` stops an edit that would lose a category or
 * leave a template open, should a page be laid out in a way no rule foresaw.
 *
 * @param passes the rules to apply, in order.
 */
public class EntryNormalizer(private val passes: List<LayoutPass>) {

    /** [wikitext] laid out by every rule, or [wikitext] itself when it already is. */
    public fun normalize(wikitext: String, catalog: Catalog = Catalog.BUNDLED): String {
        val outline = Wikitext.parse(wikitext).outline()
        val laidOut = passes.fold(outline) { section, pass -> pass.apply(section, catalog) }
        return if (laidOut === outline) wikitext else laidOut.serialize()
    }

    /** The rules of the entry layout. */
    public companion object {
        /**
         * The headings the layout lets an entry number, as `Etymology 1` and `Etymology 2`: Etymology alone.
         * An entry that numbers others, such as `Pronunciation 1`, is read with a set of its own given to
         * [headingOrder], [headingNames] or [LanguageSection.withSection].
         */
        public val NUMBERED_HEADINGS: Set<String> = setOf("Etymology")

        /**
         * Headings written as the layout writes them: a known heading in its own case, `===proper Noun===` as
         * `===Proper noun===` and `== English ==` as `==English==`, a language's heading by its canonical
         * name. Headings it does not know are left as they are.
         */
        public val HEADING_NAMES: LayoutPass = headingNames()

        /**
         * No horizontal rule between language sections, which the layout stopped asking for in 2023: a `----`
         * line at the end of a language section goes.
         */
        public val NO_SEPARATORS: LayoutPass = LayoutPass { entry, _ -> unseparated(entry) }

        /**
         * Language sections in the layout's order: Translingual, then English, then the rest by name as
         * Wiktionary sorts names, diacritics aside, so Réunion Creole French comes before Romanian.
         */
        public val LANGUAGE_ORDER: LayoutPass = LayoutPass { entry, _ -> languagesOrdered(entry) }

        /**
         * Headings in the layout's order: Alternative forms, Description, Glyph origin, Etymology and
         * Pronunciation before the parts of speech, and after them, or under each, Usage notes through
         * Anagrams as the layout lists them. Headings it does not know keep their place among the parts of
         * speech. A level with numbered etymologies is left as it is, since a pronunciation shared by all of
         * them may stand above `Etymology 1`.
         */
        public val HEADING_ORDER: LayoutPass = headingOrder()

        /**
         * [HEADING_ORDER] for an entry that numbers the headings in [numbered]: a level with any of them
         * numbered is left as it is, and `Pronunciation 2` is ranked as Pronunciation when Pronunciation is
         * among them.
         */
        public fun headingOrder(numbered: Set<String> = NUMBERED_HEADINGS): LayoutPass =
            LayoutPass { entry, _ ->
                headingsOrdered(entry, underPartOfSpeech = false, numbered)
            }

        /**
         * [HEADING_NAMES] for an entry that numbers the headings in [numbered], `pronunciation 2` written as
         * `Pronunciation 2` when Pronunciation is among them.
         */
        public fun headingNames(numbered: Set<String> = NUMBERED_HEADINGS): LayoutPass =
            LayoutPass { entry, catalog ->
                renamed(entry, catalog, numbered)
            }

        /** Every rule of the entry layout. */
        public val ELE: EntryNormalizer =
            EntryNormalizer(listOf(HEADING_NAMES, NO_SEPARATORS, LANGUAGE_ORDER, HEADING_ORDER))

        /** The headings the layout puts before the definitions, in its order. */
        public val BEFORE_DEFINITIONS: List<String> =
            listOf(
                "Alternative forms",
                "Description",
                "Glyph origin",
                "Etymology",
                "Pronunciation",
                "Production",
            )

        /** The headings the layout puts after the definitions, in its order. */
        public val AFTER_DEFINITIONS: List<String> =
            listOf(
                "Usage notes",
                "Inflection",
                "Declension",
                "Conjugation",
                "Reconstruction notes",
                "Alternative forms",
                "Alternative reconstructions",
                "Synonyms",
                "Antonyms",
                "Hypernyms",
                "Hyponyms",
                "Meronyms",
                "Holonyms",
                "Troponyms",
                "Coordinate terms",
                "Derived terms",
                "Related terms",
                "Collocations",
                "Descendants",
                "Translations",
                "See also",
                "Mutation",
                "Trivia",
                "References",
                "Further reading",
                "Anagrams",
            )

        private const val LANGUAGE_LEVEL = 2

        /**
         * Where a language section headed [name] goes among the others: Translingual, English, then the rest.
         */
        internal fun languageRank(name: String): Pair<Int, String> =
            when (name) {
                "Translingual" -> 0
                "English" -> 1
                else -> 2
            } to sortKey(name)

        /** Latin letters with a diacritic, and the letters they are sorted as, [FOLDED] by position. */
        private const val ACCENTED: String =
            "ÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝàáâãäåçèéêëìíîïñòóôõöùúûüýÿĀāĂăĄąĆćĈĉĊċČčĎďĒēĔĕĖėĘęĚěĜĝĞğĠġĢģĤĥĨĩĪīĬĭĮįİĴĵĶķĹĺĻļĽľŃńŅņŇňŌōŎŏŐőŔŕŖŗŘřŚśŜŝŞşŠšŢţŤťŨũŪūŬŭŮůŰűŲųŴŵŶŷŸŹźŻżŽžƠơƯưǍǎǏǐǑǒǓǔǕǖǗǘǙǚǛǜǞǟǠǡǦǧǨǩǪǫǬǭǰǴǵǸǹǺǻȀȁȂȃȄȅȆȇȈȉȊȋȌȍȎȏȐȑȒȓȔȕȖȗȘșȚțȞȟȦȧȨȩȪȫȬȭȮȯȰȱȲȳḀḁḂḃḄḅḆḇḈḉḊḋḌḍḎḏḐḑḒḓḔḕḖḗḘḙḚḛḜḝḞḟḠḡḢḣḤḥḦḧḨḩḪḫḬḭḮḯḰḱḲḳḴḵḶḷḸḹḺḻḼḽḾḿṀṁṂṃṄṅṆṇṈṉṊṋṌṍṎṏṐṑṒṓṔṕṖṗṘṙṚṛṜṝṞṟṠṡṢṣṤṥṦṧṨṩṪṫṬṭṮṯṰṱṲṳṴṵṶṷṸṹṺṻṼṽṾṿẀẁẂẃẄẅẆẇẈẉẊẋẌẍẎẏẐẑẒẓẔẕẖẗẘẙẠạẢảẤấẦầẨẩẪẫẬậẮắẰằẲẳẴẵẶặẸẹẺẻẼẽẾếỀềỂểỄễỆệỈỉỊịỌọỎỏỐốỒồỔổỖỗỘộỚớỜờỞởỠỡỢợỤụỦủỨứỪừỬửỮữỰựỲỳỴỵỶỷỸỹØøĐđŁłĦħı"

        private const val FOLDED: String =
            "AAAAAACEEEEIIIINOOOOOUUUUYaaaaaaceeeeiiiinooooouuuuyyAaAaAaCcCcCcCcDdEeEeEeEeEeGgGgGgGgHhIiIiIiIiIJjKkLlLlLlNnNnNnOoOoOoRrRrRrSsSsSsSsTtTtUuUuUuUuUuUuWwYyYZzZzZzOoUuAaIiOoUuUuUuUuUuAaAaGgKkOoOojGgNnAaAaAaEeEeIiIiOoOoRrRrUuUuSsTtHhAaEeOoOoOoOoYyAaBbBbBbCcDdDdDdDdDdEeEeEeEeEeFfGgHhHhHhHhHhIiIiKkKkKkLlLlLlLlMmMmMmNnNnNnNnOoOoOoOoPpPpRrRrRrRrSsSsSsSsSsTtTtTtTtUuUuUuUuUuVvVvWwWwWwWwWwXxXxYyZzZzZzhtwyAaAaAaAaAaAaAaAaAaAaAaAaEeEeEeEeEeEeEeEeIiIiOoOoOoOoOoOoOoOoOoOoOoOoUuUuUuUuUuUuUuYyYyYyYyOoDdLlHhi"

        private val SPELLED: Map<Char, String> =
            mapOf('Æ' to "Ae", 'æ' to "ae", 'ß' to "ss", 'Þ' to "Th", 'þ' to "th", 'Œ' to "Oe", 'œ' to "oe")

        /** [name] as Wiktionary sorts language names: by its letters, diacritics aside, case aside. */
        internal fun sortKey(name: String): String =
            buildString(name.length) {
                    for (char in name) {
                        val at = ACCENTED.indexOf(char)
                        when {
                            at >= 0 -> append(FOLDED[at])
                            char in SPELLED -> append(SPELLED.getValue(char))
                            else -> append(char)
                        }
                    }
                }
                .lowercase()

        private val NUMBERED = Regex("""(.*\S) (\d+)""")
        private val SEPARATOR = Regex("""(?:\n[ \t]*-{4,}[ \t]*)+\s*$""")
        private val KNOWN: Map<String, String> =
            (PartsOfSpeech.NAMES + BEFORE_DEFINITIONS + AFTER_DEFINITIONS).associateBy { key(it) }

        private fun key(title: String): String = title.trim().replace(Regex("\\s+"), " ").lowercase()

        /**
         * The heading in [numbered] that [title] names, written as [numbered] writes it, and its number:
         * `null` for `Etymology` itself, 2 for `etymology 2`. `null` when [title] is none of [numbered],
         * numbered or not.
         */
        internal fun numberedHeading(title: String, numbered: Set<String>): Pair<String, Int?>? {
            val key = key(title)
            val match = NUMBERED.matchEntire(key)
            val base = if (match == null) key else match.groupValues[1]
            val name = numbered.firstOrNull { key(it) == base } ?: return null
            return name to match?.let { it.groupValues[2].toIntOrNull() }
        }

        private fun isNumbered(title: String?, numbered: Set<String>): Boolean =
            numberedHeading(title.orEmpty(), numbered)?.second != null

        private fun renamed(section: Section, catalog: Catalog, numbered: Set<String>): Section {
            val children = section.subsections.map { renamed(it, catalog, numbered) }
            val heading =
                section.heading?.let { heading ->
                    canonical(heading, catalog, numbered)?.let { Heading(Markup.of(it), heading.level) }
                }
            if (heading == null && children.zip(section.subsections).all { [a, b] -> a === b }) return section
            return section.copy(heading = heading ?: section.heading, subsections = children)
        }

        /** What [heading] should say, or `null` when it already says it or is not one the layout names. */
        private fun canonical(heading: Heading, catalog: Catalog, numbered: Set<String>): String? {
            val written = heading.title.serialize()
            val key = key(written)
            val counted = numberedHeading(written, numbered)
            val name =
                when {
                    counted != null -> counted.first + counted.second?.let { " $it" }.orEmpty()
                    heading.level == LANGUAGE_LEVEL -> {
                        val known =
                            catalog.languages.firstOrNull { !it.isEtymologyOnly && key(it.name) == key }
                        if (known != null) known.name
                        else written.trim().takeIf { it.isNotEmpty() && '<' !in it && "{{" !in it }
                    }
                    else -> KNOWN[key]
                }
            return name?.takeIf { it != written }
        }

        private fun unseparated(entry: Section): Section {
            val languages = entry.subsections
            if (languages.none { SEPARATOR.containsMatchIn(it.serialize()) }) return entry
            val lead = entry.nodes.joinToString("") { it.serialize() }
            val text =
                lead +
                    languages
                        .mapIndexed { index, section ->
                            val written = section.serialize()
                            if (!SEPARATOR.containsMatchIn(written)) written
                            else
                                written.replace(SEPARATOR, "").trimEnd() +
                                    if (index == languages.lastIndex) "\n" else "\n\n"
                        }
                        .joinToString("")
            return Wikitext.parse(text).outline()
        }

        private fun languagesOrdered(entry: Section): Section {
            val sections = entry.subsections
            if (sections.any { it.level != LANGUAGE_LEVEL }) return entry
            val sorted =
                sections.sortedWith(
                    compareBy(
                        { languageRank(it.title!!).first },
                        { languageRank(it.title!!).second },
                    )
                )
            return reordered(entry, sorted)
        }

        private fun headingsOrdered(
            section: Section,
            underPartOfSpeech: Boolean,
            numbered: Set<String>,
        ): Section {
            val children =
                section.subsections.map {
                    headingsOrdered(it, underPartOfSpeech = PartsOfSpeech.isPartOfSpeech(it.title), numbered)
                }
            val counted = children.any { isNumbered(it.title, numbered) }
            val sorted =
                if (section.heading == null || counted) children
                else
                    children.sortedWith(
                        compareBy(
                            { rank(it, underPartOfSpeech, numbered).first },
                            { rank(it, underPartOfSpeech, numbered).second },
                        )
                    )
            val same = children.zip(section.subsections).all { [a, b] -> a === b }
            return if (sorted == children && same) section
            else if (sorted == children) section.copy(subsections = children) else reordered(section, sorted)
        }

        /**
         * Where [section] goes among its siblings: a group, before, among or after the parts of speech, and a
         * place in it.
         */
        private fun rank(
            section: Section,
            underPartOfSpeech: Boolean,
            numbered: Set<String>,
        ): Pair<Int, Int> = rank(section.title.orEmpty(), underPartOfSpeech, numbered)

        /**
         * Where a heading [title] goes among its siblings: a group, before, among or after the parts of
         * speech, and a place in it. A heading in [numbered] goes where its name without the number would.
         */
        internal fun rank(
            title: String,
            underPartOfSpeech: Boolean,
            numbered: Set<String>,
        ): Pair<Int, Int> {
            val counted = if (underPartOfSpeech) null else numberedHeading(title, numbered)?.first
            val before = if (underPartOfSpeech) -1 else BEFORE_DEFINITIONS.indexOf(counted ?: title)
            val after = AFTER_DEFINITIONS.indexOf(title)
            return when {
                before >= 0 -> 0 to before
                after >= 0 -> 2 to after
                else -> 1 to 0
            }
        }

        /** [section] with its subsections in [order], their text kept and one blank line between them. */
        private fun reordered(section: Section, order: List<Section>): Section {
            if (order.zip(section.subsections).all { [a, b] -> a === b }) return section
            val written = section.serialize()
            val ending = written.substring(written.trimEnd().length)
            val head =
                (section.heading?.serialize().orEmpty() + section.nodes.joinToString("") { it.serialize() })
            val separator = if (head.isEmpty() || head.endsWith("\n")) "" else "\n"
            val text =
                head +
                    separator +
                    order.joinToString("\n\n") { it.serialize().trimEnd() } +
                    ending.ifEmpty { "" }
            val outline = Wikitext.parse(text).outline()
            return if (section.heading == null) outline else outline.subsections.single()
        }
    }
}

package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.polyglossa.Catalog
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Entries laid out as WT:ELE says, a rule at a time. */
class EntryNormalizerTest {

    private val languages =
        Catalog.fromExports(
            """{"en":{"1":"English"},"fr":{"1":"French"},"mul":{"1":"Translingual"}}""",
            "{}",
            "{}",
            "{}",
            "{}",
            "{}",
        )

    private fun normalize(text: String, pass: LayoutPass) =
        EntryNormalizer(listOf(pass)).normalize(text, languages)

    @Test
    fun `an entry already laid out comes back byte for byte`() {
        val text =
            "{{also|Lava}}\n==English==\n===Etymology===\nFrom Italian.\n\n===Noun===\n{{en-noun}}\n\n# Molten rock.\n\n===Anagrams===\n* [[aval]]\n\n==French==\n===Noun===\n# lave"

        EntryNormalizer.ELE.normalize(text, languages) shouldBe text
    }

    @Test
    fun `headings are written in their own case and without spaces`() {
        normalize(
            "== english ==\n=== proper Noun ===\n# x\n\n===etymology 2===\ny\n===Unknownish===\nz",
            EntryNormalizer.HEADING_NAMES,
        ) shouldBe "==English==\n===Proper noun===\n# x\n\n===Etymology 2===\ny\n===Unknownish===\nz"
    }

    @Test
    fun `the rule between language sections goes`() {
        normalize(
            "==English==\n# a\n\n----\n\n==French==\n# b\n----\n",
            EntryNormalizer.NO_SEPARATORS,
        ) shouldBe "==English==\n# a\n\n==French==\n# b\n"
    }

    @Test
    fun `languages are ordered Translingual English then by name`() {
        normalize(
            "{{also|x}}\n==French==\n# f\n\n==English==\n# e\n\n==Translingual==\n# t\n\n==Dutch==\n# d",
            EntryNormalizer.LANGUAGE_ORDER,
        ) shouldBe
            "{{also|x}}\n==Translingual==\n# t\n\n==English==\n# e\n\n==Dutch==\n# d\n\n==French==\n# f"
    }

    @Test
    fun `languages are ordered on a page that starts with its first heading`() {
        normalize("==French==\n# f\n\n==English==\n# e", EntryNormalizer.LANGUAGE_ORDER) shouldBe
            "==English==\n# e\n\n==French==\n# f"
    }

    @Test
    fun `a section built with nothing after its heading and a subsection without one is ordered too`() {
        val usage = Section(Heading(Markup.of("Usage notes"), 3), Wikitext.parse("\nu").nodes)
        val loose = Section(null, Wikitext.parse("loose").nodes)
        val english = Section(Heading(Markup.of("English"), 2), emptyList(), listOf(usage, loose))

        EntryNormalizer.HEADING_ORDER.apply(Section(null, emptyList(), listOf(english)), languages)
            .serialize() shouldBe "==English==\nloose\n\n===Usage notes===\nu"
    }

    @Test
    fun `language names sort with their diacritics aside as Wiktionary sorts them`() {
        val text = "==Ömie==\n# m\n\n==Réunion Creole French==\n# r\n\n==Romanian==\n# o"

        normalize(text, EntryNormalizer.LANGUAGE_ORDER) shouldBe text
        EntryNormalizer.sortKey("Ǎnglish Æ") shouldBe "anglish ae"
    }

    @Test
    fun `headings are ordered before and after the definitions`() {
        val text =
            "==English==\n===Noun===\n# n\n\n====Translations====\nt\n\n====Synonyms====\ns\n\n" +
                "===Pronunciation===\np\n\n===Etymology===\ne\n\n===References===\nr\n\n===Verb===\n# v"
        normalize(text, EntryNormalizer.HEADING_ORDER) shouldBe
            "==English==\n===Etymology===\ne\n\n===Pronunciation===\np\n\n===Noun===\n# n\n\n" +
                "====Synonyms====\ns\n\n====Translations====\nt\n\n===Verb===\n# v\n\n===References===\nr"
    }

    @Test
    fun `a level with numbered etymologies keeps its order so a shared pronunciation stays on top`() {
        val text =
            "==English==\n===Pronunciation===\np\n\n===Etymology 1===\n====Noun====\n# a\n\n===Etymology 2===\n====Verb====\n# b"

        normalize(text, EntryNormalizer.HEADING_ORDER) shouldBe text
    }

    @Test
    fun `numbered pronunciations are sorted unless the entry is said to number them`() {
        val text = "==English==\n===Pronunciation 1===\n====Noun====\n# a\n\n===Etymology===\ne"

        normalize(text, EntryNormalizer.HEADING_ORDER) shouldBe
            "==English==\n===Etymology===\ne\n\n===Pronunciation 1===\n====Noun====\n# a"
        val both = setOf("Etymology", "Pronunciation")
        normalize(text, EntryNormalizer.headingOrder(both)) shouldBe text
        normalize("==English==\n===pronunciation 2===\n# a", EntryNormalizer.headingNames(both)) shouldBe
            "==English==\n===Pronunciation 2===\n# a"
        normalize("==English==\n===pronunciation 2===\n# a", EntryNormalizer.HEADING_NAMES) shouldBe
            "==English==\n===pronunciation 2===\n# a"
    }

    @Test
    fun `a language heading the catalog does not know is only trimmed`() {
        normalize(
            "== Klingon ==\n# a\n\n==<b>x</b>==\n# b\n\n=={{l|en|y}}==\n# c\n\n== ==\n# d",
            EntryNormalizer.HEADING_NAMES,
        ) shouldBe "==Klingon==\n# a\n\n==<b>x</b>==\n# b\n\n=={{l|en|y}}==\n# c\n\n== ==\n# d"
        EntryNormalizer(listOf(EntryNormalizer.HEADING_NAMES))
            .normalize("==early modern english==\n# e", TEST_CATALOG) shouldBe "==early modern english==\n# e"
    }

    @Test
    fun `only the language sections that end in a rule lose it`() {
        normalize(
            "==English==\n# a\n\n==French==\n# b\n----\n\n==Dutch==\n# c",
            EntryNormalizer.NO_SEPARATORS,
        ) shouldBe "==English==\n# a\n\n==French==\n# b\n\n==Dutch==\n# c"
    }

    @Test
    fun `languages under another level are left in their order`() {
        val text = "=Title=\n==French==\n# f\n\n==English==\n# e"
        normalize(text, EntryNormalizer.LANGUAGE_ORDER) shouldBe text
    }

    @Test
    fun `no rule at all gives the text back with the bundled catalog`() {
        EntryNormalizer(emptyList()).normalize("==english==\n# x") shouldBe "==english==\n# x"
    }
}

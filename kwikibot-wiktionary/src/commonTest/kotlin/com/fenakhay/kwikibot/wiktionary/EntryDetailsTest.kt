package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.polyglossa.Catalog
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Entries read and edited where their layout is unusual: missing parts, odd nesting and bare sections. */
class EntryDetailsTest {

    private val english = language("en")
    private val french = language("fr")

    @Test
    fun `a language is found by its name when the catalog read with does not know it`() {
        val entry =
            Entry.parse(
                "==Klingon==\n# a\n\n==French==\n# b\n",
                Catalog.fromExports("{}", "{}", "{}", "{}", "{}", "{}"),
            )
        entry.languages.map { it.language } shouldBe listOf(null, null)
        entry[french]?.name shouldBe "French"
        entry[language("ro")] shouldBe null
        entry.toString() shouldBe entry.serialize()
    }

    @Test
    fun `language sections nested under an odd heading are still found`() {
        val entry = Entry.parse("=A=\n===B===\n# x\n==English==\n# y\n", TEST_CATALOG)
        entry.languages.map { it.name } shouldBe listOf("English")
    }

    @Test
    fun `an entry is read from markup as from text`() {
        val text = "==English==\n===Noun===\n# cat\n"
        Entry.of(Wikitext.parse(text), TEST_CATALOG).serialize() shouldBe text
        Entry.of(Wikitext.parse(text)).languages.single().language?.code shouldBe "en"
    }

    @Test
    fun `a language that sorts last goes at the end and an empty page takes one`() {
        val entry = Entry.parse("==English==\n# cat", TEST_CATALOG)
        entry.withLanguage(french, "# chat").serialize() shouldBe "==English==\n# cat\n\n==French==\n# chat\n"
        Entry.parse("", TEST_CATALOG).withLanguage(french).serialize() shouldBe "==French==\n"
    }

    @Test
    fun `a section goes last when the layout says so but not under another entry's etymology`() {
        val page = "==English==\n===Etymology 1===\nA.\n\n===Etymology 2===\nB.\n"
        val entry = Entry.parse(page, TEST_CATALOG)
        val other = Entry.parse(page, TEST_CATALOG)
        assertFailsWith<IllegalArgumentException> {
            entry.edit(english) { it.withSection("Noun", "# x", other[english]!!.etymologies[0]) }
        }
        entry.edit(english) { it.withSection("References") }.serialize() shouldBe
            page + "\n===References===\n"
    }

    @Test
    fun `sections without a heading have empty names and no number`() {
        val lead = Entry.parse("{{also|x}}\n==English==\n# y\n", TEST_CATALOG).lead
        LanguageSection(lead, null).name shouldBe ""
        Etymology(lead).number shouldBe null
        Etymology(lead).text.serialize() shouldBe "{{also|x}}\n"
        PartOfSpeech(lead).name shouldBe ""
        PartsOfSpeech.isPartOfSpeech(null) shouldBe false
    }

    @Test
    fun `a categorization of another kind or for other languages gets its own line`() {
        val entry =
            Entry.parse("==English==\n{{en-noun}}\n# x\n{{cln|en,fr|nouns}}\n{{C|en|Food}}", TEST_CATALOG)
        entry.edit(english) { it.withCategories(cln(english, "verbs")) }.serialize() shouldBe
            "==English==\n{{en-noun}}\n# x\n{{cln|en,fr|nouns}}\n{{C|en|Food}}\n{{cln|en|verbs}}\n"
    }

    @Test
    fun `the headword language comes from the first template that names one`() {
        val noun = { text: String ->
            Entry.parse("==English==\n===Noun===\n$text\n", TEST_CATALOG)[english]!!.partsOfSpeech.single()
        }
        noun("{{head}} {{xx-yy-noun}} {{gem-pro-noun}}").headwordLanguage(TEST_CATALOG) shouldBe
            language("gem-pro")
        noun("{{head|xx}}").headwordLanguage(TEST_CATALOG) shouldBe null
        noun("# no headword").headwordLanguage(TEST_CATALOG) shouldBe null
        noun("{{en-noun}}").headwordLanguage()?.code shouldBe "en"
    }

    @Test
    fun `examples and quotations go with the definition above at the same depth or deeper`() {
        Definition.read("#: stray\n# a\n#\n## b\n#: too shallow\n##* quoted\n##:: deep\n# ") shouldBe
            listOf(Definition("a", 1), Definition("b", 2, listOf("deep"), listOf("quoted")))
    }

    @Test
    fun `a quotation before any definition belongs to none`() {
        Definition.read("#* stray\n# a\n#* quoted") shouldBe
            listOf(Definition("a", 1, quotations = listOf("quoted")))
    }

    @Test
    fun `a subsection built without a heading is no etymology and ranks among the parts of speech`() {
        val loose = Section(null, Wikitext.parse("loose\n").nodes)
        val section =
            LanguageSection(
                Section(Heading(Markup.of("English"), 2), Wikitext.parse("\n").nodes, listOf(loose)),
                english,
            )

        section.etymologies shouldBe emptyList()
        section.withSection("Etymology", "e").section.serialize() shouldBe
            "==English==\n===Etymology===\ne\n\nloose\n"
        section.withSection("Usage notes", "u").section.serialize() shouldBe
            "==English==\nloose\n\n===Usage notes===\nu\n"
    }

    @Test
    fun `a first definition goes after the headword line with a blank line between`() {
        val noun = { text: String ->
            Entry.parse("==English==\n===Noun===\n$text", TEST_CATALOG)[english]!!.partsOfSpeech.single()
        }
        noun("{{en-noun}}\n").withDefinition("A cat.").section.serialize() shouldBe
            "===Noun===\n{{en-noun}}\n\n# A cat.\n"
        noun("{{en-noun}}").withDefinition("A cat.").section.serialize() shouldBe
            "===Noun===\n{{en-noun}}\n\n# A cat.\n"
        noun("").withDefinition("A cat.").section.serialize() shouldBe "===Noun===\n# A cat.\n"
        noun("# x\n").withSection("Synonyms").section.serialize() shouldBe
            "===Noun===\n# x\n\n====Synonyms====\n"
    }
}

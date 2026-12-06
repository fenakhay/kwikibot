package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.polyglossa.Catalog
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** An entry read by its headings. */
class EntryTest {

    private val languages =
        Catalog.fromExports(
            """{"en":{"1":"English"},"fr":{"1":"French"},"nl":{"1":"Dutch"}}""",
            "{}",
            "{}",
            "{}",
            "{}",
            "{}",
        )

    private val text =
        """
        {{also|Lava}}
        ==English==
        ===Etymology 1===
        From {{bor|en|it|lava}}.

        ====Noun====
        {{en-noun|~}}

        # [[molten|Molten]] rock.
        #: {{ux|en|The '''lava''' flowed.}}
        #* {{quote-book|en|year=1900}}
        ## Such rock once cooled.
        # A [[colour]].

        ===Etymology 2===
        ====Verb====
        {{head|en|verb}}

        # To flow like lava.

        ===Pronunciation===
        * {{IPA|en|/ˈlɑːvə/}}

        ==French==
        ===Noun===
        {{fr-noun|f}}

        # [[lava]]

        ==Klingon==
        ===Noun===
        # Something.
        """
            .trimIndent()

    private val entry = Entry.parse(text, languages)

    @Test
    fun `language sections are found with their languages and the lead kept`() {
        entry.languages.map { it.name } shouldBe listOf("English", "French", "Klingon")
        entry.languages.map { it.language?.code } shouldBe listOf("en", "fr", null)
        entry.lead.serialize().trim() shouldBe "{{also|Lava}}"
        entry[checkNotNull(languages["fr"])]?.name shouldBe "French"
        entry["Dutch"] shouldBe null
    }

    @Test
    fun `etymologies parts of speech headwords and definitions are read`() {
        val english = checkNotNull(entry["English"])

        english.etymologies.map { it.number } shouldBe listOf(1, 2)
        english.partsOfSpeech.map { it.name } shouldBe listOf("Noun", "Verb")
        english.etymologies[1].partsOfSpeech().map { it.name } shouldBe listOf("Verb")
        english.sections("Pronunciation").size shouldBe 1

        val noun = english.partsOfSpeech.first()
        noun.headwords.map { it.title } shouldBe listOf("en-noun")
        noun.headwordLanguage(languages)?.code shouldBe "en"
        english.partsOfSpeech[1].headwordLanguage(languages)?.code shouldBe "en"
        noun.definitions shouldBe
            listOf(
                Definition(
                    "[[molten|Molten]] rock.",
                    1,
                    examples = listOf("{{ux|en|The '''lava''' flowed.}}"),
                    quotations = listOf("{{quote-book|en|year=1900}}"),
                ),
                Definition("Such rock once cooled.", 2),
                Definition("A [[colour]].", 1),
            )
        entry["French"]?.partsOfSpeech?.single()?.headwordLanguage(languages)?.code shouldBe "fr"
    }

    @Test
    fun `an entry laid out another way still parses`() {
        val odd = Entry.parse("Some text\n===Noun===\n# x\n=Title=\n==English==\n# loose", languages)

        odd.languages.map { it.name } shouldBe listOf("English")
        odd.languages.single().partsOfSpeech shouldBe emptyList()
        Entry.parse("").languages shouldBe emptyList()
    }
}

package com.fenakhay.kwikibot.wiktionary

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Entries edited where the entry layout puts things, every other byte kept. */
class EntryEditTest {

    private val english = language("en")
    private val french = language("fr")

    private val page =
        """
        {{also|Cat}}
        ==English==

        ===Noun===
        {{en-noun}}

        # A [[feline]].

        ==Romanian==

        ===Noun===
        {{ro-noun}}

        # [[cat]]
        """
            .trimIndent() + "\n"

    private val entry = Entry.parse(page, TEST_CATALOG)

    @Test
    fun `an entry no one edits writes back as it was read`() {
        entry.serialize() shouldBe page
        entry.languages.map { it.name } shouldBe listOf("English", "Romanian")
    }

    @Test
    fun `a language goes where the layout orders it with a blank line on each side`() {
        val edited = entry.withLanguage(french, "===Noun===\n{{fr-noun|m}}\n\n# [[cat]]")
        edited.languages.map { it.name } shouldBe listOf("English", "French", "Romanian")
        edited.serialize() shouldBe
            page.replace(
                "==Romanian==",
                "==French==\n\n===Noun===\n{{fr-noun|m}}\n\n# [[cat]]\n\n==Romanian==",
            )
        entry.withLanguage(language("mul")).languages.first().name shouldBe "Translingual"
        assertFailsWith<IllegalArgumentException> { entry.withLanguage(english) }
        assertFailsWith<IllegalArgumentException> { entry.edit(french) { it } }
    }

    @Test
    fun `a section goes before or among or after the parts of speech as the layout says`() {
        val edited =
            entry.edit(english) {
                it.withSection("Etymology", "From {{inh|en|enm|cat}}.")
                    .withSection("Verb", "{{en-verb}}\n\n# To x.")
            }
        edited.serialize() shouldBe
            """
            {{also|Cat}}
            ==English==

            ===Etymology===
            From {{inh|en|enm|cat}}.

            ===Noun===
            {{en-noun}}

            # A [[feline]].

            ===Verb===
            {{en-verb}}

            # To x.

            ==Romanian==

            ===Noun===
            {{ro-noun}}

            # [[cat]]
            """
                .trimIndent() + "\n"
    }

    @Test
    fun `a definition goes after the last one and a section under a part of speech in the layout's order`() {
        val edited =
            entry.edit(english) { section ->
                section.edit(section.partsOfSpeech.single()) {
                    it.withDefinition("A [[lion]].", listOf("The cat roared."))
                        .withSection("Translations", "{{trans-top|feline}}\n{{trans-bottom}}")
                        .withSection("Synonyms", "* {{l|en|puss}}")
                }
            }
        edited.serialize() shouldBe
            page.replace(
                "# A [[feline]].\n",
                "# A [[feline]].\n# A [[lion]].\n#: The cat roared.\n\n" +
                    "====Synonyms====\n* {{l|en|puss}}\n\n" +
                    "====Translations====\n{{trans-top|feline}}\n{{trans-bottom}}\n",
            )
        edited[english]!!.partsOfSpeech.single().definitions.map { it.text } shouldBe
            listOf("A [[feline]].", "A [[lion]].")
    }

    @Test
    fun `with numbered etymologies a part of speech has to say which one it goes under`() {
        val numbered =
            Entry.parse(
                "==English==\n\n===Etymology 1===\nA.\n\n====Noun====\n{{en-noun}}\n\n# x\n\n" +
                    "===Etymology 2===\nB.\n\n====Verb====\n{{en-verb}}\n\n# y\n",
                TEST_CATALOG,
            )
        assertFailsWith<IllegalArgumentException> {
            numbered.edit(english) { it.withSection("Adjective", "{{en-adj}}\n\n# z") }
        }
        val edited =
            numbered.edit(english) { it.withSection("Adjective", "{{en-adj}}\n\n# z", it.etymologies[1]) }
        edited.serialize() shouldBe numbered.serialize() + "\n====Adjective====\n{{en-adj}}\n\n# z\n"
    }

    @Test
    fun `a pronunciation shared by numbered etymologies goes above the first of them`() {
        val numbered =
            Entry.parse(
                "==French==\n\n===Etymology 1===\nFrom x.\n\n====Noun====\n{{fr-noun}}\n\n# house\n\n" +
                    "===Etymology 2===\nFrom y.\n\n====Verb====\n{{fr-verb}}\n\n# to house\n",
                TEST_CATALOG,
            )
        val edited = numbered.edit(french) { it.withSection("Pronunciation", "* {{audio|fr|x.ogg}}") }
        edited.serialize() shouldBe
            numbered
                .serialize()
                .replace(
                    "===Etymology 1===",
                    "===Pronunciation===\n* {{audio|fr|x.ogg}}\n\n===Etymology 1===",
                )
        numbered.edit(french) { it.withSection("Alternative forms", "* x") }.serialize() shouldBe
            numbered
                .serialize()
                .replace("===Etymology 1===", "===Alternative forms===\n* x\n\n===Etymology 1===")
    }

    @Test
    fun `another numbered etymology goes after the last one and before what follows them all`() {
        val numbered =
            Entry.parse(
                "==English==\n\n===Etymology 1===\nA.\n\n===Etymology 2===\nB.\n\n===References===\n* r\n",
                TEST_CATALOG,
            )
        numbered.edit(english) { it.withSection("Etymology 3", "C.") }.serialize() shouldBe
            numbered.serialize().replace("===References===", "===Etymology 3===\nC.\n\n===References===")
    }

    @Test
    fun `pronunciation is numbered only for an entry said to number it`() {
        val numbered =
            Entry.parse(
                "==English==\n\n===Pronunciation 1===\n* a\n\n====Noun====\n# x\n\n" +
                    "===Pronunciation 2===\n* b\n\n====Verb====\n# y\n",
                TEST_CATALOG,
            )
        val both = setOf("Etymology", "Pronunciation")
        numbered
            .edit(english) { it.withSection("Etymology", "From z.", numbered = both) }
            .serialize() shouldBe
            numbered
                .serialize()
                .replace("===Pronunciation 1===", "===Etymology===\nFrom z.\n\n===Pronunciation 1===")
        numbered.edit(english) { it.withSection("Etymology", "From z.") }.serialize() shouldBe
            numbered
                .serialize()
                .replace("===Pronunciation 1===", "===Etymology===\nFrom z.\n\n===Pronunciation 1===")
        EntryNormalizer.numberedHeading("Pronunciation 2", EntryNormalizer.NUMBERED_HEADINGS) shouldBe null
        EntryNormalizer.numberedHeading("pronunciation  2", both) shouldBe ("Pronunciation" to 2)
        EntryNormalizer.numberedHeading("Etymology", both) shouldBe ("Etymology" to null)
    }

    @Test
    fun `categories go on a line at the end of the section and join a template of the same kind`() {
        val once = entry.edit(english) { it.withCategories(topic(english, "Cats")) }
        once.serialize() shouldBe page.replace("# A [[feline]].\n", "# A [[feline]].\n{{C|en|Cats}}\n")
        once[english]!!.categories shouldBe listOf("en:Cats")

        val twice = once.edit(english) { it.withCategories(topic(english, "Felids", "Cats")) }
        twice.serialize() shouldBe
            page.replace("# A [[feline]].\n", "# A [[feline]].\n{{C|en|Cats|Felids}}\n")

        val linked = Entry.parse("==English==\n# x\n[[Category:en:Cats]]\n", TEST_CATALOG)
        linked.edit(english) { it.withCategories(topic(english, "Cats")) }.serialize() shouldBe
            linked.serialize()
        linked.edit(english) { it.withCategories(cln(english, "nouns")) }.serialize() shouldBe
            "==English==\n# x\n[[Category:en:Cats]]\n{{cln|en|nouns}}\n"
    }
}

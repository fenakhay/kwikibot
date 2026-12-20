package com.fenakhay.kwikibot.wiktionary

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What a term's modifiers give, read by the names `Module:parameter utilities` gives them. */
class InlineModifierValuesTest {

    @Test
    fun `each link modifier is read by its own name`() {
        val term =
            InlineModifiers.parseTerm(
                "кот<tr:kot><ts:kɔt><alt:Кот><pos:noun><lit:tomcat><ng:informal><id:feline><gloss:cat>"
            )
        term.transliteration shouldBe "kot"
        term.transcription shouldBe "kɔt"
        term.alt shouldBe "Кот"
        term.partOfSpeech shouldBe "noun"
        term.literal shouldBe "tomcat"
        term.nonGloss shouldBe "informal"
        term.senseId shouldBe "feline"
        term.gloss shouldBe "cat"
    }

    @Test
    fun `a term without a modifier gives nothing for it`() {
        val term = InlineModifiers.parseTerm("cat")
        term.gloss shouldBe null
        term.transliteration shouldBe null
        term.genders shouldBe emptyList()
        term.script(TEST_CATALOG) shouldBe null
        term.language(TEST_CATALOG) shouldBe null
        term.qualifiers shouldBe emptyList()
        term.labels shouldBe emptyList()
        term.references shouldBe emptyList()
    }

    @Test
    fun `a language modifier names a language of the catalog and a script one a script`() {
        InlineModifiers.parseTerm("chat<lang: fr >").language(TEST_CATALOG) shouldBe language("fr")
        InlineModifiers.parseTerm("chat<lang:xx>").language(TEST_CATALOG) shouldBe null
        InlineModifiers.parseTerm("chat<sc:Zzzz>").script(TEST_CATALOG) shouldBe null
    }

    @Test
    fun `a language and a script are looked up in the bundled catalog unless another is given`() {
        val term = InlineModifiers.parseTerm("chat<lang: fr ><sc:Latn>")
        term.language()?.code shouldBe "fr"
        term.script()?.code shouldBe "Latn"
    }

    @Test
    fun `right qualifiers labels and accents are read on their own side`() {
        val term = InlineModifiers.parseTerm("tomato<qq:rare><ll:US,,Canada><a:RP><aa:GA, NYC>")
        term.rightQualifiers shouldBe listOf("rare")
        term.qualifiers shouldBe emptyList()
        term.rightLabels shouldBe listOf("US", "Canada")
        term.accents shouldBe listOf("RP")
        term.rightAccents shouldBe listOf("GA, NYC")
        InlineModifiers.parseTerm("x<g:m,,f>").genders shouldBe listOf("m", "f")
    }

    @Test
    fun `a modifier written as a flag gives an empty qualifier and no labels or references`() {
        val term = InlineModifiers.parseTerm("x<qq><l>")
        term.rightQualifiers shouldBe listOf("")
        term.labels shouldBe emptyList()
        InlineModifiers.parseTerm("x<ref>").modifiers.map { it.prefix } shouldBe listOf("ref")
        val references = InlineModifiers.parseTerm("x<ref>")
        references.references shouldBe emptyList()
    }
}

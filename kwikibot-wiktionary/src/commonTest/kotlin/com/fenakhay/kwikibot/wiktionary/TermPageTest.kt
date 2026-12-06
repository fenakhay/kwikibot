package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

/** The page a term is on, as `Module:links` works it out. */
class TermPageTest {

    @Test
    fun `reconstructed and appendix terms live in their namespaces under the full language's name`() {
        TermPage.of(language("gem-pro"), "*fehu", null).title shouldBe "Reconstruction:Proto-Germanic/fehu"
        TermPage.of(language("gem-pro"), "*fehu").reconstructed shouldBe true
        TermPage.of(language("en-ear"), "*foo").title shouldBe "Reconstruction:English/foo"
        TermPage.of(language("art-blk"), "word").title shouldBe "Appendix:Bolak/word"
        TermPage.of(language("en"), "cat").title shouldBe "cat"
        TermPage.of(language("en"), ":Appendix:Glossary").title shouldBe "Appendix:Glossary"
    }

    @Test
    fun `an unattested language needs a star unless the term is escaped with two exclamation marks`() {
        assertFailsWith<IllegalArgumentException> { TermPage.of(language("gem-pro"), "fehu") }
        assertFailsWith<IllegalArgumentException> { TermPage.of(language("qfa-sub-ibe"), "vega") }
        TermPage.of(language("gem-pro"), "!!fehu").title shouldBe "fehu"
    }

    @Test
    fun `a title gives back its term and the language it names`() {
        val reconstruction = TermPage.parse("Reconstruction:Proto-Germanic/fehu", TEST_CATALOG)
        reconstruction.language shouldBe language("gem-pro")
        reconstruction.term shouldBe "*fehu"
        TermPage.parse("Appendix:Bolak/word", TEST_CATALOG).language shouldBe language("art-blk")
        TermPage.parse("cat", TEST_CATALOG) shouldBe TermPage(null, "cat", "cat")
        TermPage.parse("Appendix:Glossary", TEST_CATALOG).language shouldBe null
    }

    @Test
    fun `the wiki works out entry names many to a request`() = runTest {
        val asked = mutableListOf<String>()
        val wiki =
            FakeWiki(
                FakePageService(
                    expander = { text, _ ->
                        asked += text
                        val term = text.substringAfter("|3=").removeSuffix("}}").replace("{{!}}", "|")
                        if (text.startsWith("{{#invoke:languages/templates|getByCodeAllowEtym|gem-pro"))
                            "\n" + term.replace("ō", "o")
                        else term.replace("ō", "o")
                    }
                )
            )
        wiki.termPages(language("en"), listOf("amō", "a|b")).map { it.title } shouldBe listOf("amo", "a|b")
        asked.last() shouldBe "{{#invoke:languages/templates|getByCodeAllowEtym|en|makeEntryName|3=a{{!}}b}}"
        wiki.termPages(language("gem-pro"), listOf("*fōhu")).single().title shouldBe
            "Reconstruction:Proto-Germanic/fohu"
    }
}

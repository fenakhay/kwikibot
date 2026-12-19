package com.fenakhay.kwikibot.model.render

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ParsedPageTest {
    private val ref = PageRef(WikiId("enwiktionary"), Title.Local(Namespace.TEMPLATE, "col"))

    @Test
    fun `a parse holds only what was asked of it`() {
        val nothing = ParsedPage()

        nothing.html shouldBe null
        nothing.sections shouldBe emptyList()
        nothing.links shouldBe emptyList()
        nothing.templates shouldBe emptyList()
        nothing.categories shouldBe emptyList()
        nothing.images shouldBe emptyList()
        nothing.externalLinks shouldBe emptyList()
        nothing.revision shouldBe null
        nothing.limitReport shouldBe null
    }

    @Test
    fun `a parse keeps its sections and whether what it links to exists`() {
        val section = RenderedSection("1", "Etymology", 3, 2, "1.1", "Etymology", byteOffset = null)
        val parsed =
            ParsedPage(
                html = "<p>lava</p>",
                sections = listOf(section),
                templates = listOf(ResolvedLink(ref, exists = true)),
                revision = RevisionId(42),
                limitReport = LimitReport(),
            )

        parsed.sections.single().heading shouldBe "Etymology"
        parsed.sections.single().byteOffset shouldBe null
        parsed.sections.single() shouldBe section.copy(index = "1", level = 3, tocLevel = 2, number = "1.1")
        parsed.sections.single().anchor shouldBe "Etymology"
        parsed.templates.single().page shouldBe ref
        parsed.templates.single().exists shouldBe true
        parsed.revision shouldBe RevisionId(42)
    }
}

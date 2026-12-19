package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.node.WikiLink
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test

class WikiLinkParsingTest {

    private fun parse(text: String): Markup = Wikitext.parse(text).also { it.serialize() shouldBe text }

    /** The text of the one link [text] is, as written. */
    private fun label(text: String): String? =
        parse(text).nodes.single().shouldBeInstanceOf<WikiLink>().text?.serialize()

    private fun titles(text: String): List<String> = parse(text).wikilinks().map { it.title }

    @Test
    fun `the text of a link may hold a bracket on its own`() {
        label("[[a|b[]]") shouldBe "b["
        label("[[a|[b]]]") shouldBe "[b]"
        label("[[a|b]c]]") shouldBe "b]c"
    }

    @Test
    fun `the text of a link may not hold another link`() {
        titles("[[a|b[[c]]]]") shouldBe listOf("c")
    }

    @Test
    fun `a link whose text ends in an external link takes the bracket after its own two`() {
        label("[[a|[http://x y]]]") shouldBe "[http://x y]"
        label("[[a|{{b}} [http://x y]]]") shouldBe "{{b}} [http://x y]"
        label("[[a|<!--c--> [http://x y]]]") shouldBe "<!--c--> [http://x y]"
    }

    @Test
    fun `a link's text may hold links inside a template or an argument or a comment or an extension tag`() {
        label("[[a|{{b|[[c]]}}]]") shouldBe "{{b|[[c]]}}"
        label("[[a|{{{b|[[c]]}}}]]") shouldBe "{{{b|[[c]]}}}"
        label("[[a|<!--[[c-->d]]") shouldBe "<!--[[c-->d"
        label("[[a|<ref>[[c]]</ref>]]") shouldBe "<ref>[[c]]</ref>"
        label("[[a|<references/>[]]]") shouldBe "<references/>[]"
    }

    @Test
    fun `a file's caption may hold links whatever the spaces before its name`() {
        titles("[[File:a.png|[[x]]]]") shouldBe listOf("File:a.png", "x")
        titles("[[ File:a.png|[[x]]]]") shouldBe listOf("File:a.png", "x")
        titles("[[Image:a.png|see [[x]] and [[y]]]]") shouldBe listOf("Image:a.png", "x", "y")
    }

    @Test
    fun `a link to a file's page or to a page of another namespace takes no link in its text`() {
        titles("[[:File:a.png|[[x]]]]") shouldBe listOf("x")
        titles("[[Help:a.png|[[x]]]]") shouldBe listOf("x")
        titles("[[a.png|[[x]]]]") shouldBe listOf("x")
    }

    @Test
    fun `a target may start with spaces`() {
        titles("[[ a]]") shouldBe listOf("a")
        titles("[[  a|b]]") shouldBe listOf("a")
    }
}

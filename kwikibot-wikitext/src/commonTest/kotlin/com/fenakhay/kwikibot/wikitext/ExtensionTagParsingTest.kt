package com.fenakhay.kwikibot.wikitext

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ExtensionTagParsingTest {

    private fun parse(text: String): Markup = Wikitext.parse(text).also { it.serialize() shouldBe text }

    @Test
    fun `an extension tag's name and its closing tag's may be followed by any whitespace`() {
        for (space in listOf(" ", "\t", "\n", "\r", "\u000B", "\u000C")) {
            val tag = parse("<ref${space}name=a>x</ref$space>").tags().single()

            tag.name shouldBe "ref"
            tag.contents?.serialize() shouldBe "x"
            tag.closing shouldBe "</ref$space>"
        }
    }

    @Test
    fun `an extension tag's name ends at its attributes or at a slash or where the tag does`() {
        parse("<references group=a />").tags().single().selfClosing shouldBe true
        parse("<references/>").tags().single().selfClosing shouldBe true
        parse("<references></references>").tags().single().selfClosing shouldBe false
    }

    @Test
    fun `a closing tag that never ends or that names another tag closes no extension tag`() {
        for (text in listOf("<ref>x</ref ", "<ref>x</ref", "<ref>x</refs>", "<ref>x</ref y>")) {
            parse(text).tags().shouldBeEmpty()
        }
    }

    @Test
    fun `a page list's only line needs no line break`() {
        val tag = parse("<DynamicPageList>category=a</DynamicPageList>").tags().single()

        tag.contents?.serialize() shouldBe "category=a"
        tag.verbatim shouldBe false
    }

    @Test
    fun `a page list has templates only in the values of the keys it expands`() {
        val list = "<DynamicPageList>\ncategory = {{a}} \ncount={{b}}\nnotcategory={{c}}</DynamicPageList>\n"

        parse(list).templates().map { it.title } shouldBe listOf("a", "c")
        parse("<DynamicPageList>\ncategory = a \ncount=5\n</DynamicPageList>").templates().shouldBeEmpty()
    }

    @Test
    fun `a page list's value that is empty or blank is kept as written`() {
        val list = "<DynamicPageList>\ncategory=\ncategory =   \nnotcategory = {{b}} \n</DynamicPageList>"

        parse(list).tags().single().contents?.serialize() shouldBe
            "\ncategory=\ncategory =   \nnotcategory = {{b}} \n"
        parse("<DynamicPageList>category=</DynamicPageList>").templates().shouldBeEmpty()
    }
}

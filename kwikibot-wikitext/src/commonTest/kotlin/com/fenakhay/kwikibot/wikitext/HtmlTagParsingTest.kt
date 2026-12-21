package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.node.HtmlEntity
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class HtmlTagParsingTest {

    private fun parse(text: String): Markup = Wikitext.parse(text).also { it.serialize() shouldBe text }

    @Test
    fun `a tag's name ends at any whitespace and at a null character`() {
        for (end in listOf(" ", "\t", "\n", "\r", "\u000B", "\u000C", "\u0000")) {
            val tag = parse("<br$end>a").tags().single()

            tag.name shouldBe "br"
            tag.serialize() shouldBe "<br$end>"
        }
    }

    @Test
    fun `a name that runs into another tag makes no tag`() {
        parse("<b<i>x</i>").tags().map { it.name } shouldBe listOf("i")
    }

    @Test
    fun `a closing tag with a template in it closes nothing`() {
        parse("<b>a</b{{x}}>").tags("b").single().contents.shouldBeNull()
        parse("a</b{{x}}>").tags().shouldBeEmpty()
    }

    @Test
    fun `a heading where a tag's attributes would be means there is no tag`() {
        val code = parse("<b \n==x==\n>y</b>")

        code.tags().shouldBeEmpty()
        code.headings() shouldHaveSize 1
    }

    @Test
    fun `a link or a template among a tag's attributes is part of them`() {
        parse("<b [[x]]>y</b>").tags("b").single().attributes.single().serialize() shouldBe " [[x]]"
        parse("<b {{x}}>y</b>").tags("b").single().attributes.single().serialize() shouldBe " {{x}}"
        parse("<b {{x|>}}>y</b>").tags("b").single().contents?.serialize() shouldBe "y"
    }

    @Test
    fun `a numeric entity holds digits only and a hexadecimal one hexadecimal digits only`() {
        val entities = parse("&#x1g; &#12a; &#x1F; &#xg; &#x; &#; &#12; &#xAf; &#xG1;").nodes

        entities.filterIsInstance<HtmlEntity>().map { it.serialize() } shouldBe
            listOf("&#x1F;", "&#12;", "&#xAf;")
    }

    @Test
    fun `a numeric entity takes the ASCII digits and no other script's`() {
        val entities = parse("&#x٣; &#٣; &#x1١; &#xＡ; &#x3;").nodes

        entities.filterIsInstance<HtmlEntity>().map { it.serialize() } shouldBe listOf("&#x3;")
    }

    @Test
    fun `a closing tag whose name a null character ends closes the tag and is written back as it was`() {
        val tag = parse("<center>a</center\u0000>").tags("center").single()

        tag.contents?.serialize() shouldBe "a"
        tag.serialize() shouldBe "<center>a</center\u0000>"
    }
}

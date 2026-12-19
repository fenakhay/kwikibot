package com.fenakhay.kwikibot.wikitext.internal

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class TagAttributesTest {

    private fun value(attributes: String, name: String = "format"): String? =
        TagAttributes.value(attributes, 0, attributes.length, name)

    @Test
    fun `a value is read quoted either way or bare whatever the case of its name`() {
        value(" format=\"wikitext\"") shouldBe "wikitext"
        value(" format='wikitext'") shouldBe "wikitext"
        value(" format=wikitext") shouldBe "wikitext"
        value(" FORMAT = wikitext ") shouldBe "wikitext"
        TagAttributes.value("<pre format=wikitext>", 4, 20, "format") shouldBe "wikitext"
    }

    @Test
    fun `a bare value ends at whitespace or at a closing bracket or where the attributes do`() {
        for (end in listOf(" ", "\t", "\n", "\r", "\u000C", ">")) {
            value("format=a${end}b") shouldBe "a"
        }
        value("format=a/b") shouldBe "a/b"
        value("format=a") shouldBe "a"
    }

    @Test
    fun `a quoted value that is never closed runs to the end`() {
        value("format=\"a b") shouldBe "a b"
        value("format='") shouldBe ""
    }

    @Test
    fun `a name with no value has an empty one`() {
        value("format") shouldBe ""
        value("format=") shouldBe ""
        value("format other=1") shouldBe ""
        value("format =") shouldBe ""
    }

    @Test
    fun `a name ends at whitespace or a slash or a closing bracket or an equals sign`() {
        for (end in listOf(" ", "\t", "/", ">")) {
            value("format${end}x=1") shouldBe ""
            value("format${end}x=1", name = "x") shouldBe "1"
        }
        value("format=x=1", name = "x").shouldBeNull()
    }

    @Test
    fun `whitespace and slashes and closing brackets between attributes are passed over`() {
        value(" / > \t format=a /> x=1 />", name = "x") shouldBe "1"
        value(" />").shouldBeNull()
        value("").shouldBeNull()
    }

    @Test
    fun `the last of a name written twice wins and a name not written has no value`() {
        value("format=a format=b") shouldBe "b"
        value("formats=a").shouldBeNull()
        value("forma=a").shouldBeNull()
        value("fromat=a").shouldBeNull()
    }

    @Test
    fun `runs of whitespace in a value become one space and its ends are trimmed`() {
        value("format=\" a \n\t b \"") shouldBe "a b"
    }

    @Test
    fun `numeric character references are decoded and anything else is kept as written`() {
        value("format=&#119;ikitext") shouldBe "wikitext"
        value("format=&#x77;&#X49;") shouldBe "wI"
        value("format=&amp;&#;&#x;") shouldBe "&amp;&#;&#x;"
        value("format=&#99999999999;") shouldBe "&#99999999999;"
        value("format=&#xFFFFFFFFF;") shouldBe "&#xFFFFFFFFF;"
        value("format=&#1114112;") shouldBe "&#1114112;"
        value("format=&#1114111;") shouldBe "􏿿"
    }

    @Test
    fun `a pre is wikitext only when its format says so`() {
        val wikitext = " format=\"wikitext\""

        TagAttributes.isWikitextPre(wikitext, 0, wikitext.length) shouldBe true
        TagAttributes.isWikitextPre(" format=text", 0, 12) shouldBe false
        TagAttributes.isWikitextPre(" lang=en", 0, 8) shouldBe false
    }
}

package com.fenakhay.kwikibot.wikitext.internal

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.TextNode
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class WriterTest {

    /** [bottom] inside more `<div>`s than are written by recursion. */
    private fun deep(bottom: Node): Markup {
        var code = Markup(listOf(bottom))
        repeat(DEPTH) { code = Markup(listOf(Tag("div", code))) }
        return code
    }

    private fun deep(written: String): String = "<div>".repeat(DEPTH) + written + "</div>".repeat(DEPTH)

    @Test
    fun `text is written as it is`() {
        Writer.write(TextNode("a [[b")) shouldBe "a [[b"
    }

    @Test
    fun `a tag built with nothing in it is written as an empty pair`() {
        Tag("div").serialize() shouldBe "<div></div>"
        Tag("b", wikiMarkup = "'''").serialize() shouldBe "''''''"
    }

    @Test
    fun `a tag built with nothing in it is written as an empty pair however deep it sits`() {
        deep(Tag("div")).serialize() shouldBe deep("<div></div>")
        deep(Tag("b", wikiMarkup = "'''")).serialize() shouldBe deep("''''''")
        deep(Tag("hr", wikiMarkup = "----", selfClosing = true)).serialize() shouldBe deep("----")
    }

    @Test
    fun `a closing tag is written as it was while it still names the tag`() {
        val tag = Tag("div", Markup.of("x"))

        tag.copy(closing = "</DIV>").serialize() shouldBe "<div>x</DIV>"
        tag.copy(closing = "</div >").serialize() shouldBe "<div>x</div >"
        tag.copy(closing = "</div\n>").serialize() shouldBe "<div>x</div\n>"
        tag.copy(closing = "</div/>").serialize() shouldBe "<div>x</div/>"
        tag.copy(closing = "</div\u0000>").serialize() shouldBe "<div>x</div\u0000>"
        tag.copy(closing = "</div\u000C>").serialize() shouldBe "<div>x</div\u000C>"
    }

    @Test
    fun `a closing tag that names another tag or is no closing tag gives way to the tag's own`() {
        val tag = Tag("div", Markup.of("x"))

        for (closing in
            listOf(
                "</divs>",
                "</span>",
                "</di>",
                "</div",
                "<<div>",
                "<div />",
                "",
                "</div<>",
                "</div\u00A0>",
            )) {
            tag.copy(closing = closing).serialize() shouldBe "<div>x</div>"
        }
    }

    private companion object {
        const val DEPTH = 2 * LEVELS_ON_STACK
    }
}

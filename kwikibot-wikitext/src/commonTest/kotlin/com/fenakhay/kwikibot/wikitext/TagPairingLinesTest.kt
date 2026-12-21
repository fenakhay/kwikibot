package com.fenakhay.kwikibot.wikitext

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * What a line does to the elements open on it, by what stands on the line: a figure, a rule, an extension
 * tag, a list item, a table, or nothing a reader sees.
 */
class TagPairingLinesTest {

    private fun parse(text: String): Markup = Wikitext.parse(text).also { it.serialize() shouldBe text }

    /** Whether the first tag named [name] in [text] was paired with a closer. */
    private fun paired(text: String, name: String = "span"): Boolean =
        parse(text).tags(name).first().contents != null

    @Test
    fun `a file shown as a figure ends the paragraph and a file shown inline does not`() {
        paired("<span>a\n[[File:x.png|thumb]] c</span>") shouldBe false
        paired("<span>a\n[[File:x.png|{{b}}|thumb]] c</span>") shouldBe false
        paired("<span>a\n[[File:x.png|[[z]]|frame]] c</span>") shouldBe false
        paired("<span>a\n[[File:x.png|<nowiki>|</nowiki>|left]] c</span>") shouldBe false
        paired("<span>a\n[[File:x.png|{{b}}|x]] c</span>") shouldBe true
        paired("<span>a\n[[x|thumb]] c</span>") shouldBe true
    }

    @Test
    fun `a file given a thumbnail of its own is a figure`() {
        paired("<span>a\n[[File:x.png|thumb=y.png]] c</span>") shouldBe false
        paired("<span>a\n[[File:x.png|thumbnail=y.png]] c</span>") shouldBe false
        paired("<span>a\n[[File:x.png|thumbs=y.png]] c</span>") shouldBe true
    }

    @Test
    fun `a rule written as a tag ends the paragraph and a line break does not`() {
        paired("<span>a\nb<hr>c</span>") shouldBe false
        paired("<span>a\nb<br>c</span>") shouldBe true
        paired("<span>a\nb</br>c</span>") shouldBe true
    }

    @Test
    fun `a transclusion tag that closes itself opens nothing to close`() {
        val code = parse("<span>a<noinclude/>b</span>c</noinclude>")

        code.tags("span").single().contents?.serialize() shouldBe "a<noinclude/>b"
        code.tags("noinclude").single().selfClosing shouldBe true
    }

    @Test
    fun `a formatting tag closed around another still open ends that one too`() {
        val code = parse("<b>a<i>x</b>y</i>")

        code.tags("b").single().contents?.serialize() shouldBe "a<i>x"
        code.tags("i").single().implicitClose shouldBe true
    }

    @Test
    fun `a list item written as a tag that closes itself ends the item before it`() {
        paired("* <span>a<li/>b</span>") shouldBe false
        paired("<ul><li><span>a<li/>b</span></ul>") shouldBe false
    }

    @Test
    fun `a link tag on a line of its own leaves the paragraph around it open`() {
        paired("<span>a\n<link rel=x/>\nb</span>") shouldBe true
        parse("a\n<link rel=x/>\nb").tags("link").single().selfClosing shouldBe true
    }

    @Test
    fun `a link tag MediaWiki keeps makes a line of its own no paragraph as a style sheet does`() {
        paired(" <span>a\n<templatestyles src=x/>\n b</span>") shouldBe true
        paired(" <span>a\n<link itemprop=x href=y>\n b</span>") shouldBe true
        paired(" <span>a\n<LINK ItemProp=x HREF=y/> <link itemprop=z href=w />\n b</span>") shouldBe true
    }

    @Test
    fun `a link tag MediaWiki writes as text or with text beside it ends a preformatted block`() {
        paired(" <span>a\n<link href=y>\n b</span>") shouldBe false
        paired(" <span>a\n<link itemprop=x>\n b</span>") shouldBe false
        paired(" <span>a\n</link>\n b</span>") shouldBe false
        paired(" <span>a\n<link itemprop=x href=y> c\n b</span>") shouldBe false
        paired(" <span>a\n<br>\n b</span>") shouldBe false
    }

    @Test
    fun `a style sheet with text beside it on its line is text`() {
        paired(" <span>a\n<templatestyles src=x/> c\n b</span>") shouldBe false
        paired(" <span>a\n<templatestyles src=x/> c [[d]] e\n b</span>") shouldBe false
        paired(" <span>a\n<templatestyles src=x/> \t\n b</span>") shouldBe true
    }

    @Test
    fun `an extension tag that renders a block ends the paragraph however its name ends`() {
        paired("<span>a\n<references/>\nb</span>") shouldBe false
        paired("<span>a\n<references />\nb</span>") shouldBe false
        paired("<span>a\n<references\n/>\nb</span>") shouldBe false
        paired("<span>a\n<gallery>x</gallery>\nb</span>") shouldBe false
        paired("<span>a\n<gallery mode=x>x</gallery>\nb</span>") shouldBe false
        paired("<span>a\n<pre>x</pre>\nb</span>") shouldBe false
    }

    @Test
    fun `an extension tag that renders inline or a style sheet leaves the paragraph open`() {
        paired("<span>a\n<math>x</math>\nb</span>") shouldBe true
        paired("<span>a\n<templatestyles src=x/>\nb</span>") shouldBe true
    }

    @Test
    fun `a line holding only an extension tag that renders nothing is a blank line`() {
        paired("<span>a\n<indicator name=x>x</indicator>\nb</span>") shouldBe false
        paired("<span>a\n<indicator name=x>x</indicator> c\nb</span>") shouldBe true
    }

    @Test
    fun `a line of nothing but what PHP trims is a blank line`() {
        for (blank in listOf("", " \t ", "\r", "\u000B", "\u0000")) {
            paired("<span>a\n$blank\nb</span>") shouldBe false
        }
        paired("<span>a\r\n\r\nb</span>") shouldBe false
        paired("<span>a\n\u000C\nb</span>") shouldBe true
        paired("<span>a\n \nb</span>") shouldBe true
    }

    @Test
    fun `tables nested deeper than a few still pair the tags in their cells`() {
        val depth = 12
        val code = parse("{|\n|\n".repeat(depth) + "<b>x</b>\n<span>y\n" + "|}\n".repeat(depth) + "z</span>")

        code.tags("b").single().contents?.serialize() shouldBe "x"
        code.tags("span").single().contents shouldBe null
    }

    @Test
    fun `a span opened in a list item ends with the item`() {
        paired("#<span>a\n#b</span>") shouldBe false
        paired("*<span>a\n*b</span>") shouldBe false
        paired(";<span>a\n;b</span>") shouldBe false
        paired(":<span>a\n:b</span>") shouldBe false
        paired("*<span>a\nb</span>") shouldBe false
        paired("*<span>a</span>\n*b") shouldBe true
    }

    @Test
    fun `a term ends where a deeper description starts under it`() {
        paired(";<span>a\n::b</span>") shouldBe false
        paired(";a\n::<span>b\n:c</span>") shouldBe false
        paired(";a\n::<span>b</span>\n:c") shouldBe true
    }

    @Test
    fun `a list inside a term's goes on while the line after shares its markers`() {
        paired(";*<span>a\n:*#b</span>") shouldBe false
        paired(";*<span>a\n:*b</span>") shouldBe false
        paired(";*<span>a</span>\n:*#b") shouldBe true
    }

    @Test
    fun `list markers nested deeper than a few are still followed`() {
        val markers = "*".repeat(9)

        paired("$markers<span>a\n${markers}b</span>") shouldBe false
        paired("$markers<span>a\n$markers*b</span>") shouldBe false
        paired("$markers<span>a</span>\n${markers}b") shouldBe true
    }
}

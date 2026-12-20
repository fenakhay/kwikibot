package com.fenakhay.kwikibot.bot.fix

import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceInfo
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.TextNode
import com.fenakhay.kwikibot.wikitext.node.WikiLink
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UnlinkerTest {

    private val unlinker = Unlinker()
    private val target = Title.Local(Namespace.MAIN, "volcano")

    @Test
    fun `a link built with empty text shows its target so that is what it becomes`() {
        val built =
            Markup(listOf(TextNode("A "), WikiLink(Markup.of("volcano"), Markup(emptyList())), TextNode(".")))

        unlinker.unlink(built, target).serialize() shouldBe "A volcano."
    }

    @Test
    fun `an unexpanded pipe trick is not a link so it is left as written`() {
        unlinker.unlink("A [[volcano|]].", target) shouldBe "A [[volcano|]]."
    }

    @Test
    fun `a link to a section of the page it is on is not a link to the target`() {
        unlinker.unlink("See [[#English]].", target) shouldBe "See [[#English]]."
    }

    @Test
    fun `only links into the target's namespace are unlinked`() {
        val file = Title.Local(Namespace.FILE, "Volcano.jpg")
        val page =
            "[[Volcano.jpg]] [[File:Volcano.jpg|a file]] [[:File:Volcano.jpg]] [[Image:Volcano.jpg|old]]"

        unlinker.unlink(page, file) shouldBe "[[Volcano.jpg]] a file File:Volcano.jpg old"
        unlinker.unlink("[[File:volcano]] [[Template:Volcano]] [[volcano]]", target) shouldBe
            "[[File:volcano]] [[Template:Volcano]] volcano"
    }

    @Test
    fun `a plain link becomes the word it was showing`() {
        unlinker.unlink("A [[volcano]] erupts.", target) shouldBe "A volcano erupts."
    }

    @Test
    fun `a piped link keeps the text a reader saw`() {
        unlinker.unlink("Two [[volcano|volcanoes]] erupt.", target) shouldBe "Two volcanoes erupt."
    }

    @Test
    fun `a link with a section anchor is still a link to the page`() {
        unlinker.unlink("See [[volcano#English]].", target) shouldBe "See volcano#English."
    }

    @Test
    fun `underscores and spaces name the same page`() {
        val two = Title.Local(Namespace.MAIN, "shield volcano")

        unlinker.unlink("A [[shield_volcano]].", two) shouldBe "A shield_volcano."
    }

    @Test
    fun `the first letter is case-insensitive where the wiki capitalises it`() {
        unlinker.unlink("A [[Volcano]].", target) shouldBe "A Volcano."
    }

    @Test
    fun `on a wiki that does not capitalise case matters`() {
        val wiktionary = Unlinker(capitalLinks = false)

        wiktionary.unlink("A [[Volcano]].", target) shouldBe "A [[Volcano]]."
        wiktionary.unlink("A [[volcano]].", target) shouldBe "A volcano."
    }

    @Test
    fun `the rest of the title is case-sensitive everywhere`() {
        unlinker.unlink("A [[VOLCANO]].", target) shouldBe "A [[VOLCANO]]."
    }

    @Test
    fun `a link to another page is left alone`() {
        val before = "A [[mountain]] and a [[volcano]]."

        unlinker.unlink(before, target) shouldBe "A [[mountain]] and a volcano."
    }

    @Test
    fun `a link inside a file caption is unlinked without touching the caption`() {
        val before = "[[File:V.jpg|thumb|A [[volcano]] at dawn]]"

        unlinker.unlink(before, target) shouldBe "[[File:V.jpg|thumb|A volcano at dawn]]"
    }

    @Test
    fun `a page with no link to the target is reported as such so no edit is made`() {
        val code = Wikitext.parse("A [[mountain]].")

        unlinker.linksTo(code, target) shouldBe false
        unlinker.linksTo(Wikitext.parse("A [[volcano]]."), target) shouldBe true
    }

    @Test
    fun `text outside links is untouched byte for byte`() {
        val before = "== English ==\n\n{{col|en|[[volcano]]}}\n\nA [[volcano]].\n"

        unlinker.unlink(before, target) shouldBe "== English ==\n\n{{col|en|volcano}}\n\nA volcano.\n"
    }

    @Test
    fun `whether wikitext links to the target can be asked of the text itself`() {
        unlinker.linksTo("A [[mountain]].", target) shouldBe false
        unlinker.linksTo("A [[volcano|vent]].", target) shouldBe true
    }

    @Test
    fun `a link is read with the namespace names of the wiki it is on`() {
        val french =
            NamespaceMap(
                NamespaceMap.CANONICAL.all.map {
                    if (it.id == Namespace.FILE) NamespaceInfo(Namespace.FILE, "File", "Fichier") else it
                }
            )
        val image = Title.Local(Namespace.FILE, "Volcan.jpg")

        Unlinker(capitalLinks = true, namespaces = french)
            .unlink("Voir [[:Fichier:Volcan.jpg|le volcan]].", image) shouldBe "Voir le volcan."
        Unlinker().unlink("Voir [[:Fichier:Volcan.jpg|le volcan]].", image) shouldBe
            "Voir [[:Fichier:Volcan.jpg|le volcan]]."
    }
}

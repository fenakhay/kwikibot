package com.fenakhay.kwikibot.wikitext.internal

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.node.HtmlEntity
import com.fenakhay.kwikibot.wikitext.node.TextNode
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.test.Test

class NodeSlotsTest {

    @Test
    fun `text and a comment and an entity have no place for wikitext`() {
        for (leaf in listOf(TextNode("a"), Comment("a"), HtmlEntity("amp"))) {
            leaf.slots shouldBe 0
            leaf.slot(0).shouldBeNull()
            leaf.slot(1).shouldBeNull()
            leaf.children() shouldBe emptyList()
        }
    }

    @Test
    fun `a heading has its title in its one place and nothing after it`() {
        val title = Markup.of("a")
        val heading = Heading(title, 2)

        heading.slots shouldBe 1
        heading.slot(0) shouldBeSameInstanceAs title
        heading.slot(1).shouldBeNull()
    }
}

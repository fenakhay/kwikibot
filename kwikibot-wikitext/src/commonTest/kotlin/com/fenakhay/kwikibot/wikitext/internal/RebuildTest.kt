package com.fenakhay.kwikibot.wikitext.internal

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Argument
import com.fenakhay.kwikibot.wikitext.node.Attribute
import com.fenakhay.kwikibot.wikitext.node.ExternalLink
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Parameter
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.node.TextNode
import com.fenakhay.kwikibot.wikitext.node.WikiLink
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.test.Test

class RebuildTest {

    private val first = Markup.of("a")
    private val second = Markup.of("b")
    private val other = Markup.of("c")

    /** No wikitext for any of [places] places. */
    private fun none(places: Int): Array<Markup?> = Array(places) { null }

    /**
     * Upper-cases text, asking about every node and every slot and answering with what a rebuild starts with.
     */
    private class UpperCase : Rebuild(settles = true, chooses = true) {
        override fun rebuilt(original: Node, node: Node): Node =
            if (node is TextNode) TextNode(node.text.uppercase()) else node
    }

    @Test
    fun `a rebuild that settles no node and leaves out no slot of its own rebuilds everything`() {
        val code = Wikitext.parse("{{a|k=[[b|c]]}} d <i title=\"e\">f</i>")
        var deep = Markup.of("x")
        repeat(2 * LEVELS_ON_STACK) { deep = Markup(listOf(WikiLink(first, deep))) }

        UpperCase().rebuild(code).serialize() shouldBe "{{A|K=[[B|C]]}} D <i TITLE=\"E\">F</i>"
        UpperCase().rebuild(deep).serialize() shouldBe
            "[[A|".repeat(2 * LEVELS_ON_STACK) + "X" + "]]".repeat(2 * LEVELS_ON_STACK)
    }

    @Test
    fun `a node is given the wikitext for each of its places`() {
        val template = Template(first, listOf(Parameter.named("k", "v")))

        template.withSlots(arrayOf(second, other, first)) shouldBe
            Template(second, listOf(Parameter(other, first, showKey = true)))
        Argument(first).withSlots(arrayOf(second, other)) shouldBe Argument(second, other)
        WikiLink(first).withSlots(arrayOf(second, other)) shouldBe WikiLink(second, other)
        ExternalLink(first).withSlots(arrayOf(second, other)) shouldBe ExternalLink(second, other)
        Heading(first, 2).withSlots(arrayOf(second)) shouldBe Heading(second, 2)
        Tag("i", attributes = listOf(Attribute(first))).withSlots(arrayOf(first, second, other)) shouldBe
            Tag("i", first, listOf(Attribute(second, other)))
    }

    @Test
    fun `a node given nothing for a place it cannot leave empty keeps what it had there`() {
        val template = Template(first, listOf(Parameter.named("k", "v")))

        template.withSlots(none(3)) shouldBe template
        Argument(first, second).withSlots(none(2)) shouldBe Argument(first)
        WikiLink(first, second).withSlots(none(2)) shouldBe WikiLink(first)
        ExternalLink(first, second).withSlots(none(2)) shouldBe ExternalLink(first)
        Heading(first, 2).withSlots(none(1)) shouldBe Heading(first, 2)
        Tag("i", second, listOf(Attribute(first, second))).withSlots(none(3)) shouldBe
            Tag("i", attributes = listOf(Attribute(first)))
    }

    @Test
    fun `a parameter or an attribute given the wikitext it has is kept as it is`() {
        val parameter = Parameter(first, second, showKey = true)
        val attribute = Attribute(first, second)
        val template = Template(first, listOf(parameter))
        val tag = Tag("i", attributes = listOf(attribute))

        (template.withSlots(arrayOf(first, first, second)) as Template)
            .parameters
            .single() shouldBeSameInstanceAs parameter
        (template.withSlots(arrayOf(first, first, other)) as Template).parameters.single() shouldBe
            Parameter(first, other, showKey = true)
        (tag.withSlots(arrayOf(null, first, second)) as Tag).attributes.single() shouldBeSameInstanceAs
            attribute
        (tag.withSlots(arrayOf(null, first, other)) as Tag).attributes.single() shouldBe
            Attribute(first, other)
        (tag.withSlots(arrayOf(null, other, second)) as Tag).attributes.single() shouldBe
            Attribute(other, second)
    }

    @Test
    fun `a node with no place for wikitext is itself whatever it is given`() {
        val text = TextNode("a")

        text.withSlots(emptyArray()) shouldBeSameInstanceAs text
    }
}

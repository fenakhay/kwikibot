package com.fenakhay.kwikibot.wikitext.internal

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.node.Argument
import com.fenakhay.kwikibot.wikitext.node.Attribute
import com.fenakhay.kwikibot.wikitext.node.Comment
import com.fenakhay.kwikibot.wikitext.node.ExternalLink
import com.fenakhay.kwikibot.wikitext.node.Heading
import com.fenakhay.kwikibot.wikitext.node.HtmlEntity
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Parameter
import com.fenakhay.kwikibot.wikitext.node.Tag
import com.fenakhay.kwikibot.wikitext.node.Template
import com.fenakhay.kwikibot.wikitext.node.TextNode
import com.fenakhay.kwikibot.wikitext.node.WikiLink
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class TreeComparisonTest {

    private fun text(value: String): Markup = Markup.of(value)

    private fun same(first: Node, second: Node): Boolean = Markup(listOf(first)) == Markup(listOf(second))

    private val attribute = Attribute(text("id"), text("a"), quote = "\"")

    private val tag = Tag("div", contents = text("x"), attributes = listOf(attribute))

    private val template = Template(text("t"), listOf(Parameter.named("k", "v")))

    private val bracketed = ExternalLink(text("http://e.org"), text("label"))

    /** One of each node, with the same node changed in exactly one field. */
    private val changed: List<Pair<Node, Node>> =
        listOf(
            TextNode("a") to TextNode("b"),
            Comment("a") to Comment("b"),
            Comment("a") to Comment("a", closed = false),
            HtmlEntity("amp") to HtmlEntity("lt"),
            HtmlEntity("65", numeric = true) to HtmlEntity("65", numeric = true, hexChar = "x"),
            template to template.copy(name = text("u")),
            template to template.copy(parameters = emptyList()),
            template to template.copy(parameters = listOf(Parameter(text("k"), text("v"), showKey = false))),
            template to template.copy(parameters = listOf(Parameter.named("j", "v"))),
            template to template.copy(parameters = listOf(Parameter.named("k", "w"))),
            WikiLink(text("a"), text("b")) to WikiLink(text("c"), text("b")),
            WikiLink(text("a"), text("b")) to WikiLink(text("a"), text("c")),
            WikiLink(text("a"), text("b")) to WikiLink(text("a")),
            WikiLink(text("a")) to WikiLink(text("a"), text("b")),
            Argument(text("a"), text("b")) to Argument(text("c"), text("b")),
            Argument(text("a"), text("b")) to Argument(text("a"), text("c")),
            Argument(text("a"), text("b")) to Argument(text("a")),
            bracketed to bracketed.copy(brackets = false),
            bracketed to bracketed.copy(separator = "  "),
            bracketed to bracketed.copy(url = text("http://f.org")),
            bracketed to bracketed.copy(title = text("other")),
            bracketed to bracketed.copy(title = null),
            Heading(text("a"), 2) to Heading(text("a"), 3),
            Heading(text("a"), 2) to Heading(text("b"), 2),
            tag to tag.copy(name = "span"),
            tag to tag.copy(selfClosing = true),
            tag to tag.copy(wikiMarkup = "*"),
            tag to tag.copy(padding = " "),
            tag to tag.copy(implicitClose = true),
            tag to tag.copy(closing = "</DIV>"),
            tag to tag.copy(verbatim = true),
            tag to tag.copy(contents = text("y")),
            tag to tag.copy(contents = null),
            tag to tag.copy(attributes = emptyList()),
            tag to tag.copy(attributes = listOf(attribute.copy(quote = "'"))),
            tag to tag.copy(attributes = listOf(attribute.copy(padFirst = "  "))),
            tag to tag.copy(attributes = listOf(attribute.copy(padBeforeEq = " "))),
            tag to tag.copy(attributes = listOf(attribute.copy(padAfterEq = " "))),
            tag to tag.copy(attributes = listOf(attribute.copy(name = text("class")))),
            tag to tag.copy(attributes = listOf(attribute.copy(value = text("b")))),
            tag to tag.copy(attributes = listOf(attribute.copy(value = null))),
        )

    @Test
    fun `two trees that differ in one field of one node are not equal`() {
        for ([first, second] in changed) {
            withClue("${first.serialize()} and ${second.serialize()}") {
                same(first, second) shouldBe false
                same(second, first) shouldBe false
            }
        }
    }

    @Test
    fun `a node is not equal to a node of another kind`() {
        val kinds = changed.map { it.first }.distinctBy { it::class }

        for (first in kinds) {
            for (second in kinds) {
                withClue("${first.serialize()} and ${second.serialize()}") {
                    same(first, second) shouldBe (first::class == second::class)
                }
            }
        }
    }

    @Test
    fun `two trees built apart from the same parts are equal`() {
        val built = {
            listOf(
                TextNode("a"),
                Comment("a"),
                HtmlEntity("amp"),
                Template(text("t"), listOf(Parameter.named("k", "v"), Parameter.positional(1, "p"))),
                WikiLink(text("a"), text("b")),
                WikiLink(text("a")),
                Argument(text("a"), text("b")),
                Argument(text("a")),
                ExternalLink(text("http://e.org"), text("label")),
                ExternalLink(text("http://e.org"), brackets = false),
                Heading(text("a"), 2),
                Tag("div", contents = text("x"), attributes = listOf(attribute.copy(), Attribute(text("b")))),
                Tag("br", selfClosing = true),
            )
        }

        (Markup(built()) == Markup(built())) shouldBe true
    }

    @Test
    fun `tags and templates sharing an attribute or a parameter are compared by the rest`() {
        val parameter = Parameter.named("k", "v")

        same(Tag("div", attributes = listOf(attribute)), Tag("div", attributes = listOf(attribute))) shouldBe
            true
        same(Tag("div", attributes = listOf(attribute)), Tag("p", attributes = listOf(attribute))) shouldBe
            false
        same(Template(text("t"), listOf(parameter)), Template(text("t"), listOf(parameter))) shouldBe true
    }

    @Test
    fun `nested wikitext whose hashes are known is told apart by them and compared when they agree`() {
        val first = text("a")
        val second = text("b")
        val third = text("a")
        for (hashed in listOf(first, second, third)) {
            val _ = hashed.hashCode()
        }

        same(WikiLink(first), WikiLink(second)) shouldBe false
        same(WikiLink(first), WikiLink(third)) shouldBe true
        same(WikiLink(first), WikiLink(text("a"))) shouldBe true
        same(WikiLink(text("a")), WikiLink(first)) shouldBe true
    }

    @Test
    fun `whole trees whose hashes are known and differ are not equal`() {
        val first = Markup(listOf(TextNode("a")))
        val second = Markup(listOf(TextNode("b")))
        val third = Markup(listOf(TextNode("a")))
        for (hashed in listOf(first, second, third)) {
            val _ = hashed.hashCode()
        }

        (first == second) shouldBe false
        (first == third) shouldBe true
    }

    @Test
    fun `trees of different lengths are not equal`() {
        (Markup(listOf(TextNode("a"))) == Markup(listOf(TextNode("a"), TextNode("b")))) shouldBe false
    }
}

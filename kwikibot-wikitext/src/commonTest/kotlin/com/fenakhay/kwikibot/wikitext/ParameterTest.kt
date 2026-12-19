package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.node.Parameter
import com.fenakhay.kwikibot.wikitext.node.Template
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ParameterTest {

    @Test
    fun `a positional parameter is the one the parser reads from a value alone`() {
        val built = Parameter.positional(1, "en")

        built shouldBe Parameter(Markup.of("1"), Markup.of("en"), showKey = false)
        built.key shouldBe "1"
        built.rawKey.shouldBeNull()
        built.serialize() shouldBe "en"
    }

    @Test
    fun `a named parameter is written with its name`() {
        val built = Parameter.named("title", "Terms")

        built shouldBe Parameter(Markup.of("title"), Markup.of("Terms"), showKey = true)
        built.key shouldBe "title"
        built.rawKey shouldBe "title"
        built.serialize() shouldBe "title=Terms"
    }

    @Test
    fun `markup is kept as given`() {
        val value = Wikitext.parse("[[vog]] {{l|en|x}}")
        val name = Wikitext.parse(" lang ")

        Parameter.positional(2, value) shouldBe Parameter(Markup.of("2"), value, showKey = false)
        Parameter.named(name, value) shouldBe Parameter(name, value, showKey = true)
        Parameter.named(name, value).key shouldBe "lang"
    }

    @Test
    fun `a template built from them reads back the same`() {
        val template =
            Template(
                Markup.of("col"),
                listOf(
                    Parameter.positional(1, "en"),
                    Parameter.positional(2, "vog"),
                    Parameter.named("sc", "Latn"),
                ),
            )

        template.serialize() shouldBe "{{col|en|vog|sc=Latn}}"
        Wikitext.parse(template.serialize()).templates().single() shouldBe template
    }

    @Test
    fun `positions are numbered from one`() {
        assertFailsWith<IllegalArgumentException> { Parameter.positional(0, "x") }
        assertFailsWith<IllegalArgumentException> { Parameter.positional(-1, Markup.of("x")) }
    }

    @Test
    fun `a value that would not stay one parameter once it is in the template is refused`() {
        val template = Template(Markup.of("t"))
        val reason = "would not stay one parameter of the template it is put into"

        assertFailsWith<IllegalArgumentException> { template.withParameter("1", "a -{ b") }
            .message
            .orEmpty() shouldContain reason
        assertFailsWith<IllegalArgumentException> { template.withParameter("1", "==a|b==") }
            .message
            .orEmpty() shouldContain reason
        template.withParameter("1", "x\n==a|b==\n").serialize() shouldBe "{{t|x\n==a|b==\n}}"
    }
}

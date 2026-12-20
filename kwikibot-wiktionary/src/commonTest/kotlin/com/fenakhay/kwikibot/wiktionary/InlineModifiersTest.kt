package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.random.Random
import kotlin.test.Test

/** Inline modifiers read as Wiktionary:Inline modifiers describes them, and written back as they were. */
class InlineModifiersTest {

    @Test
    fun `a term and its modifiers are read as Wiktionary reads them`() {
        val term = InlineModifiers.parseTerm("Изабе́лла<tr:Izabɛ́lla><t:Isabelle>")
        term.termText shouldBe "Изабе́лла"
        term["tr"] shouldBe "Izabɛ́lla"
        term.gloss shouldBe "Isabelle"
        term.modifiers.map { it.prefix } shouldBe listOf("tr", "t")
        term.modifiers.last().range shouldBe 23..34
        term.problems shouldBe emptyList()
        term.serialize() shouldBe "Изабе́лла<tr:Izabɛ́lla><t:Isabelle>"
    }

    @Test
    fun `each comma separated term takes its own modifiers`() {
        val value =
            InlineModifiers.parse(
                "mit freundlichen Grüßen<t:with friendly greetings>," +
                    "mit freundlichem Gruß<t:with friendly greeting>",
                Split.COMMA,
            )
        value.items.map { it.termText } shouldBe listOf("mit freundlichen Grüßen", "mit freundlichem Gruß")
        value.items.map { it.gloss } shouldBe listOf("with friendly greetings", "with friendly greeting")
    }

    @Test
    fun `a comma followed by a space or escaped or inside a link or a template is no separator`() {
        InlineModifiers.parse("Strasbourg, France<t:x>", Split.COMMA).size shouldBe 1
        InlineModifiers.parse("a\\,b<t:x>,c", Split.COMMA).items.map { it.termText } shouldBe
            listOf("a\\,b", "c")
        InlineModifiers.parse("[[a,b]]<t:x>,c", Split.COMMA).items.map { it.termText } shouldBe
            listOf("[[a,b]]", "c")
        InlineModifiers.parse("{{m|x|a,b}}<q:y>,c", Split.COMMA).size shouldBe 2
        InlineModifiers.parse("a<q:x,y>,b", Split.COMMA)[0]["q"] shouldBe "x,y"
        InlineModifiers.parse("a//b<t:c//d>", Split.on("//")).items.map { it.termText } shouldBe
            listOf("a", "b")
    }

    @Test
    fun `labels and references are read with their own lists and sub-modifiers`() {
        InlineModifiers.parseTerm("foo<l:UK,Australia><ll:rare>").labels shouldBe listOf("UK", "Australia")
        InlineModifiers.parseTerm("foo<l:regional,older <<non-rhotic,and,non-hoarse-horse>> speakers>")
            .labels shouldBe listOf("regional", "older <<non-rhotic,and,non-hoarse-horse>> speakers")
        InlineModifiers.parseTerm("ˈben.do<ref:{{R:it:DiPI|bendo}}<<name:bendo>> !!! {{R:it:Olivetti}}>")
            .references shouldBe
            listOf(
                Reference("{{R:it:DiPI|bendo}}", "bendo", null),
                Reference("{{R:it:Olivetti}}", null, null),
            )
        InlineModifiers.parseTerm("x<ref:{{R:a}}<<name:a>><<group:pron>>><ref:<<name:a>>>")
            .references shouldBe listOf(Reference("{{R:a}}", "a", "pron"), Reference("", "a", null))
        val modifier = InlineModifiers.parseTerm("x<ref:{{R:a}}<<name:a>>>").modifiers.single()
        modifier.sub("name") shouldBe "a"
        modifier.main shouldBe "{{R:a}}"
        InlineModifiers.parseTerm("x<g:m , f><q:a><q:b>").genders shouldBe listOf("m", "f")
        InlineModifiers.parseTerm("x<g:m , f><q:a><q:b>").qualifiers shouldBe listOf("a", "b")
    }

    @Test
    fun `a modifier's value is read as a term with modifiers of its own`() {
        val audio = InlineModifiers.parseTerm("ˈka.sa<audio:Es-casa.ogg<a:Madrid>>").modifiers.single()
        audio.nested?.termText shouldBe "Es-casa.ogg"
        audio.nested?.get("a") shouldBe "Madrid"
        audio.sub("a") shouldBe null
        audio.main shouldBe "Es-casa.ogg<a:Madrid>"
    }

    @Test
    fun `a flag has no nested term and a plain value is its own term`() {
        InlineModifiers.parseTerm("x<inh>").modifiers.single().nested shouldBe null
        val plain = InlineModifiers.parseTerm("x<t:a cat>").modifiers.single().nested
        plain?.termText shouldBe "a cat"
        plain?.modifiers shouldBe emptyList()
    }

    @Test
    fun `a tag is part of its term and a value with one at its top is one Wiktionary ignores`() {
        val inside = InlineModifiers.parse("x<q:see <sup>1</sup>>")
        inside.ignoredByWiktionary shouldBe null
        inside[0]["q"] shouldBe "see <sup>1</sup>"

        val top = InlineModifiers.parse("foo<sup>6</sup><t:x>")
        top[0].termText shouldBe "foo<sup>6</sup>"
        top[0]["t"] shouldBe "x"
        top.ignoredByWiktionary.orEmpty() shouldContain "<sup>"

        val htmlLike = InlineModifiers.parse("x<foo bar><t:y>")
        htmlLike.ignoredByWiktionary.orEmpty() shouldContain "<foo bar> looks like HTML"
        htmlLike[0]["t"] shouldBe "y"
        htmlLike.serialize() shouldBe "x<foo bar><t:y>"
    }

    @Test
    fun `flags and empty values and mistakes are read in place`() {
        val flags = InlineModifiers.parseTerm("foo<inh><bor>")
        flags.modifiers.map { it.prefix to it.isFlag } shouldBe listOf("inh" to true, "bor" to true)
        flags["inh"] shouldBe ""
        InlineModifiers.parseTerm("foo<t:>")["t"] shouldBe ""

        val unclosed = InlineModifiers.parseTerm("foo<t:bar")
        unclosed.termText shouldBe "foo<t:bar"
        unclosed.problems.single().severity shouldBe Severity.WARNING
        unclosed.serialize() shouldBe "foo<t:bar"

        InlineModifiers.parseTerm("foo<t:a> x<tr:b>").problems.single().message shouldBe
            "Extraneous text ' x' after modifier"
        InlineModifiers.parseTerm("foo<t:a> ").problems shouldBe emptyList()
        InlineModifiers.parseTerm("period<id:chemistry><!--[[d:Q101843]]-->").problems shouldBe emptyList()
        InlineModifiers.parseTerm("<").problems shouldBe emptyList()
        InlineModifiers.parseTerm("a < b").problems shouldBe emptyList()
        InlineModifiers.parse("''n''-body problem<q:x>").ignoredByWiktionary shouldBe null
        InlineModifiers.parse("a<ref>b</ref><t:c>").ignoredByWiktionary shouldBe null
        InlineModifiers.parseTerm("foo<:x>").problems.single().message shouldBe "Modifier <:x> lacks a prefix"
    }

    @Test
    fun `a term is edited and written back with everything else as it was`() {
        val term = ModifiedTerm.of("cat", "t" to "feline")
        term.serialize() shouldBe "cat<t:feline>"
        val edited = term.with("t", "x").plus("q", "rare")
        edited.serialize() shouldBe "cat<t:x><q:rare>"
        edited.without("t").withTerm("dog").serialize() shouldBe "dog<q:rare>"
        term.with("q", "a > b").serialize() shouldBe "cat<t:feline><q:a &gt; b>"
        term.with("q", "x <b>y</b>").serialize() shouldBe "cat<t:feline><q:x <b>y</b>>"
        term.withTerm("a<b").serialize() shouldBe "a&lt;b<t:feline>"
        InlineModifier.of("inh", null).serialize() shouldBe "<inh>"

        val value = InlineModifiers.parse("a<t:x>, b,c", Split.COMMA)
        value.with(1, ModifiedTerm.of("c,d")).serialize() shouldBe "a<t:x>, b,c\\,d"
        value.plus(ModifiedTerm.of("e")).serialize() shouldBe "a<t:x>, b,c,e"
    }

    @Test
    fun `a value given as markup is one term unless a split is given`() {
        val markup = Wikitext.parse("a<t:x>,b")
        InlineModifiers.parse(markup).items.map { it.termText } shouldBe listOf("a")
        InlineModifiers.parse(markup, Split.COMMA).items.map { it.termText } shouldBe listOf("a", "b")
    }

    @Test
    fun `a template in single angle brackets in a modifier's value is no sub-modifier`() {
        val reference = InlineModifiers.parseTerm("x<ref:a<{{R:x}}>>").modifiers.single()
        reference.subModifiers shouldBe emptyList()
        reference.main shouldBe "a<{{R:x}}>"
    }

    @Test
    fun `a term put in a list of terms keeps its templates whole and its own commas escaped`() {
        InlineModifiers.parse("a,b", Split.COMMA)
            .with(0, ModifiedTerm.of("{{m|en|x,y}}z,w"))
            .serialize() shouldBe "{{m|en|x,y}}z\\,w,b"
    }

    @Test
    fun `any value writes back as it was read`() {
        val random = Random(42)
        val pieces =
            listOf("<", ">", "[", "]", ",", ", ", ":", "\\,", "{{m|a|b}}", "[[c|d]]", "<sup>", "x", "<t:")
        repeat(FUZZ_RUNS) {
            val text = buildString {
                repeat(random.nextInt(1, 12)) { append(pieces[random.nextInt(pieces.size)]) }
            }
            InlineModifiers.parse(text).serialize() shouldBe text
            InlineModifiers.parse(text, Split.COMMA).serialize() shouldBe text
        }
    }

    private companion object {
        const val FUZZ_RUNS = 2000
    }
}

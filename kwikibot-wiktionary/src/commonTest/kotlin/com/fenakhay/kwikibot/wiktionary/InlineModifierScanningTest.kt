package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Brackets, prefixes and delimiters at the edges of what Wiktionary reads as a modifier. */
class InlineModifierScanningTest {

    @Test
    fun `a prefix takes letters of either case digits and the marks Wiktionary allows`() {
        InlineModifiers.parseTerm("x<Ab1:y><a+b_c-d:z>").modifiers.map { it.prefix } shouldBe
            listOf("Ab1", "a+b_c-d")
        val odd = InlineModifiers.parse("x<t~:y>")
        odd[0].modifiers shouldBe emptyList()
        odd[0].problems shouldBe emptyList()
        odd.ignoredByWiktionary.orEmpty() shouldContain "<t~:y> looks like HTML"
        InlineModifiers.parse("x<a_b-c d><t:y>").ignoredByWiktionary.orEmpty() shouldContain "<a_b-c d>"
        InlineModifiers.parse("x<a{{b}}><t:y>").ignoredByWiktionary.orEmpty() shouldContain "<a{{b}}>"
    }

    @Test
    fun `square brackets and stray closing brackets are part of the term`() {
        val bracketed = InlineModifiers.parse("x [note]<t:y>")
        bracketed[0].termText shouldBe "x [note]"
        bracketed[0]["t"] shouldBe "y"
        bracketed.ignoredByWiktionary shouldBe null
        InlineModifiers.parseTerm("a>b<t:c>").termText shouldBe "a>b"
        InlineModifiers.parseTerm("[a>b]<t:c>").termText shouldBe "[a>b]"
        InlineModifiers.parseTerm("x<t:a>[b]").problems.single().message shouldBe
            "Extraneous text '[b]' after modifier"
    }

    @Test
    fun `a delimiter of several characters is matched whole and an empty one is refused`() {
        InlineModifiers.parse("a/b/{{x}}//c", Split.on("//")).items.map { it.termText } shouldBe
            listOf("a/b/{{x}}", "c")
        InlineModifiers.parse("a/", Split.on("//")).size shouldBe 1
        val value = InlineModifiers.parse("a<t:x>//b", Split.on("//"))
        value.plus(ModifiedTerm.of("c")).serialize() shouldBe "a<t:x>//b//c"
        value.split shouldBe Split.On("//")
        assertFailsWith<IllegalArgumentException> { Split.on("") }
    }

    @Test
    fun `a value read as one term cannot take another`() {
        val value = InlineModifiers.parse("a<t:x>")
        assertFailsWith<IllegalArgumentException> { value.plus(ModifiedTerm.of("b")) }
        value.toString() shouldBe "a<t:x>"
        value[0].toString() shouldBe "a<t:x>"
        value[0].modifiers.single().toString() shouldBe "<t:x>"
    }

    @Test
    fun `a value ending in a separator has an empty last term`() {
        val value = InlineModifiers.parse("a<t:x>,", Split.COMMA)
        value.items.map { it.termText } shouldBe listOf("a", "")
        value[1].range.first shouldBe 7
        value[1].range.isEmpty() shouldBe true
        InlineModifiers.parse("").items.single().range.first shouldBe 0
        InlineModifiers.parse("").items.single().range.isEmpty() shouldBe true
    }

    @Test
    fun `a value already parsed as markup is read the same way`() {
        val markup = Wikitext.parse("{{l|en|a}}<q:x>,b")
        InlineModifiers.parse(markup, Split.COMMA).items.map { it.termText } shouldBe
            listOf("{{l|en|a}}", "b")
        InlineModifiers.parseTerm(markup)["q"] shouldBe "x"
    }

    @Test
    fun `a flag has no sub-modifiers and a bad prefix is refused`() {
        val flag = InlineModifier.of("inh", null)
        flag.subModifiers shouldBe emptyList()
        flag.main shouldBe null
        flag.sub("name") shouldBe null
        InlineModifiers.parseTerm("x<ref:{{R:a}}>").modifiers.single().sub("name") shouldBe null
        assertFailsWith<IllegalArgumentException> { InlineModifier.of("", "x") }
        assertFailsWith<IllegalArgumentException> { InlineModifier.of("t:", "x") }
    }

    @Test
    fun `only doubled brackets around a prefix make a sub-modifier`() {
        val modifier = InlineModifiers.parseTerm("x<q:[a] <{{b}}> <<c> d> <<:e>> <<f:g>>>").modifiers.single()
        modifier.subModifiers.map { it.prefix to it.text } shouldBe listOf("f" to "g")
        modifier.main shouldBe "[a] <{{b}}> <<c> d>  "
    }

    @Test
    fun `a value with paired brackets keeps them when a modifier is built from it`() {
        InlineModifier.of("ref", "{{R:a}}<<name:a>>").serialize() shouldBe "<ref:{{R:a}}<<name:a>>>"
        InlineModifier.of("q", "a<b").serialize() shouldBe "<q:a&lt;b>"
        ModifiedTerm.of("a>b").serialize() shouldBe "a&gt;b"
    }

    @Test
    fun `a term put among comma separated ones has only its cutting commas escaped`() {
        val value = InlineModifiers.parse("a,b", Split.COMMA)
        value.with(0, ModifiedTerm.of("c", "q" to "x,y")).serialize() shouldBe "c<q:x,y>,b"
        value.with(1, ModifiedTerm.of("{{m|x|d,e}}")).serialize() shouldBe "a,{{m|x|d,e}}"
        value.with(1, ModifiedTerm.of("f, g")).serialize() shouldBe "a,f, g"
    }

    @Test
    fun `editing a term that has no modifier with a prefix leaves it as it was`() {
        val term = InlineModifiers.parseTerm("x<t:a>")
        term.without("q").serialize() shouldBe "x<t:a>"
        term.has("q") shouldBe false
        term.all("t").single().text shouldBe "a"
        InlineModifiers.parseTerm("x").plus("t", "a").serialize() shouldBe "x<t:a>"
    }
}

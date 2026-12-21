package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Template
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Language prefixes, checks against a spec, and template items with their numbered parameters. */
class InlineModifierToolsTest {

    private fun template(text: String): Template = Wikitext.parse(text).nodes.single() as Template

    @Test
    fun `a language or wiki prefix is read as parse_term_with_lang reads it`() {
        val latin = TermPrefix.of("la:cattus")!!
        latin.languages.map { it.code } shouldBe listOf("la")
        latin.term shouldBe "cattus"
        latin.serialize() shouldBe "la:cattus"
        TermPrefix.of("nan-hbl+hak:毋知")?.languages?.map { it.code } shouldBe listOf("nan-hbl", "hak")
        TermPrefix.of("xx-zzz:foo")?.unknownCodes shouldBe listOf("xx-zzz")
        TermPrefix.of("12:30") shouldBe null
        TermPrefix.of("la: cattus") shouldBe null
        TermPrefix.of("cattus") shouldBe null
        TermPrefix.of("w:Abatemarco") shouldBe
            TermPrefix("w:", emptyList(), emptyList(), "w", null, "Abatemarco")
        TermPrefix.of("w:it:Colle Val d'Elsa")?.wikiCode shouldBe "it"
        TermPrefix.of("lw:ru:Филарет")?.languages?.map { it.code } shouldBe listOf("ru")
    }

    @Test
    fun `a term is checked against the prefixes a spec takes`() {
        val spec = ModifierSpec.LINK
        InlineModifiers.parse("chat<t:cat><tt:x><gloss:y>").check(spec).map { it.message } shouldBe
            listOf(
                "Unrecognized prefix 'tt', should be one of 'alt', 'g', 'gloss', 'id', 'lit', 'ng', 'pos', " +
                    "'sc', 't', 'tr' and 'ts'",
                "Prefix 'gloss' occurs twice",
            )
        InlineModifiers.parse("x<ref:a><ref:b>").check(ModifierSpec.REF) shouldBe emptyList()
        InlineModifiers.parse("x<inh>").check(ModifierSpec.Q).single().message shouldBe
            "Modifier <inh> lacks a prefix, should begin with one of 'q:' and 'qq:'"
        InlineModifiers.parse("x<inh>").check(ModifierSpec.Q.withFlags("inh")) shouldBe emptyList()
        (ModifierSpec.LINK + ModifierSpec.Q).exclude("tr", "ts", "sc").allowed shouldBe
            setOf("alt", "t", "gloss", "g", "pos", "ng", "lit", "id", "q", "qq")
        ModifierSpec.LINK.include("t", "gloss", "pos").allowed shouldBe setOf("t", "gloss", "pos")
    }

    @Test
    fun `labels accents and form-of tags are each a group of their own`() {
        val spec = ModifierSpec.L + ModifierSpec.A + ModifierSpec.INFL
        spec.allowed shouldBe setOf("l", "ll", "a", "aa", "infl")
        InlineModifiers.parse("x<l:rare><aa:RP><infl:pl>").check(spec) shouldBe emptyList()
        InlineModifiers.parse("x<q:rare>").check(spec).single().message shouldBe
            "Unrecognized prefix 'q', should be one of 'a', 'aa', 'infl', 'l' and 'll'"
    }

    @Test
    fun `a parameter named 02 or +2 is no item as MediaWiki reads it`() {
        template("{{syn|en|02=a|+2=b}}").items(2, setOf("t")) shouldBe emptyList()
        template("{{syn|en|02=a|c|+3=b}}").items(2, setOf("t")).map {
            it.key to it.value.serialize()
        } shouldBe listOf("2" to "c")
    }

    @Test
    fun `an item given twice is read from the last as the wiki reads it`() {
        template("{{syn|en|a|2=b}}").items(2, setOf("t")).single().value.serialize() shouldBe "b"
    }

    @Test
    fun `items are read with their numbered parameters`() {
        val items = template("{{syn|en|a|b<q:rare>|t2=x|tr1=y}}").items(2, setOf("t", "tr", "q"))
        items.map { it.key } shouldBe listOf("2", "3")
        items[0].numbered shouldBe mapOf("tr" to "y")
        items[1].effective("t") shouldBe "x"
        items[1].effective("q") shouldBe "rare"
        template("{{syn|en|a<t:z>|t1=w}}").items(2, setOf("t")).single().conflicts shouldBe setOf("t")
    }

    @Test
    fun `numbered parameters move inline and back and anything ambiguous stays`() {
        val inline = template("{{syn|en|a|b<q:rare>|t2=x|tr1=y}}").withModifiersInline(2, setOf("t", "tr"))
        inline.template.serialize() shouldBe "{{syn|en|a<tr:y>|b<q:rare><t:x>}}"
        inline.skipped shouldBe emptyList()

        val conflict = template("{{syn|en|a<t:z>|t1=w}}").withModifiersInline(2, setOf("t"))
        conflict.template.serialize() shouldBe "{{syn|en|a<t:z>|t1=w}}"
        conflict.skipped shouldBe listOf("item 1 has <t:…> already, so t1 stays")

        val several = template("{{col|en|a,b|t1=x}}").withModifiersInline(2, setOf("t"), Split.COMMA)
        several.skipped shouldBe listOf("item 1 has 2 terms, so its numbered parameters stay")

        val numbered = template("{{syn|en|a<t:x>|b<q:p><q:r>}}").withModifiersNumbered(2, setOf("t", "q"))
        numbered.template.serialize() shouldBe "{{syn|en|a|b<q:p><q:r>|t1=x}}"
        numbered.skipped shouldBe listOf("item 2 gives <q> in a way q2 cannot hold, so it stays inline")
    }

    @Test
    fun `a prefix needs a code and a term and is read whole unless several are allowed`() {
        TermPrefix.of(":foo") shouldBe null
        TermPrefix.of("la:") shouldBe null
        TermPrefix.of("nan-hbl+hak:x", multiple = false) shouldBe null
        TermPrefix.of("lw:qqq:Foo")?.unknownCodes shouldBe listOf("qqq")
        TermPrefix.of("s:Walden")?.wiki shouldBe "s"
    }

    @Test
    fun `a spec with one prefix names it alone and one with none names nothing`() {
        InlineModifiers.parse("x<t:y>").check(ModifierSpec.LANG).single().message shouldBe
            "Unrecognized prefix 't', should be one of 'lang'"
        InlineModifiers.parse("x<t:y>").check(ModifierSpec.LANG.include()).single().message shouldBe
            "Unrecognized prefix 't', should be one of "
    }

    @Test
    fun `a parameter is read for modifiers only when the template has it`() {
        val syn = template("{{syn|en|a<t:x>,b|t2=y}}")
        syn.modifiedValue("9") shouldBe null
        syn.modifiedValue("2")?.get(0)?.get("t") shouldBe "x"
        val items = syn.items(2, setOf("t"), Split.COMMA)
        items.single().effective("t") shouldBe null
        template("{{syn|en|a|b|t2=y}}").items(2, setOf("t"))[1].effective("t") shouldBe "y"
    }

    @Test
    fun `a flag or a numbered parameter already there keeps a modifier inline`() {
        val flagged = template("{{syn|en|a<t>}}").withModifiersNumbered(2, setOf("t"))
        flagged.skipped shouldBe listOf("item 1 gives <t> in a way t1 cannot hold, so it stays inline")
        val numbered = template("{{syn|en|a<t:x>|t1=y}}").withModifiersNumbered(2, setOf("t"))
        numbered.template.serialize() shouldBe "{{syn|en|a<t:x>|t1=y}}"
        numbered.skipped shouldBe listOf("item 1 has t1 already, so <t:…> stays")
    }
}

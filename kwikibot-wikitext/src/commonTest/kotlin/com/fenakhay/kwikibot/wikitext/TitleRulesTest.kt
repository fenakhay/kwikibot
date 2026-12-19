package com.fenakhay.kwikibot.wikitext

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class TitleRulesTest {

    @Test
    fun `the default rules are made from the names listed beside them`() {
        val default = TitleRules.DEFAULT

        default.namespaces shouldBe TitleRules.CANONICAL_NAMESPACES
        default.canonicalNames shouldBe TitleRules.CANONICAL_NAMES
        default.variables shouldBe TitleRules.CORE_VARIABLES
        default.substitutions shouldBe TitleRules.SUBSTITUTIONS
        default.modifiers shouldBe TitleRules.MODIFIERS
        default.functions.caseInsensitive.map { it.lowercase() } shouldContainAll
            listOf("lc", "uc", "ns", "urlencode")
        TitleRules.CORE_FUNCTION_IDS shouldContainAll listOf("defaultsort", "displaytitle")
    }

    @Test
    fun `each namespace is written with its own name and not with an alias`() {
        TitleRules.CANONICAL_NAMES[6] shouldBe "File"
        TitleRules.CANONICAL_NAMES[7] shouldBe "File talk"
        TitleRules.CANONICAL_NAMES.size shouldBe TitleRules.CANONICAL_NAMESPACES.values.toSet().size
    }

    @Test
    fun `a name written with no arguments is a variable or a function or a page`() {
        val rules = TitleRules.DEFAULT

        rules.isParserFunction("PAGENAME") shouldBe true
        rules.isParserFunction("#if:x") shouldBe true
        rules.isParserFunction("lc:X") shouldBe true
        rules.isParserFunction("col") shouldBe false
        rules.key("PAGENAME").shouldBeNull()
        rules.key("col") shouldBe "Col"
    }

    @Test
    fun `a name that is nothing but its namespace or a fragment names no page`() {
        val rules = TitleRules.DEFAULT

        rules.key("Template:").shouldBeNull()
        rules.key("#top", hasArguments = true).shouldBeNull()
        rules.key(" _ ").shouldBeNull()
    }
}

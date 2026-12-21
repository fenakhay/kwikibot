package com.fenakhay.kwikibot.wikitext

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ParseOptionsTest {

    @Test
    fun `the default options are made from the lists named beside them`() {
        val default = ParseOptions.DEFAULT

        default.extensionTags shouldBe ParseOptions.WIKIMEDIA_EXTENSION_TAGS
        default.parsedTags shouldBe ParseOptions.WIKITEXT_BODIED_TAGS
        default.preprocessedTags shouldBe ParseOptions.PREPROCESSED_TAGS
        default.htmlTags shouldBe ParseOptions.HTML_TAGS
        default.protocols shouldBe ParseOptions.WIKIMEDIA_PROTOCOLS
    }

    @Test
    fun `the tags read as wikitext or expanded are extension tags`() {
        ParseOptions.WIKIMEDIA_EXTENSION_TAGS shouldContainAll ParseOptions.WIKITEXT_BODIED_TAGS
        ParseOptions.WIKIMEDIA_EXTENSION_TAGS shouldContainAll ParseOptions.PREPROCESSED_TAGS
        ParseOptions.WIKIMEDIA_PROTOCOLS shouldContain "https://"
    }

    @Test
    fun `a tag name that is empty names no tag and one that begins outside ASCII names its tag`() {
        val options = ParseOptions(extensionTags = setOf("", "étiquette"))

        Wikitext.parse("<>a</> <Étiquette>{{b|</Étiquette>", options).nodes.map { it.serialize() } shouldBe
            listOf("<>a</> ", "<Étiquette>{{b|</Étiquette>")
    }

    @Test
    fun `a scheme that is empty or does not begin with an ASCII character makes no link`() {
        val options = ParseOptions(protocols = listOf("", "étrange:", "x:"))

        Wikitext.parse("étrange:a x:b", options).nodes.map { it.serialize() } shouldBe
            listOf("étrange:a ", "x:b")
    }
}

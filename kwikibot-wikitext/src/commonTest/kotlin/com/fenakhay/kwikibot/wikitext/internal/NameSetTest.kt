package com.fenakhay.kwikibot.wikitext.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class NameSetTest {

    private val names = NameSet(listOf("ref", "REF", "Gallery", "étiquette"))

    @Test
    fun `a name is found ignoring case and each is listed once`() {
        names.names shouldBe listOf("ref", "gallery", "étiquette")
        ("Ref" in names) shouldBe true
        ("GALLERY" in names) shouldBe true
        names.indexOf("<gallery>", 1, 8) shouldBe 1
    }

    @Test
    fun `text that is empty or longer than every name or no name is not found`() {
        ("" in names) shouldBe false
        ("references" in names) shouldBe false
        ("rex" in names) shouldBe false
        ("galleri" in names) shouldBe false
        names.indexOf("ref", 1, 1) shouldBe -1
    }

    @Test
    fun `a name that begins outside ASCII is found ignoring case`() {
        ("étiquette" in names) shouldBe true
        ("ÉTIQUETTE" in names) shouldBe true
        ("étiquettes" in names) shouldBe false
        ("éti" in names) shouldBe false
        names.indexOf("<Étiquette>", 1, 10) shouldBe 2
    }

    @Test
    fun `a name keeps its length once lower-cased`() {
        val dotted = NameSet(listOf("İnfo"))

        dotted.names.single().length shouldBe 4
        ("İnfo" in dotted) shouldBe true
    }

    @Test
    fun `an empty name is listed and never found`() {
        val withEmpty = NameSet(listOf("", "ref"))

        withEmpty.names shouldBe listOf("", "ref")
        ("" in withEmpty) shouldBe false
        ("ref" in withEmpty) shouldBe true
    }

    @Test
    fun `a set of no names finds nothing`() {
        ("ref" in NameSet(emptyList())) shouldBe false
    }
}

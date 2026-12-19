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
    fun `a name that begins outside ASCII is never found`() {
        ("étiquette" in names) shouldBe false
        ("Étiquette" in names) shouldBe false
    }

    @Test
    fun `a set of no names finds nothing`() {
        ("ref" in NameSet(emptyList())) shouldBe false
    }
}

package com.fenakhay.kwikibot.wikitext.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ElementTableTest {

    @Test
    fun `the elements wiki markup makes are known whatever the wiki allows`() {
        val table = ElementTable(emptySet())

        table.id("li") shouldBe table.idOf("LI")
        table.has(table.id("table"), ElementTable.TABLE_SCOPE) shouldBe true
        table.idOf("span") shouldBe -1
    }

    @Test
    fun `asking for an element that has to be known and is not fails naming it`() {
        val table = ElementTable(setOf("b"))

        assertFailsWith<IllegalStateException> { table.id("span") }.message shouldBe "span"
    }
}

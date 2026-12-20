package com.fenakhay.kwikibot.bot.run

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** The edges of the guards: shares outside a page, pages with nothing on them, and names written loosely. */
class EditGuardsLimitsTest {

    @Test
    fun `a share to shrink by below nothing or above the whole page is refused`() {
        for (share in listOf(-0.1, 1.5)) {
            assertFailsWith<IllegalArgumentException> { EditGuards(shrink = share) }.message shouldBe
                "a guard on shrinking needs a share from 0 to 1: $share"
        }
        EditGuards(shrink = 0.0).shrink shouldBe 0.0
        EditGuards(shrink = 1.0).shrink shouldBe 1.0
    }

    @Test
    fun `the guard on balance alone is a guard`() {
        EditGuards(balance = true).active shouldBe true
        EditGuards(categories = true).active shouldBe true
    }

    @Test
    fun `a page that was empty or only spaces cannot be blanked or shrunk`() {
        EditGuards(blanking = true).check("  ", "") shouldBe null
        EditGuards(shrink = 0.1).check("", "") shouldBe null
        EditGuards(shrink = 0.1).check("lava", "lava and ash") shouldBe null
    }

    @Test
    fun `guards are read with empty names passed over and shrink with or without its share`() {
        EditGuards.parse("shrink,,balance") shouldBe
            EditGuards(shrink = EditGuards.DEFAULT_SHRINK, balance = true)
        EditGuards.parse("shrink=0.5") shouldBe EditGuards(shrink = 0.5)
        EditGuards.parse("blanking") shouldBe EditGuards(blanking = true)
    }

    @Test
    fun `a share written as no number or outside a page is refused`() {
        for (share in listOf("much", "-0.5", "2")) {
            assertFailsWith<IllegalArgumentException> { EditGuards.parse("shrink=$share") }.message shouldBe
                "shrink needs a share from 0 to 1, such as shrink=0.2, not $share"
        }
    }
}

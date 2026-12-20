package com.fenakhay.kwikibot.client.internal.wire

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** What a choice between spellings has to hold, and how it reads in a log. */
class WireTest {

    private val prop = Wire.Parameter("parse", "prop")

    @Test
    fun `a choice reads as its parameter and each spelling it could go out as`() {
        val choice = Wire.Choice(prop, listOf(listOf("tocdata"), listOf("sections", "headhtml")))

        choice.toString() shouldBe "$prop=tocdata or sections|headhtml"
        choice.preferred shouldBe listOf("tocdata")
    }

    @Test
    fun `a choice with no spelling or with a spelling of no values is refused`() {
        val message = "a choice needs at least one spelling, and every spelling at least one value"

        assertFailsWith<IllegalArgumentException> { Wire.Choice(prop, emptyList()) }.message shouldBe message
        assertFailsWith<IllegalArgumentException> {
                Wire.Choice(prop, listOf(listOf("tocdata"), emptyList()))
            }
            .message shouldBe message
    }
}

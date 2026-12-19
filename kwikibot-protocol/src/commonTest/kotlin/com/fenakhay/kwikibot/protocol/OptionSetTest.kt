package com.fenakhay.kwikibot.protocol

import com.fenakhay.kwikibot.protocol.decode.OptionSet
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class OptionSetTest {

    @Test
    fun `an option that is off is not the same as one nobody mentioned`() {
        OptionSet().on("bot").off("minor").toParam() shouldBe "bot|!minor"
        OptionSet().on("bot").toParam() shouldBe "bot"
    }

    @Test
    fun `nothing constrained is null rather than an empty value`() {
        OptionSet().toParam().shouldBeNull()
        OptionSet().isEmpty shouldBe true
    }

    @Test
    fun `unsetting removes the constraint entirely`() {
        val options = OptionSet().on("bot").off("minor").unset("minor")

        options.toParam() shouldBe "bot"
        options["minor"].shouldBeNull()
    }

    @Test
    fun `a value can be read back`() {
        val parsed = OptionSet.parse("bot|!minor|!redirect")

        parsed["bot"] shouldBe true
        parsed["minor"] shouldBe false
        parsed.names shouldBe setOf("bot", "minor", "redirect")
    }

    @Test
    fun `a set round-trips through its own parameter value`() {
        val options = OptionSet().on("bot", "patrolled").off("minor")

        OptionSet.parse(checkNotNull(options.toParam())) shouldBe options
    }

    @Test
    fun `setting an option twice keeps the last word`() {
        OptionSet().on("bot").off("bot").toParam() shouldBe "!bot"
    }

    @Test
    fun `a set prints as its parameter value or says it constrains nothing`() {
        OptionSet().on("bot").off("minor").toString() shouldBe "bot|!minor"
        OptionSet().toString() shouldBe "(unconstrained)"
    }

    @Test
    fun `two sets are equal when they constrain the same options the same way`() {
        val options = OptionSet().on("bot").off("minor")

        (options == OptionSet.parse("bot|!minor")) shouldBe true
        (options == OptionSet().on("bot").on("minor")) shouldBe false
        options.equals("bot|!minor") shouldBe false
        setOf(options, OptionSet.parse("bot|!minor")).size shouldBe 1
    }
}

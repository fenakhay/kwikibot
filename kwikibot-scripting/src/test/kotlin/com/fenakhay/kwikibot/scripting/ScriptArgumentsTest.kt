package com.fenakhay.kwikibot.scripting

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** How a script's own arguments are read, and how a wrong call is reported. */
class ScriptArgumentsTest {

    private fun read(vararg arguments: String) =
        ScriptArguments(
            arguments.toList(),
            "test --from TEXT [--regex] SOURCE...",
            valued = setOf("--from", "--to"),
            flags = setOf("--regex"),
        )

    @Test
    fun `values flags and sources are told apart in either spelling`() {
        val given = read("--from", "a", "cat:X", "--from=b", "--regex", "page:Y")

        given.value("--from") shouldBe "b"
        given.values("--from") shouldBe listOf("a", "b")
        given.value("--to") shouldBe null
        given.flag("--regex") shouldBe true
        given.rest shouldBe listOf("cat:X", "page:Y")
    }

    @Test
    fun `a wrong call is a usage problem that carries the usage`() {
        shouldThrow<ScriptUsage> { read("--from") }.message shouldBe "--from needs a value"
        shouldThrow<ScriptUsage> { read("--froms", "a") }.message shouldBe "unknown option --froms"
        val missing = shouldThrow<ScriptUsage> { read().required("--from") }
        missing.message shouldBe "--from is required"
        missing.usage shouldBe "test --from TEXT [--regex] SOURCE..."
    }

    @Test
    fun `sources fall back to the default and refuse none or one that cannot be read`() {
        read().sources("cat:Fallback")
        shouldThrow<ScriptUsage> { read().sources() }
        shouldThrow<ScriptUsage> { read("nonsense:X").sources() }
    }
}

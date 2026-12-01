package com.fenakhay.kwikibot.scripting

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.test.Test

/** What a bot script sees when it runs, and what running one reports. */
class BotScriptTest {

    private val directory: File = Files.createTempDirectory("kwikibot-script").toFile()

    private fun script(text: String, name: String = "test.bot.kts"): File =
        File(directory, name).apply { writeText(text) }

    @Test
    fun `a script sees the wikitext API the titles and the bot options without importing them`() {
        val result =
            BotScripts.evaluate(
                script(
                    $$"""
                    val count = Wikitext.parse("{{a|b}} [[Category:X]]").templates().size
                    val options = CommonOptions()
                    check(Title.parse("volcano") is Title.Local && !options.save)
                    "$count ${args.joinToString()}"
                    """
                        .trimIndent()
                ),
                arrayOf("one", "two"),
            )

        check(result is ResultWithDiagnostics.Success) { result.reports.joinToString("\n") { it.render() } }
        val value = result.value.returnValue
        (value as ResultValue.Value).value shouldBe "1 one, two"
    }

    @Test
    fun `a script that does not compile reports where and gives 1`() {
        val reported = mutableListOf<String>()

        BotScripts.run(listOf(script("val x: Int = \"no\"").path), reported::add) shouldBe 1

        reported.joinToString() shouldContain "test.bot.kts:1"
    }

    @Test
    fun `a script that throws gives 1 and its stack trace and one that returns gives 0`() {
        val reported = mutableListOf<String>()

        BotScripts.run(listOf(script("error(\"broken\")").path), reported::add) shouldBe 1
        BotScripts.run(listOf(script("println(\"fine\")", "fine.bot.kts").path), reported::add) shouldBe 0

        reported.joinToString() shouldContain "broken"
    }

    @Test
    fun `no script or a missing one is refused before anything is compiled`() {
        val reported = mutableListOf<String>()

        BotScripts.run(emptyList(), reported::add) shouldBe 2
        BotScripts.run(listOf(File(directory, "absent.bot.kts").path), reported::add) shouldBe 1

        reported.joinToString() shouldContain "no script at"
    }
}

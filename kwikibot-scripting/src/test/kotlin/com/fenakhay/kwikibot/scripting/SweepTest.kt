package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotConfig
import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.run.Edit
import com.fenakhay.kwikibot.bot.source.PageSource
import com.fenakhay.kwikibot.model.page.PageContent
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path

/** What `sweep` adds to a run: the logs the flags name, beside what the script itself asks to hear. */
class SweepTest {

    private val pages = FakePageService("A" to "teh volcano", "B" to "the lava")
    private val wiki = FakeWiki(pages)
    private val config =
        BotConfig.parse("[bot]\nname = \"TestBot\"\ncontact = \"https://example.org/TestBot\"\n")
    private val directory: File = Files.createTempDirectory("kwikibot-sweep").toFile()
    private val diffs = File(directory, "diffs.log")
    private val skips = File(directory, "skips.jsonl")
    private val all = PageSource.titles(listOf("A", "B"))

    private fun start(options: CommonOptions) = BotStart(wiki, options, emptyList(), config)

    private fun logging() =
        CommonOptions(diffLog = Path(diffs.path), skipLog = Path(skips.path), progress = false)

    private fun fixing(page: PageContent): Edit? =
        if ("teh" in page.text) Edit(page.text.replace("teh", "the"), "Fixing a typo") else null

    @Test
    fun `a sweep writes the diffs and the pages left alone to the logs the flags name`() = runTest {
        val status = start(logging()).sweep(all) { transform { fixing(it) } }

        status shouldBe 0
        diffs.readText() shouldContain "=== diff: A ==="
        diffs.readText() shouldContain "+the volcano"
        skips.readLines().single() shouldContain "\"title\":\"B\""
    }

    @Test
    fun `the logs are written beside the outcomes the script asks to hear`() = runTest {
        val heard = mutableListOf<String>()

        start(logging()).sweep(all) {
            transform { fixing(it) }
            onOutcome = { heard += it.ref.title.text }
        }

        heard.sorted() shouldBe listOf("A", "B")
        diffs.readText() shouldContain "=== diff: A ==="
    }

    @Test
    fun `a sweep with neither flag writes no log and tells the script each outcome`() = runTest {
        val heard = mutableListOf<String>()

        start(CommonOptions(progress = false)).sweep(all) {
            transform { fixing(it) }
            onOutcome = { heard += it.ref.title.text }
        }

        heard.sorted() shouldBe listOf("A", "B")
        directory.list().orEmpty().toList() shouldBe emptyList()
    }
}

package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceInfo
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.readString

class RunLogTest {

    private fun ref(title: String) = PageRef(WikiId("testwiki"), Title.Local(Namespace.MAIN, title))

    @Test
    fun `a pending edit is written as a diff`() {
        val diffs = Buffer()
        val log = RunLog(diffs = diffs)

        log.record(PageOutcome.Pending(ref("volcano"), Edit("new text", "s"), "old text"))

        diffs.text() shouldContain "=== diff: volcano ==="
        diffs.text() shouldContain "-old text"
        diffs.text() shouldContain "+new text"
    }

    @Test
    fun `a page outside the main namespace is logged with its prefix`() {
        val skips = Buffer()
        val appendix = PageRef(WikiId("testwiki"), Title.Local(Namespace(100), "Arabic roots/ك ت ب"))
        val template = PageRef(WikiId("testwiki"), Title.Local(Namespace.TEMPLATE, "l"))
        val namespaces =
            NamespaceMap(NamespaceMap.CANONICAL.all + NamespaceInfo(Namespace(100), "Appendix", "Appendix"))

        RunLog(skips = skips, namespaces = namespaces).record(PageOutcome.Skipped(appendix, "no roots"))
        RunLog(skips = skips).record(PageOutcome.Skipped(template, "nothing to do"))

        skips.text() shouldContain "\"title\":\"Appendix:Arabic roots/ك ت ب\""
        skips.text() shouldContain "\"title\":\"Template:l\""
    }

    @Test
    fun `a saved edit that carries its text is written as a diff marked as saved`() {
        val diffs = Buffer()

        RunLog(diffs = diffs)
            .record(
                PageOutcome.Saved(
                    ref("volcano"),
                    RevisionId(2),
                    RevisionId(1),
                    Edit("new text", "s"),
                    "old text",
                )
            )

        diffs.text() shouldContain "=== saved: volcano ==="
        diffs.text() shouldContain "+new text"
    }

    @Test
    fun `a page the run never got to and a section edit leave nothing to read`() {
        val diffs = Buffer()
        val skips = Buffer()
        val log = RunLog(diffs = diffs, skips = skips)

        log.record(PageOutcome.NotAttempted(ref("volcano"), StopReason.POLICY))
        log.record(PageOutcome.Pending(ref("vog"), Edit("== a ==\nx", "s", section = "1"), "whole page"))

        diffs.text() shouldBe ""
        skips.text() shouldBe ""
    }

    @Test
    fun `a saved page needs no diff since the wiki has the history`() {
        val diffs = Buffer()

        RunLog(diffs = diffs).record(PageOutcome.Saved(ref("volcano"), RevisionId(2)))

        diffs.text() shouldBe ""
    }

    @Test
    fun `skips are written as one JSON object per line`() {
        val skips = Buffer()
        val log = RunLog(skips = skips)

        log.record(PageOutcome.Skipped(ref("volcano"), "no English section"))
        log.record(PageOutcome.Missing(ref("nonexistent")))

        val lines = skips.text().trim().lines()
        lines.size shouldBe 2
        lines[0] shouldContain """"title":"volcano""""
        lines[0] shouldContain """"reason":"no English section""""
        lines[1] shouldContain """"kind":"missing""""
    }

    @Test
    fun `a refusal records what the wiki said`() {
        val skips = Buffer()

        RunLog(skips = skips)
            .record(
                PageOutcome.Refused(
                    ref("volcano"),
                    EditOutcome.Protected(ref("volcano"), "page is protected"),
                )
            )

        skips.text() shouldContain """"reason":"page is protected""""
    }

    @Test
    fun `a failure records what went wrong`() {
        val skips = Buffer()

        RunLog(skips = skips).record(PageOutcome.Failed(ref("volcano"), IllegalStateException("timed out")))

        skips.text() shouldContain """"kind":"failed""""
        skips.text() shouldContain """"reason":"timed out""""
    }

    @Test
    fun `every handler is told of each outcome in the order they were given`() {
        val heard = mutableListOf<String>()
        val report = reportTo({ heard += "log ${it.ref.title}" }, { heard += "count ${it.ref.title}" })

        report(PageOutcome.Missing(ref("volcano")))
        report(PageOutcome.Missing(ref("lava")))

        heard shouldBe listOf("log volcano", "count volcano", "log lava", "count lava")
    }

    @Test
    fun `a page the transform left as it was is not logged`() {
        val diffs = Buffer()
        val skips = Buffer()

        RunLog(diffs = diffs, skips = skips).record(PageOutcome.Unchanged(ref("volcano")))

        diffs.text() shouldBe ""
        skips.text() shouldBe ""
    }

    @Test
    fun `a saved page the edit created is diffed against nothing`() {
        val diffs = Buffer()

        RunLog(diffs = diffs)
            .record(PageOutcome.Saved(ref("lava"), RevisionId(2), edit = Edit("new page", "create")))

        diffs.text() shouldContain "=== saved: lava ==="
        diffs.text() shouldContain "+new page"
    }

    @Test
    fun `an edit that changes nothing writes no diff`() {
        val diffs = Buffer()

        RunLog(diffs = diffs).record(PageOutcome.Pending(ref("volcano"), Edit("same", "s"), "same"))

        diffs.text() shouldBe ""
    }

    @Test
    fun `a log with nowhere to put a record drops it and writes the other kind where it was asked`() {
        val diffs = Buffer()
        val skips = Buffer()

        RunLog(skips = skips).record(PageOutcome.Pending(ref("volcano"), Edit("new", "s"), "old"))
        RunLog(diffs = diffs).record(PageOutcome.Missing(ref("lava")))

        diffs.text() shouldBe ""
        skips.text() shouldBe ""
    }

    @Test
    fun `each record is flushed as it is written so an interrupted run keeps it`() {
        val diffs = FlushCounting()
        val skips = FlushCounting()
        val log = RunLog(diffs = diffs.buffered(), skips = skips.buffered())

        log.record(PageOutcome.Pending(ref("volcano"), Edit("new", "s"), "old"))
        log.record(PageOutcome.Missing(ref("lava")))

        diffs.flushes shouldBe 1
        skips.flushes shouldBe 1
        skips.text() shouldContain "\"kind\":\"missing\""
    }

    @Test
    fun `a skip reason containing quotes stays valid JSON`() {
        val skips = Buffer()

        RunLog(skips = skips).record(PageOutcome.Skipped(ref("volcano"), """ambiguous_pos:"Noun","Verb""""))

        skips.text() shouldContain """\"Noun\",\"Verb\""""
    }

    @Test
    fun `a failure that gives no message is logged with an empty reason`() {
        val skips = Buffer()

        RunLog(skips = skips).record(PageOutcome.Failed(ref("volcano"), IllegalStateException()))

        skips.text() shouldBe "{\"title\":\"volcano\",\"kind\":\"failed\",\"reason\":\"\"}\n"
    }

    @Test
    fun `a count below zero keeps its sign in front of its groups`() {
        grouped(-1_234_567) shouldBe "-1,234,567"
        grouped(-12) shouldBe "-12"
    }
}

/** What was written to this buffer, leaving it as it was. */
internal fun Buffer.text(): String = copy().readString()

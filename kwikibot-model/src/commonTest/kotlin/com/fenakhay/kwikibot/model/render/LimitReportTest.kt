package com.fenakhay.kwikibot.model.render

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds

class LimitReportTest {

    @Test
    fun `a report gives what Lua took and how many expensive functions the parse called`() {
        val report =
            LimitReport(
                mapOf(
                    "scribunto-limitreport-timeusage" to listOf("0.125", "10.000"),
                    "scribunto-limitreport-memusage" to listOf("1048576", "52428800"),
                    "limitreport-expensivefunctioncount" to listOf("3", "500"),
                )
            )

        report.luaTime shouldBe 125.milliseconds
        report.luaMemory shouldBe 1_048_576L
        report.expensiveFunctions shouldBe 3
    }

    @Test
    fun `a report with no rows knows nothing of Lua or of expensive functions`() {
        val empty = LimitReport()

        empty.entries shouldBe emptyMap()
        empty.luaTime.shouldBeNull()
        empty.luaMemory.shouldBeNull()
        empty.expensiveFunctions.shouldBeNull()
    }

    @Test
    fun `a row with no values or one that is not a number is nothing rather than a guess`() {
        val odd =
            LimitReport(
                mapOf(
                    "scribunto-limitreport-timeusage" to listOf("fast"),
                    "scribunto-limitreport-memusage" to emptyList(),
                    "limitreport-expensivefunctioncount" to listOf("many"),
                )
            )

        odd.luaTime.shouldBeNull()
        odd.luaMemory.shouldBeNull()
        odd.expensiveFunctions.shouldBeNull()
        LimitReport(mapOf("scribunto-limitreport-memusage" to listOf("lots"))).luaMemory.shouldBeNull()
    }
}

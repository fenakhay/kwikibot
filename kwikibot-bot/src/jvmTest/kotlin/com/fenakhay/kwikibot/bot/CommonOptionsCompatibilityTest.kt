package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.run.ReportFormat
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.io.files.Path

/**
 * A bot compiled against an older kwikibot calls the constructor [CommonOptions] had then, leaving out the
 * arguments it gave no value, which a JVM caller names by a mask of the ones left out.
 */
class CommonOptionsCompatibilityTest {

    private val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
    private val flag = Boolean::class.javaPrimitiveType
    private val number = Int::class.javaObjectType
    private val path = Path::class.java
    private val text = String::class.java
    private val time = Duration::class.java

    private val before15 = listOf(flag, number, path, path, text, time, time, number, text, path, flag, flag)

    private val given: List<Any?> =
        listOf(
            true,
            3,
            Path("diffs.txt"),
            Path("skips.txt"),
            "User:Bot/Stop",
            1.seconds,
            2.seconds,
            2,
            "https://example.org/Bot",
            Path("state"),
            true,
            true,
        )

    private val made =
        CommonOptions(
            save = true,
            limit = 3,
            diffLog = Path("diffs.txt"),
            skipLog = Path("skips.txt"),
            stopPage = "User:Bot/Stop",
            readDelay = 1.seconds,
            writeDelay = 2.seconds,
            httpConnections = 2,
            contact = "https://example.org/Bot",
            state = Path("state"),
            resume = true,
            trial = true,
        )

    private fun older(parameters: List<Class<*>?>, arguments: List<Any?>, leftOut: Int): CommonOptions =
        CommonOptions::class
            .java
            .getConstructor(*(parameters + Int::class.javaPrimitiveType + marker).toTypedArray())
            .newInstance(*(arguments + leftOut + null).toTypedArray()) as CommonOptions

    @Test
    fun `a bot built against 1_4 gets the defaults of what it left out and what it gave of the rest`() {
        val defaults = listOf(false, null, null, null, null, null, null, null, null, null, false, false)

        older(before15, defaults, leftOut = 0xFFF) shouldBe CommonOptions()
        older(before15, given, leftOut = 0) shouldBe made
    }

    @Test
    fun `a bot built against 1_5 gets the defaults of what it left out and what it gave of the rest`() {
        val parameters = before15 + listOf(text, flag, path, ReportFormat::class.java)
        val defaults = listOf(false, null, null, null, null, null, null, null, null, null, false, false)

        older(parameters, defaults + listOf(null, false, null, null), leftOut = 0xFFFF) shouldBe
            CommonOptions()
        older(
            parameters,
            given + listOf("2", true, Path("report.md"), ReportFormat.MARKDOWN),
            leftOut = 0,
        ) shouldBe
            made.copy(
                stateVersion = "2",
                retryFailures = true,
                report = Path("report.md"),
                reportFormat = ReportFormat.MARKDOWN,
            )
    }
}

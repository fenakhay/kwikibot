package com.fenakhay.kwikibot.bot.run

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.io.Buffer
import kotlinx.io.readString

/** What a display draws on, how wide it draws, and what a display of a bot's own is given for nothing. */
class ProgressDisplayTest {

    private fun snapshot(processed: Int, total: Int?) =
        ProgressSnapshot(processed, 0, total, 0, 0, processed, 0, 0, 0, 1.seconds, 0.0, null, false)

    @Test
    fun `a display of a bot's own is drawn and writes what is above it as it is`() {
        val shown = mutableListOf<ProgressSnapshot>()
        val display =
            object : ProgressDisplay {
                override fun show(snapshot: ProgressSnapshot) {
                    shown += snapshot
                }

                override fun finish(snapshot: ProgressSnapshot) {
                    shown += snapshot
                }
            }

        display.visible shouldBe true
        display.above { 42 } shouldBe 42
        shown shouldBe emptyList()
    }

    @Test
    fun `a line is drawn on a terminal unless it calls itself dumb`() {
        drawsOn(isTerminal = true, term = "xterm-256color") shouldBe true
        drawsOn(isTerminal = true, term = null) shouldBe true
        drawsOn(isTerminal = true, term = "dumb") shouldBe false
        drawsOn(isTerminal = false, term = "xterm") shouldBe false
    }

    @Test
    fun `a line that follows the terminal asks its width again only every few seconds`() {
        val clock = TestTimeSource()
        val out = Buffer()
        var columns: Int? = 40
        var asked = 0
        val display =
            LineDisplay(
                out,
                enabled = true,
                width = ProgressDisplay.FOLLOW_TERMINAL,
                terminal = {
                    asked++
                    columns
                },
                variables = { if (it == "COLUMNS") "120" else null },
                timeSource = clock,
            )
        val counted = snapshot(processed = 421, total = 1000)

        display.show(counted)
        columns = null
        clock += 1.seconds
        display.show(counted)
        clock += 1.seconds
        display.show(counted)

        asked shouldBe 2
        val drawn = out.readString().split("\r").filter { it.isNotEmpty() }
        drawn.map { it.startsWith("[") } shouldBe listOf(false, false, true)
    }
}

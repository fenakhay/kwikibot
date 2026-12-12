package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.testkit.FakePageService
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.readString

/** A run tells its progress what it does, and how far it will go. */
class RunProgressTest {

    private val fake = FakePageService(mapOf("a" to "x", "b" to "y", "c" to "z", "d" to "w"))
    private val all = listOf("a", "b", "c", "d").map { fake.ref(it) }

    private fun Buffer.lastLine(): String = copy().readString().split("\r").last()

    @Test
    fun `a run gives its progress each page and its total cut to the limit and the edit cap`() = runTest {
        val out = Buffer()
        val progress = Progress(total = null, sink = out, width = 200)

        botRun(fake, StopPolicy.NONE, null) {
            source(all.asFlow())
            transform { Edit(it.text + "!", "s") }
            this.progress = progress
            expectedPages = 4
            limit = 3
            maxEdits = 10
        }

        progress.total shouldBe 3
        progress.maxEdits shouldBe 10
        out.lastLine() shouldContain "3/3"
        out.lastLine() shouldContain "would change 3"
        out.lastLine() shouldContain "100.0%"
    }

    @Test
    fun `a progress the flags made steps aside for the one the bot records its pages in`() = runTest {
        val flags = Buffer()
        val own = Buffer()
        val automatic = Progress(total = 4, sink = flags, width = 200).also { it.automatic = true }
        val mine = Progress(total = 4, sink = own, width = 200)

        botRun(fake, StopPolicy.NONE, null) {
            source(all.asFlow())
            transform { null }
            readConcurrency = 1
            progress = automatic
            onOutcome = mine::record
            onFinished = mine::finish
        }

        own.lastLine() shouldContain "4/4"
        flags.lastLine() shouldContain "1/4"
    }

    @Test
    fun `a run with no total lists its source ahead and takes the count for the total once it ends`() =
        runTest {
            val progress = Progress(total = null, sink = Buffer(), width = 200)
            val seen = mutableListOf<String>()

            botRun(fake, StopPolicy.NONE, null) {
                source(all.asFlow())
                transform {
                    seen += progress.snapshot().paceText()
                    null
                }
                readConcurrency = 1
                readBatch = 1
                this.progress = progress
            }

            progress.total shouldBe 4
            seen.first() shouldBe "0/4"
        }

    @Test
    fun `a page count still growing shows with a plus`() {
        val snapshot =
            ProgressSnapshot(
                2,
                0,
                null,
                0,
                0,
                2,
                0,
                0,
                0,
                kotlin.time.Duration.ZERO,
                0.0,
                null,
                false,
                found = 7,
            )

        snapshot.paceText() shouldBe "2/7+"
        snapshot.fraction shouldBe null
    }
}
